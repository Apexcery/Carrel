import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiGetOrNull, apiSend } from '../api'
import { formatDuration, localToday } from '../format'
import { SESSIONS_KEY } from '../readingTime'
import type { BookDetail, Edition, LibraryEntry, ProgressUnit, ReadingStatus, Review, SaveEntryRequest } from '../types'
import { EditionPicker } from './EditionPicker'
import { ErrorNotice } from './ErrorNotice'
import { ReviewDates, ReviewText } from './Reviews'
import { Select } from './Select'
import { ShelfPicker } from './ShelfPicker'
import { StarRating } from './StarRating'

/** Started but not finished: these show and edit progress. */
const IN_PROGRESS: ReadingStatus[] = ['reading', 'paused']

/** As the API allows (LibraryEntry.MaxReviewLength). */
const REVIEW_MAX_LENGTH = 20_000

/**
 * The signed-in reader's shelf entry for a book. Status, rating, and custom shelves save as soon as they change;
 * progress, edition, and reading history are edited together behind "Edit" and saved with one button.
 */
export function LibraryPanel({ book }: { book: BookDetail }) {
  const queryClient = useQueryClient()
  const entryKey = ['library-entry', book.id]
  const entry = useQuery({
    queryKey: entryKey,
    queryFn: () => apiGetOrNull<LibraryEntry>(`/library/books/${book.id}`),
  })
  const [editing, setEditing] = useState(false)
  // Bumped each time the form opens, so it starts from the saved values rather than abandoned edits.
  const [editSession, setEditSession] = useState(0)

  function stored(updated: LibraryEntry | null) {
    queryClient.setQueryData(entryKey, updated)
    queryClient.invalidateQueries({ queryKey: ['library'] })
  }

  const save = useMutation({
    mutationFn: (changes: Partial<SaveEntryRequest>) => {
      const current = entry.data
      const body: SaveEntryRequest = {
        status: current?.status ?? 'want_to_read',
        editionId: current?.editionId ?? null,
        rating: current?.rating ?? null,
        progressUnit: current?.progressUnit ?? null,
        progressValue: current?.progressValue ?? null,
        ...changes,
        today: localToday(),
      }
      return apiSend<LibraryEntry>('PUT', `/library/books/${book.id}`, body)
    },
    onSuccess: stored,
  })

  const remove = useMutation({
    mutationFn: () => apiSend<void>('DELETE', `/library/books/${book.id}`),
    onSuccess: () => {
      setEditing(false)
      stored(null)
      // They went with it.
      queryClient.invalidateQueries({ queryKey: SESSIONS_KEY })
    },
  })

  const busy = save.isPending || remove.isPending

  if (entry.isPending) {
    return <section className="shelf-panel" aria-busy="true" />
  }
  if (entry.isError) {
    return <ErrorNotice error={entry.error} onRetry={() => entry.refetch()} />
  }

  const current = entry.data

  return (
    <section className="shelf-panel" aria-label="Your shelf">
      <p className="kicker">{current ? 'On your shelf' : 'Add to your library'}</p>

      <ShelfPicker bookId={book.id} status={current?.status ?? null} statusBusy={busy} onStatus={(status) => save.mutate({ status })} />

      {current && (
        <>
          <div className="shelf-row">
            <span className="shelf-label">Your rating</span>
            <StarRating value={current.rating} disabled={busy} onChange={(rating) => save.mutate({ rating })} />
          </div>

          <ReviewBox
            // Starts over from the saved review whenever it changes.
            key={`${current.review?.text}:${current.review?.containsSpoilers}:${current.review?.isPrivate}`}
            review={current.review ?? null}
            busy={busy}
            onSave={(review, onDone) => save.mutate({ review }, { onSuccess: onDone })}
          />

          {IN_PROGRESS.includes(current.status) && (
            <div className="progress">
              <div className="progress-bar" role="progressbar" aria-label="Progress" aria-valuemin={0} aria-valuemax={100}
                aria-valuenow={current.progressPercent ?? undefined}>
                <span style={{ width: `${current.progressPercent ?? 0}%` }} />
              </div>
              <p className="progress-summary mono">{progressSummary(current)}</p>
            </div>
          )}

          {!editing && (
            <button
              type="button"
              className="link-button shelf-edit"
              onClick={() => {
                setEditSession(editSession + 1)
                setEditing(true)
              }}
            >
              Edit
            </button>
          )}

          {/* Stays mounted so it can slide open and closed; inert while closed. */}
          <div className="shelf-edit-wrap" data-open={editing} inert={!editing}>
            <div className="shelf-edit-inner">
              <EditForm
                // A status change can add or close a read, so the form also starts over when status or reads change.
                key={`${editSession}:${current.status}:${current.reads.map((r) => r.id).join(',')}`}
                entry={current}
                editions={book.editions}
                busy={busy}
                onSave={(changes) => save.mutate(changes, { onSuccess: () => setEditing(false) })}
                onCancel={() => {
                  save.reset()
                  setEditing(false)
                }}
                onRemove={() => remove.mutate()}
              />
            </div>
          </div>
        </>
      )}

      {(save.error ?? remove.error) && <ErrorNotice error={save.error ?? remove.error} />}
    </section>
  )
}

