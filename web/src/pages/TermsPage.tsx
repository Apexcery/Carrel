import { Link } from 'react-router'
import { Contact } from '../components/Contact'
import { LEGAL_UPDATED } from '../legal'
import { usePageTitle } from '../pageTitle'

/**
 * The terms of use, including what the UK Online Safety Act asks a service to tell its users: how they're protected from
 * illegal content, how to report it, and how to complain. Only promise what's actually done (see docs/operations.md).
 */
export function TermsPage() {
  usePageTitle('Terms')
  return (
    <article className="legal">
      <header className="search-header">
        <h1 className="search-title">Terms</h1>
        <p className="muted mono">Last updated {LEGAL_UPDATED}</p>
      </header>

      <p className="legal-lede">
        These are the rules for using Carrel, on the website and in the Android app, and what happens when something
        breaks them. By creating an account, you agree to them.
      </p>

      <h2>Your account</h2>
      <p>
        You must be 13 or over to create an account. Keep your password to yourself, and don’t pretend to be someone
        else. You can delete your account at any time in Settings, under Account.
      </p>

      <h2>What you share</h2>
      <p>
        What you write and upload stays yours. You let Carrel store it and show it to the people your settings allow, as
        the <Link to="/privacy">privacy notice</Link> explains, until you delete it.
      </p>

      <h2>What isn’t allowed</h2>
      <p>
        These rules cover everything other people can see: your reviews, username, profile picture, and shelf names.
        Don’t share anything that:
      </p>
      <ul>
        <li>
          is illegal, including anything that promotes terrorism, sexually exploits or abuses children, stirs up hatred,
          or encourages suicide or self-harm;
        </li>
        <li>threatens, harasses, or bullies someone;</li>
        <li>attacks people for who they are, such as their race, religion, disability, sex, gender, or sexuality;</li>
        <li>is pornographic, or an intimate picture of someone shared without their consent;</li>
        <li>gives away someone’s private information;</li>
        <li>is a scam, spam, or advertising; or</li>
        <li>copies someone else’s work without permission (see <Link to="/copyright">Copyright</Link>).</li>
      </ul>
      <p>
        Books deal with difficult subjects, and reviews can too. Discussing them, or strongly disliking a book, is fine.
        Don’t try to break into Carrel, overload it, or collect other readers’ information from it either.
      </p>

      <h2>How you’re protected from illegal content</h2>
      <ul>
        <li>
          Anyone can report something, and reports are read by a person. Anything that appears to be illegal is hidden or
          removed as soon as possible once Carrel knows about it. That applies to every kind of illegal content,
          including terrorism and child sexual abuse, which are also reported to the authorities where the law requires.
        </li>
        <li>
          Slurs and strong swearing in reviews are automatically replaced with asterisks for everyone but the writer.
          This only matches a list of words, and doesn’t hide a review or affect an account.
        </li>
        <li>
          Readers can’t send each other messages, and other readers’ reviews never appear on book pages. You can make
          your profile private, so nobody new can follow you unless you let them, and remove a follower at any time.
        </li>
      </ul>
      <p>
        Reviews and pictures aren’t checked before they appear, so please report anything that shouldn’t be here. If
        someone is in immediate danger, call 999, or your local emergency number.
      </p>

      <h2>Reporting something</h2>
      <p>
        Use the Report link beside a review. For anything else, such as a username, picture, or shelf name, email the
        address below with the web address of the page and what’s wrong with it. You don’t need an account.
      </p>
      <Contact subject="reports and complaints" />

      <h2>What happens when the rules are broken</h2>
      <p>
        What breaks the rules may be hidden or removed. If it’s serious, or keeps happening, the account may be closed.
      </p>

      <h2>Complaints</h2>
      <p>
        Email the same address if you think something of yours was hidden or removed by mistake, your account was closed
        unfairly, a report wasn’t dealt with properly, or Carrel isn’t meeting its duties on illegal content. Say what
        happened and what you’d like done. It will be looked at again, you’ll be told the outcome, and anything hidden or
        removed by mistake will be put back where that’s possible.
      </p>
      <p>
        If your content is removed, or your account is closed, in a way that breaks these terms, you may also have the
        right to bring a claim in court.
      </p>

      <h2>The service</h2>
      <p>
        Carrel is free and run by one person, so it may sometimes be unavailable, change, or lose something. You can
        download a copy of your library in Settings, under Import &amp; Export. Book information comes from other
        services and may be wrong. Reviews are their writers’ opinions, not Carrel’s. Nothing in these terms takes away
        rights the law gives you.
      </p>

      <h2>Changes</h2>
      <p>
        If these terms change in a way that matters, Carrel will say so on the site. The date at the top shows when they
        last changed.
      </p>
    </article>
  )
}
