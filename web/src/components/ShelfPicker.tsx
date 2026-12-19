import { useId, useState, type FormEvent } from 'react'
import { Popover, PopoverButton, PopoverPanel } from '@headlessui/react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { apiSend } from '../api'
import { CUSTOM_SHELVES_KEY, storeCustomShelf, useCustomShelves } from '../customShelves'
import { STATUS_LABELS } from '../format'
import type { CustomShelf, ReadingStatus } from '../types'
import { ErrorNotice } from './ErrorNotice'

const STATUSES: ReadingStatus[] = ['want_to_read', 'reading', 'paused', 'read', 'did_not_finish']

/**
 * Where a book is for the signed-in reader, in one dropdown: its status (none until it's in the library), then the
 * custom shelves it's on, which work whether or not it's in the library. Each choice saves straight away. Searching the
 * shelves for a name that isn't one offers a new shelf (private) with the book on it.
 */
export function ShelfPicker({
  bookId,
  status,
  statusBusy,
  onStatus,
}: {
  bookId: number
  status: ReadingStatus | null
  statusBusy: boolean
  onStatus: (status: ReadingStatus) => void
}) {
  const queryClient = useQueryClient()
  const shelves = useCustomShelves()
  const [query, setQuery] = useState('')
  const radioName = useId()

  const toggle = useMutation({
    mutationFn: ({ shelf, on }: { shelf: CustomShelf; on: boolean }) =>
      apiSend<CustomShelf>(on ? 'PUT' : 'DELETE', `/shelves/${shelf.id}/books/${bookId}`),
    onSuccess: (saved) => storeCustomShelf(queryClient, saved),
  })

  // Fetched again either way: a new shelf goes in A–Z order, and one made just before a failure still exists.
  const create = useMutation({
    mutationFn: async (name: string) => {
      const shelf = await apiSend<CustomShelf>('POST', '/shelves', { name })
      return apiSend<CustomShelf>('PUT', `/shelves/${shelf.id}/books/${bookId}`)
    },
    onSuccess: () => setQuery(''),
    onSettled: () => queryClient.invalidateQueries({ queryKey: CUSTOM_SHELVES_KEY }),
  })

  const all = shelves.data ?? []
  const onShelves = all.filter((shelf) => holds(shelf, bookId))
  const label = [status ? STATUS_LABELS[status] : 'Choose a status', onShelves.map((s) => s.name).join(', ')].filter(Boolean).join(' · ')

  const name = query.trim()
  const terms = name.toLowerCase().split(/\s+/).filter(Boolean)
  const matches = all.filter((shelf) => terms.every((term) => shelf.name.toLowerCase().includes(term)))
  const canCreate = name !== '' && !all.some((shelf) => shelf.name.toLowerCase() === name.toLowerCase())
  const busy = toggle.isPending || create.isPending

  function submit(event: FormEvent) {
    event.preventDefault()
    if (canCreate && !busy) {
      create.mutate(name)
    }
  }

  return (
    <Popover className="shelf-picker">
      {/* Opening or closing starts the search over. */}
      <PopoverButton className="shelf-picker-button" onClick={() => setQuery('')}>
        <span className="shelf-picker-label">{label}</span>
        <span aria-hidden="true">▾</span>
      </PopoverButton>
      <PopoverPanel anchor="bottom start" focus className="shelf-picker-panel">
        <fieldset>
          <legend className="shelf-picker-group">Status</legend>
          {STATUSES.map((s) => (
            <label key={s} className="shelf-picker-option">
              <input type="radio" name={radioName} checked={status === s} disabled={statusBusy} onChange={() => onStatus(s)} />
              {STATUS_LABELS[s]}
            </label>
          ))}
        </fieldset>

        <fieldset>
          <legend className="shelf-picker-group">Your shelves</legend>
          {shelves.isError ? (
            <ErrorNotice error={shelves.error} onRetry={() => shelves.refetch()} />
          ) : shelves.data ? (
            <>
              <form className="shelf-picker-search" onSubmit={submit}>
                <input
                  aria-label="Search your shelves, or name a new one"
                  value={query}
                  maxLength={50}
                  autoComplete="off"
                  placeholder={all.length > 0 ? 'Search or name a new shelf' : 'Name a new shelf'}
                  onChange={(e) => setQuery(e.target.value)}
                />
              </form>
              {matches.map((shelf) => {
                const on = holds(shelf, bookId)
                return (
                  <label key={shelf.id} className="shelf-picker-option">
                    <input type="checkbox" checked={on} disabled={busy} onChange={() => toggle.mutate({ shelf, on: !on })} />
                    {shelf.name}
                  </label>
                )
              })}
              {canCreate && (
                <button type="button" className="shelf-picker-new" disabled={busy} onClick={() => create.mutate(name)}>
                  {create.isPending ? 'Adding…' : `New shelf “${name}”`}
                </button>
              )}
            </>
          ) : (
            <p className="shelf-picker-empty">Loading…</p>
          )}
        </fieldset>

        {(toggle.error ?? create.error) && <ErrorNotice error={toggle.error ?? create.error} />}
      </PopoverPanel>
    </Popover>
  )
}

function holds(shelf: CustomShelf, bookId: number): boolean {
  return shelf.books.some((b) => b.book.id === bookId)
}