type ReviewInput = NonNullable<SaveEntryRequest['review']>

/**
 * The reader's review of the book, under their rating: shown as written, with Edit to change it, or Write a review.
 * Plain text with line breaks; the two ticks say whether it holds spoilers and whether only the reader sees it.
 */
function ReviewBox({
  review,
  busy,
  onSave,
}: {
  review: Review | null
  busy: boolean
  onSave: (review: ReviewInput, onDone: () => void) => void
}) {
  const [editing, setEditing] = useState(false)
  const [text, setText] = useState(review?.text ?? '')
  const [containsSpoilers, setContainsSpoilers] = useState(review?.containsSpoilers ?? false)
  const [isPrivate, setIsPrivate] = useState(review?.isPrivate ?? false)

  function cancel() {
    setText(review?.text ?? '')
    setContainsSpoilers(review?.containsSpoilers ?? false)
    setIsPrivate(review?.isPrivate ?? false)
    setEditing(false)
  }

  if (!editing) {
    if (!review) {
      return (
        <div className="shelf-row">
          <span className="shelf-label">Your review</span>
          <button type="button" className="link-button" disabled={busy} onClick={() => setEditing(true)}>
            Write a review
          </button>
        </div>
      )
    }
    return (
      <div className="review-box">
        <p className="shelf-label">Your review</p>
        <p className="review-meta">
          <ReviewDates review={review} />
          {review.isPrivate && <span className="mono shelf-private">Private</span>}
          {review.containsSpoilers && <span className="mono shelf-private">Contains spoilers</span>}
        </p>
        <ReviewText review={review} hideSpoilers={false} />
        <button type="button" className="link-button" disabled={busy} onClick={() => setEditing(true)}>
          Edit review
        </button>
      </div>
    )
  }

  function submit(event: FormEvent) {
    event.preventDefault()
    onSave({ text: text.trim(), containsSpoilers, isPrivate }, () => setEditing(false))
  }

  return (
    <form className="review-box review-form" onSubmit={submit}>
      <label className="shelf-label" htmlFor="review-text">
        Your review
      </label>
      <textarea
        id="review-text"
        rows={8}
        maxLength={REVIEW_MAX_LENGTH}
        value={text}
        onChange={(e) => setText(e.target.value)}
        // Opened by the reader to write, so the cursor goes straight there.
        autoFocus
      />
      <div className="review-ticks">
        <label>
          <input type="checkbox" checked={containsSpoilers} onChange={(e) => setContainsSpoilers(e.target.checked)} />
          <span className="mono">Contains spoilers</span>
        </label>
        <label>
          <input type="checkbox" checked={isPrivate} onChange={(e) => setIsPrivate(e.target.checked)} />
          <span className="mono">Keep private</span>
        </label>
      </div>
      <div className="shelf-actions">
        <button type="submit" className="primary-button" disabled={busy || text.trim() === ''}>
          {busy ? 'Saving…' : 'Save review'}
        </button>
        <button type="button" className="link-button" onClick={cancel}>
          Cancel
        </button>
        {review && (
          <button
            type="button"
            className="link-button shelf-remove"
            disabled={busy}
            onClick={() => {
              if (window.confirm('Delete your review of this book?')) {
                onSave({ text: '', containsSpoilers: false, isPrivate: false }, () => setEditing(false))
              }
            }}
          >
            Delete review
          </button>
        )}
      </div>
    </form>
  )
}

