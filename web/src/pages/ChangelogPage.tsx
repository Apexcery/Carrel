import { Link } from 'react-router'
import { CHANGELOG } from '../changelog'
import { formatDate } from '../format'
import { usePageTitle } from '../pageTitle'

/** What's changed on the website and in the app, release by release (from changelog.ts). */
export function ChangelogPage() {
  usePageTitle('What’s new')
  return (
    <article className="legal">
      <header className="search-header">
        <h1 className="search-title">What’s new</h1>
      </header>

      <p className="legal-lede">
        What’s changed on the website and in the <Link to="/android">Android app</Link>, newest first.
      </p>

      {CHANGELOG.map((release) => (
        <section key={`${release.date}-${release.android ?? 'web'}`}>
          <h2>{formatDate(release.date)}</h2>
          {release.android && <p className="mono muted">Android app {release.android}</p>}
          <ul>
            {release.changes.map((change) => (
              <li key={change}>{change}</li>
            ))}
          </ul>
        </section>
      ))}
    </article>
  )
}
