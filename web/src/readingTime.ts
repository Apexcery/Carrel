// Time spent reading in the eReader, as in the Android app (data/ReadingTime.kt).
import { formatDuration } from './format'
import type { ReadingDay } from './types'

/** The start of the keys of everything worked out from reading sessions, to fetch it again when they change. */
export const SESSIONS_KEY = ['sessions']

export interface ReadingTime {
  /** Since Monday. */
  secondsThisWeek: number
  /** Days in a row with some reading, up to today, or yesterday when there's been none yet today. */
  streak: number
  longestStreak: number
}

/** A yyyy-mm-dd date as a count of days. */
const dayNumber = (date: string) => Date.parse(date) / 86_400_000

/** This week's reading and the streaks, on `today` (yyyy-mm-dd), from the days with any reading, oldest first. */
export function readingTime(days: ReadingDay[], today: string): ReadingTime {
  const now = dayNumber(today)
  // Day 0 was a Thursday.
  const monday = now - ((now + 3) % 7)
  let secondsThisWeek = 0
  let run = 0
  let longestStreak = 0
  let last: number | null = null
  for (const { date, seconds } of days) {
    const day = dayNumber(date)
    if (day >= monday) secondsThisWeek += seconds
    run = last !== null && day === last + 1 ? run + 1 : 1
    longestStreak = Math.max(longestStreak, run)
    last = day
  }
  return { secondsThisWeek, streak: last !== null && last >= now - 1 ? run : 0, longestStreak }
}

/** To the nearest minute, which can round up to a whole hour. */
export const formatReadingTime = (seconds: number) => formatDuration(Math.round(seconds / 60) * 60)