interface ReadDraft {
  key: string
  id: number | null
  startedOn: string
  finishedOn: string
  finishedDateUnknown: boolean
}

function EditForm({
  entry,
  editions,
  busy,
  onSave,
  onCancel,
  onRemove,
}: {
  entry: LibraryEntry
  editions: Edition[]
  busy: boolean
  onSave: (changes: Partial<SaveEntryRequest>) => void
  onCancel: () => void
  onRemove: () => void
}) {
  const [unit, setUnit] = useState<ProgressUnit>(entry.progressUnit ?? 'page')
  const [progressText, setProgressText] = useState(entry.progressValue === null ? '' : formatValue(entry.progressUnit ?? 'page', entry.progressValue))
  const [editionId, setEditionId] = useState<number | null>(entry.editionId)
  const [reads, setReads] = useState<ReadDraft[]>(
    entry.reads.map((r) => ({
      key: String(r.id),
      id: r.id,
      startedOn: r.startedOn ?? '',
      finishedOn: r.finishedOn ?? '',
      finishedDateUnknown: r.finishedDateUnknown,
    })),
  )
  const [problem, setProblem] = useState<string | null>(null)
  const reading = IN_PROGRESS.includes(entry.status)

  function updateRead(key: string, changes: Partial<ReadDraft>) {
    setReads(reads.map((r) => (r.key === key ? { ...r, ...changes } : r)))
  }

  function submit(event: FormEvent) {
    event.preventDefault()
    const progressValue = progressText.trim() === '' ? null : parseValue(unit, progressText)
    if (reading && progressText.trim() !== '' && progressValue === null) {
      setProblem(`Enter progress as a number${unit === 'seconds' ? ' or hours:minutes, like 3:45' : ''}.`)
      return
    }
    if (reads.some((r) => r.startedOn && r.finishedOn && r.startedOn > r.finishedOn)) {
      setProblem('A read can’t finish before it starts.')
      return
    }
    setProblem(null)
    onSave({
      editionId,
      ...(reading ? { progressUnit: progressValue === null ? null : unit, progressValue } : {}),
      reads: reads.map((r) => ({
        id: r.id,
        startedOn: r.startedOn || null,
        finishedOn: r.finishedOn || null,
        finishedDateUnknown: r.finishedDateUnknown && !r.finishedOn,
      })),
    })
  }

  return (
    <form className="shelf-edit-form" onSubmit={submit}>
      {reading && (
        <div className="shelf-row">
          <label className="shelf-label" htmlFor="progress-value">
            Progress
          </label>
          <div className="progress-inputs">
            <input
              id="progress-value"
              inputMode={unit === 'seconds' ? 'text' : 'decimal'}
              placeholder={unit === 'page' ? 'Page' : unit === 'percent' ? 'Percent' : 'h:mm'}
              value={progressText}
              onChange={(e) => setProgressText(e.target.value)}
            />
            <Select<ProgressUnit>
              aria-label="Progress unit"
              value={unit}
              onChange={setUnit}
              options={[
                { value: 'page', label: 'pages' },
                { value: 'percent', label: '%' },
                { value: 'seconds', label: 'time (h:mm)' },
              ]}
            />
          </div>
        </div>
      )}

      {editions.length > 0 && (
        <div className="shelf-row">
          <label className="shelf-label" htmlFor="edition">
            Your edition
          </label>
          <EditionPicker id="edition" editions={editions} value={editionId} onChange={setEditionId} />
        </div>
      )}

      <fieldset className="reads">
        <legend className="shelf-label">Reading history</legend>
        {reads.length === 0 && <p className="muted">No read dates yet.</p>}
        <ul>
          {reads.map((read) => (
            <li key={read.key} className="read-row">
              <label>
                <span className="mono">Started</span>
                <input type="date" value={read.startedOn} onChange={(e) => updateRead(read.key, { startedOn: e.target.value })} />
              </label>
              <label>
                <span className="mono">Finished</span>
                <input type="date" value={read.finishedOn} onChange={(e) => updateRead(read.key, { finishedOn: e.target.value })} />
              </label>
              {!read.finishedOn && (
                <label className="read-unknown">
                  <input
                    type="checkbox"
                    checked={read.finishedDateUnknown}
                    onChange={(e) => updateRead(read.key, { finishedDateUnknown: e.target.checked })}
                  />
                  <span className="mono">Finished, date unknown</span>
                </label>
              )}
              <button type="button" className="link-button" onClick={() => setReads(reads.filter((r) => r.key !== read.key))}>
                Remove
              </button>
            </li>
          ))}
        </ul>
        <button
          type="button"
          className="link-button"
          onClick={() =>
            setReads([...reads, { key: crypto.randomUUID(), id: null, startedOn: '', finishedOn: '', finishedDateUnknown: false }])
          }
        >
          Add another read
        </button>
      </fieldset>

      {problem && (
        <p className="form-message error" role="alert">
          {problem}
        </p>
      )}

      <div className="shelf-actions">
        <button type="submit" className="primary-button" disabled={busy}>
          {busy ? 'Saving…' : 'Save'}
        </button>
        <button type="button" className="link-button" onClick={onCancel}>
          Cancel
        </button>
        <button
          type="button"
          className="link-button shelf-remove"
          disabled={busy}
          onClick={() => {
            if (
              window.confirm(
                `Remove this book from your library? Its rating, ${entry.review ? 'review, ' : ''}progress, and read dates will be deleted.`,
              )
            ) {
              onRemove()
            }
          }}
        >
          Remove from library
        </button>
      </div>
    </form>
  )
}

