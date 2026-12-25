import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { apiGet } from '../api'
import { formatDate, localToday } from '../format'
import { readPercent } from '../reader/progress'
import { formatReadingTime, readingTime, SESSIONS_KEY } from '../readingTime'
import type { BookSessions, ReadingDay } from '../types'

/**
 * The signed-in reader's own time in a book, in the eReader, with the latest sessions on request. Hidden until there is
 * some, or if it fails to load.
 */
export function BookReadingSessions({ bookId }: { bookId: number }) {
  const [open, setOpen] = useState(false)
  const { data } = useQuery({
    queryKey: [...SESSIONS_KEY, 'book', bookId],
    queryFn: () => apiGet<BookSessions>(`/library/books/${bookId}/sessions`),
  })
  if (!data || data.count === 0) {
    return null
  }
  return (
    <section className="reading-sessions">
      <h2 className="section-title">Reading sessions</h2>
      <dl className="year-stats">
        <div>
          <dt>Time read</dt>
          <dd>{formatReadingTime(data.seconds)}</dd>
        </div>
        <div>
          <dt>Sessions</dt>
          <dd>{data.count.toLocaleString()}</dd>
        </div>
      </dl>
      <button type="button" className="link-button" aria-expanded={open} onClick={() => setOpen(!open)}>
        {open ? 'Hide latest sessions' : 'Show latest sessions'}
      </button>
      {open && (
        <ol className="session-list mono" aria-label="Latest sessions">
          {data.latest.map((session, i) => {
            const from = readPercent(session.startProgression)
            const to = readPercent(session.endProgression)
            return (
              <li key={i}>
                <span>{formatDate(session.startedOn)}</span>
                <span>{formatReadingTime(session.seconds)}</span>
                <span>
                  {from !== to && (
                    <>
                      {from}% <span aria-hidden="true">→</span>
                      <span className="visually-hidden">to</span>{' '}
                    </>
                  )}
                  {to}%
                </span>
              </li>
            )
          })}
        </ol>
      )}
    </section>
  )
}

/** Time read this week and streaks of days read, on the reader's own profile. Hidden as above. */
export function TimeRead() {
  const { data } = useQuery({ queryKey: [...SESSIONS_KEY, 'days'], queryFn: () => apiGet<ReadingDay[]>('/library/sessions/days') })
  if (!data || data.length === 0) {
    return null
  }
  const { secondsThisWeek, streak, longestStreak } = readingTime(data, localToday())
  return (
    <section className="time-read">
      <h2 className="section-title">Time read</h2>
      <dl className="year-stats">
        <div>
          <dt>This week</dt>
          <dd>{formatReadingTime(secondsThisWeek)}</dd>
        </div>
        <div>
          <dt>Current streak</dt>
          <dd>{days(streak)}</dd>
        </div>
        <div>
          <dt>Longest streak</dt>
          <dd>{days(longestStreak)}</dd>
        </div>
      </dl>
    </section>
  )
}

const days = (count: number) => `${count.toLocaleString()} ${count === 1 ? 'day' : 'days'}`
