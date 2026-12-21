import { useState } from 'react'
import { Link } from 'react-router'
import { bannerDismissed, dismissBanner, reviewYear, yearReviewPath } from '../yearReview'

/**
 * Points the signed-in reader to their Year in Review while it's open, on the home page and their profile. Dismissing it
 * hides it on this device until next year's.
 */
export function YearReviewBanner({ username }: { username: string }) {
  const year = reviewYear()
  const [dismissed, setDismissed] = useState(() => year !== null && bannerDismissed(year))
  if (year === null || dismissed) {
    return null
  }
  return (
    <aside className="notice year-review-banner" aria-label="Year in Review">
      <Link to={yearReviewPath(username)}>Your {year} in books is ready</Link>
      <button
        type="button"
        className="link-button"
        onClick={() => {
          dismissBanner(year)
          setDismissed(true)
        }}
      >
        Dismiss
      </button>
    </aside>
  )
}