function progressSummary(entry: LibraryEntry): string {
  const { progressUnit: unit, progressValue: value, progressPercent: percent, progressTotal: total } = entry
  if (unit === null || value === null) {
    return 'No progress recorded yet.'
  }
  const done =
    unit === 'page'
      ? `Page ${value}${total ? ` of ${total}` : ''}`
      : unit === 'seconds'
        ? `${formatDuration(value)}${total ? ` of ${formatDuration(total)}` : ''}`
        : null
  const share = percent === null ? null : `${Math.round(percent)}%`
  return [share, done].filter(Boolean).join(' · ') || `${value}`
}

function formatValue(unit: ProgressUnit, value: number): string {
  if (unit !== 'seconds') {
    return String(value)
  }
  const minutes = Math.round(value / 60)
  return `${Math.floor(minutes / 60)}:${String(minutes % 60).padStart(2, '0')}`
}

function parseValue(unit: ProgressUnit, text: string): number | null {
  const trimmed = text.trim()
  if (unit === 'seconds') {
    const match = /^(\d+)(?::(\d{1,2}))?$/.exec(trimmed)
    return match ? (Number(match[1]) * 60 + Number(match[2] ?? 0)) * 60 : null
  }
  const value = Number(trimmed)
  if (trimmed === '' || !Number.isFinite(value) || value < 0 || (unit === 'percent' && value > 100)) {
    return null
  }
  return value
}
