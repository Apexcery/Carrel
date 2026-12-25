/**
 * What's changed in each release, newest first, shown at /changelog. Each release PR (dev into main) adds an entry,
 * written for readers: what they can now do, not how it was built. `android` is the app version that release published.
 */
export type Release = { date: string; android?: string; changes: string[] }

export const CHANGELOG: Release[] = [
  {
    date: '2026-12-25',
    android: '0.13.0',
    changes: [
      'Bookmark pages in the eReader, on the website and in the app, and find them again in a Bookmarks tab beside the contents. In books linked to Carrel, they’re on all your devices when you’re signed in.',
      'The eReader records how long you read when you’re signed in. See your time and latest sessions on a book’s page, and this week’s time and your reading streaks on your profile. Only you can see them, and you can turn recording off in Settings, under Account.',
      'Links to books, series, authors, and public profiles show a preview when you share them in chat apps and on social sites.',
      'Searching for a title and author together, like “circe madeline miller”, puts the right book first much more often.',
      'Fixed the eReader saying a newer version of a book was ready when only its details or cover had changed.',
      'Book descriptions no longer start with some “book of the year” lines from the publisher.',
    ],
  },
  {
    date: '2026-12-21',
    android: '0.12.0',
    changes: [
      'Write a review of any book in your library. Reviews show on your profile, or only to you if you tick Keep private, and you can hide spoilers until they’re tapped.',
      'Reviews come across when you import from Goodreads or StoryGraph, and they’re included in your exports.',
      'Follow other readers, and see what they’re reading in the Following tab on your home page. If your profile is private, you choose who can follow you.',
      'Search finds readers by username, with books, authors, and readers each in their own tab.',
      'Year in Review looks back at the books you finished this year. It’s open from 25 December to 7 January, from your home page and profile.',
      'A Terms page, covering what isn’t allowed, and how to report something or complain.',
    ],
  },
  {
    date: '2026-12-19',
    android: '0.11.0',
    changes: [
      'Your book’s status and shelves are now one button, on the website and in the app. It opens a list you can search, and you can make a new shelf from it.',
      'Long usernames stay on one line on profiles.',
      'Fixed the app’s Finished sheet sometimes opening too low, with the rating cut off.',
      'This What’s new page, linked from the footer and Settings.',
    ],
  },
  {
    date: '2026-12-02',
    android: '0.10.0',
    changes: [
      'The eReader’s pages turn with a page curl, on the website and in the app. In the app it follows your finger as you swipe. To turn pages instantly instead, choose Instant under Aa, then Page.',
    ],
  },
  {
    date: '2026-11-25',
    android: '0.9.0',
    changes: [
      'Genre pages have a Coming soon shelf and related genres, and the genres list shows your own top genres.',
      'Author pages are wider, with the bio beside a bigger photo and the author’s series as shelves.',
      'The dice picks a random book from any page: from your top genres when you’re signed in, otherwise from popular books.',
      'Fixed the app’s barcode scanner closing as it opened.',
    ],
  },
  {
    date: '2026-11-25',
    android: '0.8.0',
    changes: [
      'Make your own shelves, on the website and in the app, and show them on your profile.',
      'Scan a book’s barcode from the app’s search box to find it.',
      'Press the dice in the search box for a random book.',
    ],
  },
  {
    date: '2026-11-04',
    android: '0.7.1',
    changes: [
      'The eReader’s Aa menu is rearranged into Text, Page, and Footer tabs, with the themes as swatches, and each footer item can sit on the left, in the centre, or on the right.',
    ],
  },
  {
    date: '2026-10-30',
    android: '0.7.0',
    changes: [
      'Author pages, with a photo, a bio, and the author’s books and series, and authors in search results.',
      'Choose what the eReader’s footers show.',
    ],
  },
  {
    date: '2026-10-27',
    android: '0.6.1',
    changes: ['Fixed some books not opening in the app’s eReader.'],
  },
  {
    date: '2026-10-23',
    android: '0.6.0',
    changes: ['Choose the eReader’s theme, font, text size, spacing, and margins, on the website and in the app.'],
  },
  {
    date: '2026-10-15',
    android: '0.5.0',
    changes: [
      'Online libraries hide the reading list order column, and the app keeps reading lists in order.',
      'The up and down arrow keys turn pages in the website’s eReader.',
    ],
  },
  {
    date: '2026-10-14',
    changes: [
      'The website’s eReader hides its bars while you read, and stops at the end of the book.',
      'Browse online libraries by tabs and grids of covers, with a trail back to where you were.',
      'A book icon at the top of each page opens Reading.',
    ],
  },
  {
    date: '2026-10-13',
    changes: [
      'An eReader on the website, for EPUBs from your computer or from online (OPDS) libraries such as a Calibre content server. It shows one or two pages, and your place follows you between devices.',
    ],
  },
  {
    date: '2026-10-13',
    android: '0.4.0',
    changes: [
      'The app’s eReader shows the chapter and its pages in a footer, and keeps your place when you change the text size.',
    ],
  },
  {
    date: '2026-10-10',
    changes: [
      'A page for the Android app, with screenshots, release notes, and how to install it.',
      'Fixed the shelves’ arrows scrolling past the last book in Firefox.',
    ],
  },
  {
    date: '2026-10-10',
    android: '0.3.0',
    changes: [
      'Book descriptions from Google Books, which carries publishers’ own, without the marketing.',
      'The home page opens straight away with what it showed last time, then refreshes.',
    ],
  },
  {
    date: '2026-10-09',
    android: '0.2.0',
    changes: ['The app tells you when a new version is out, and installs it for you.'],
  },
  {
    date: '2026-10-09',
    android: '0.1.0',
    changes: [
      'The Android app: your library, search, and suggestions, offline changes that sync later, an eReader for your EPUBs and online libraries, links and sharing that open in the app, and home-screen shortcuts.',
      'Your place in a book follows you between devices.',
    ],
  },
  {
    date: '2026-10-07',
    changes: ['Profile pictures, larger views of pictures and covers, and genre pages with a genres list.'],
  },
  {
    date: '2026-10-06',
    changes: [
      'Public profiles, with your shelves and a reading goal for the year.',
      'Import your library from Goodreads or StoryGraph, and export it.',
      'Delete your book data without deleting your account.',
    ],
  },
  {
    date: '2026-10-05',
    changes: ['Suggestions on the home page, and a Paused shelf.'],
  },
  {
    date: '2026-10-04',
    changes: [
      'Carrel opens: search for books, see their editions and series, and keep a library of what you’re reading, with progress, ratings, and when you read each book.',
    ],
  },
]
