// The API responses the screenshots are taken with, on the website (readme.spec.ts) and in the app (the Android
// screenshot test, which reads them from export-fixtures.ts's JSON), so neither reaches the real API or Supabase.
// They're typed against src/types.ts, so `npx tsc -b` notices when the API's shapes change.
//
// The pictures in images/ are public domain: book covers from Project Gutenberg (pg<ebook number>.jpg), and Arthur
// Conan Doyle's photograph by Walter Benington, 1914, from Wikimedia Commons.

import type {
  AuthorDetail,
  BookDetail,
  BookSuggestion,
  CustomShelf,
  DiscoverShelves,
  GenrePicks,
  LibraryItem,
  OwnFollows,
  Profile,
  Reader,
  ReadingStatus,
  RelatedBooks,
  SeriesDetail,
  TopGenrePicks,
} from '../src/types.ts'

/** The day the screenshots show: the website's clock is set to it, and the reading history leads up to it. */
export const TODAY = '2026-11-20'
export const USERNAME = 'EleanorReads'
/** The mock API's address (the debug app's and the local website's), which serves images/ at /images/. */
export const API_URL = 'http://localhost:5155'

const image = (file: string) => `${API_URL}/images/${file}`

interface CatalogueBook {
  id: number
  /** Its Project Gutenberg ebook number, whose cover it has. */
  pg: number
  title: string
  author: string
  year: number
  pages: number
  rating: number
  ratings: number
  series?: { hardcoverId: number; name: string; position: number }
  genres?: string[]
  description?: string
}

const SHERLOCK = { hardcoverId: 9101, name: 'Sherlock Holmes' }
const ALICE = { hardcoverId: 9102, name: 'Alice' }
const AUTHOR_IDS: Record<string, number> = { 'Arthur Conan Doyle': 9001, 'Jane Austen': 9002 }

const CATALOGUE: CatalogueBook[] = [
  {
    id: 1, pg: 244, title: 'A Study in Scarlet', author: 'Arthur Conan Doyle', year: 1887, pages: 108, rating: 4.01, ratings: 1179,
    series: { ...SHERLOCK, position: 1 }, genres: ['Classics', 'Crime', 'Mystery'],
    description: 'Dr John Watson, back from Afghanistan with a wound and little money, takes rooms at 221B Baker Street with a stranger who seems to know everything about him at a glance. Then a man is found dead in an empty house in Brixton, with the word RACHE written in blood on the wall, and Sherlock Holmes takes his first case.',
  },
  { id: 2, pg: 2097, title: 'The Sign of Four', author: 'Arthur Conan Doyle', year: 1890, pages: 160, rating: 3.94, ratings: 892, series: { ...SHERLOCK, position: 2 } },
  { id: 3, pg: 1661, title: 'The Adventures of Sherlock Holmes', author: 'Arthur Conan Doyle', year: 1892, pages: 307, rating: 4.31, ratings: 2410, series: { ...SHERLOCK, position: 3 } },
  { id: 4, pg: 834, title: 'The Memoirs of Sherlock Holmes', author: 'Arthur Conan Doyle', year: 1894, pages: 279, rating: 4.25, ratings: 731, series: { ...SHERLOCK, position: 4 } },
  { id: 5, pg: 2852, title: 'The Hound of the Baskervilles', author: 'Arthur Conan Doyle', year: 1902, pages: 248, rating: 4.12, ratings: 1866, series: { ...SHERLOCK, position: 5 } },
  { id: 6, pg: 108, title: 'The Return of Sherlock Holmes', author: 'Arthur Conan Doyle', year: 1905, pages: 403, rating: 4.29, ratings: 512, series: { ...SHERLOCK, position: 6 } },
  {
    id: 7, pg: 1342, title: 'Pride and Prejudice', author: 'Jane Austen', year: 1813, pages: 432, rating: 4.16, ratings: 3920,
    genres: ['Classics', 'Family & Relationships', 'Historical Fiction', 'Literature', 'Romance'],
    description: 'Mrs Bennet has five unmarried daughters and one ambition. When the wealthy Mr Bingley takes Netherfield Park, his friend Mr Darcy comes too, and Elizabeth Bennet decides within an evening that he is the proudest, most disagreeable man in the world.\n\nAusten’s best-loved novel is a comedy of first impressions, and of how slowly they give way.',
  },
  { id: 8, pg: 158, title: 'Emma', author: 'Jane Austen', year: 1815, pages: 474, rating: 4.03, ratings: 1650 },
  { id: 9, pg: 105, title: 'Persuasion', author: 'Jane Austen', year: 1817, pages: 249, rating: 4.15, ratings: 1302 },
  { id: 10, pg: 161, title: 'Sense and Sensibility', author: 'Jane Austen', year: 1811, pages: 409, rating: 4.08, ratings: 1488 },
  { id: 11, pg: 121, title: 'Northanger Abbey', author: 'Jane Austen', year: 1817, pages: 251, rating: 3.84, ratings: 912 },
  { id: 12, pg: 1260, title: 'Jane Eyre', author: 'Charlotte Brontë', year: 1847, pages: 532, rating: 4.15, ratings: 3304 },
  { id: 13, pg: 768, title: 'Wuthering Heights', author: 'Emily Brontë', year: 1847, pages: 416, rating: 3.88, ratings: 2875 },
  { id: 14, pg: 84, title: 'Frankenstein', author: 'Mary Shelley', year: 1818, pages: 280, rating: 3.86, ratings: 2950 },
  { id: 15, pg: 345, title: 'Dracula', author: 'Bram Stoker', year: 1897, pages: 418, rating: 4.02, ratings: 2210 },
  { id: 16, pg: 583, title: 'The Woman in White', author: 'Wilkie Collins', year: 1859, pages: 672, rating: 4.01, ratings: 704 },
  { id: 17, pg: 155, title: 'The Moonstone', author: 'Wilkie Collins', year: 1868, pages: 528, rating: 3.92, ratings: 511 },
  { id: 18, pg: 2701, title: 'Moby-Dick', author: 'Herman Melville', year: 1851, pages: 635, rating: 3.53, ratings: 1983 },
  { id: 19, pg: 145, title: 'Middlemarch', author: 'George Eliot', year: 1871, pages: 880, rating: 4.02, ratings: 801 },
  { id: 20, pg: 1400, title: 'Great Expectations', author: 'Charles Dickens', year: 1861, pages: 505, rating: 3.79, ratings: 2290 },
  { id: 21, pg: 35, title: 'The Time Machine', author: 'H. G. Wells', year: 1895, pages: 118, rating: 3.89, ratings: 1720 },
  { id: 22, pg: 36, title: 'The War of the Worlds', author: 'H. G. Wells', year: 1898, pages: 192, rating: 3.83, ratings: 1404 },
  { id: 23, pg: 2600, title: 'War and Peace', author: 'Leo Tolstoy', year: 1869, pages: 1225, rating: 4.13, ratings: 1580 },
  { id: 24, pg: 1399, title: 'Anna Karenina', author: 'Leo Tolstoy', year: 1878, pages: 864, rating: 4.09, ratings: 1702 },
  { id: 25, pg: 2554, title: 'Crime and Punishment', author: 'Fyodor Dostoevsky', year: 1866, pages: 545, rating: 4.27, ratings: 2066 },
  { id: 26, pg: 4300, title: 'Ulysses', author: 'James Joyce', year: 1922, pages: 730, rating: 3.74, ratings: 688 },
  { id: 27, pg: 209, title: 'The Turn of the Screw', author: 'Henry James', year: 1898, pages: 121, rating: 3.44, ratings: 940 },
  { id: 28, pg: 43, title: 'Strange Case of Dr Jekyll and Mr Hyde', author: 'Robert Louis Stevenson', year: 1886, pages: 92, rating: 3.82, ratings: 1610 },
  { id: 29, pg: 120, title: 'Treasure Island', author: 'Robert Louis Stevenson', year: 1883, pages: 292, rating: 3.85, ratings: 1205 },
  { id: 30, pg: 174, title: 'The Picture of Dorian Gray', author: 'Oscar Wilde', year: 1890, pages: 254, rating: 4.11, ratings: 2740 },
  { id: 31, pg: 11, title: 'Alice’s Adventures in Wonderland', author: 'Lewis Carroll', year: 1865, pages: 96, rating: 4.03, ratings: 2380, series: { ...ALICE, position: 1 } },
  { id: 32, pg: 12, title: 'Through the Looking-Glass', author: 'Lewis Carroll', year: 1871, pages: 144, rating: 4.06, ratings: 802, series: { ...ALICE, position: 2 } },
  { id: 33, pg: 4276, title: 'North and South', author: 'Elizabeth Gaskell', year: 1854, pages: 521, rating: 4.13, ratings: 1012 },
]

const book = (id: number) => CATALOGUE.find((b) => b.id === id)!
const hardcoverId = (b: CatalogueBook) => 500 + b.id
const cover = (b: CatalogueBook) => image(`pg${b.pg}.jpg`)

/** What the reader has shelved, newest change first (as the API sends it). */
interface Shelved {
  id: number
  status: ReadingStatus
  rating?: number
  /** For a book being read. */
  percent?: number
  /** When it was finished (read) or last changed. */
  on: string
}

const LIBRARY: Shelved[] = [
  { id: 1, status: 'reading', percent: 62, on: '2026-11-18' },
  { id: 7, status: 'read', rating: 5, on: '2026-11-10' },
  { id: 18, status: 'reading', percent: 19, on: '2026-11-02' },
  { id: 33, status: 'read', rating: 4.5, on: '2026-10-24' },
  { id: 25, status: 'read', rating: 5, on: '2026-10-06' },
  { id: 15, status: 'read', rating: 4, on: '2026-08-27' },
  { id: 12, status: 'read', rating: 5, on: '2026-08-09' },
  { id: 27, status: 'read', rating: 3, on: '2026-07-21' },
  { id: 13, status: 'read', rating: 3.5, on: '2026-06-28' },
  { id: 16, status: 'read', rating: 4, on: '2026-06-07' },
  { id: 30, status: 'read', rating: 4, on: '2026-05-16' },
  { id: 14, status: 'read', rating: 4, on: '2026-04-25' },
  { id: 20, status: 'read', rating: 3.5, on: '2026-04-04' },
  { id: 28, status: 'read', rating: 3.5, on: '2026-03-14' },
  { id: 21, status: 'read', rating: 4, on: '2026-02-19' },
  { id: 31, status: 'read', rating: 4, on: '2026-01-22' },
  { id: 26, status: 'did_not_finish', on: '2026-09-12' },
  { id: 19, status: 'paused', percent: 41, on: '2026-09-30' },
  { id: 23, status: 'want_to_read', on: '2026-11-15' },
  { id: 24, status: 'want_to_read', on: '2026-11-08' },
  { id: 17, status: 'want_to_read', on: '2026-10-29' },
  { id: 29, status: 'want_to_read', on: '2026-10-11' },
  { id: 22, status: 'want_to_read', on: '2026-09-03' },
  { id: 4, status: 'want_to_read', on: '2026-07-30' },
  { id: 5, status: 'want_to_read', on: '2026-06-15' },
]

const GOALS = [{ year: 2026, books: 15 }]

const libraryBook = (b: CatalogueBook): LibraryItem['book'] => ({
  id: b.id,
  hardcoverId: hardcoverId(b),
  title: b.title,
  authors: [b.author],
  coverUrl: cover(b),
  series: b.series ? { id: b.series.hardcoverId, hardcoverId: b.series.hardcoverId, name: b.series.name, position: b.series.position } : null,
  firstPublishedYear: b.year,
  hardcoverRating: b.rating,
  hardcoverRatingsCount: b.ratings,
  pageCount: b.pages,
})

const libraryItem = (s: Shelved, index: number): LibraryItem => {
  const b = book(s.id)
  const at = `${s.on}T19:30:00Z`
  return {
    entry: {
      id: 100 + index,
      bookId: b.id,
      status: s.status,
      rating: s.rating ?? null,
      editionId: 1000 + b.id,
      progressUnit: s.percent === undefined ? null : 'page',
      progressValue: s.percent === undefined ? null : Math.round((b.pages * s.percent) / 100),
      progressPercent: s.percent ?? null,
      progressTotal: b.pages,
      addedAt: at,
      updatedAt: at,
      reads: s.status === 'read' ? [{ id: 200 + index, startedOn: null, finishedOn: s.on, finishedDateUnknown: false }] : [],
    },
    book: libraryBook(b),
  }
}

const suggestion = (b: CatalogueBook): BookSuggestion => ({
  hardcoverId: hardcoverId(b),
  title: b.title,
  authors: [b.author],
  releaseYear: b.year,
  coverUrl: cover(b),
  seriesName: b.series?.name ?? null,
  seriesPosition: b.series?.position ?? null,
})

const suggestions = (...ids: number[]) => ids.map((id) => suggestion(book(id)))

const bookDetail = (b: CatalogueBook): BookDetail => ({
  id: b.id,
  hardcoverId: hardcoverId(b),
  title: b.title,
  subtitle: null,
  description: b.description ?? null,
  descriptionSource: b.description ? 'hardcover' : null,
  descriptionUrl: null,
  coverUrl: cover(b),
  firstPublishedYear: b.year,
  hardcoverRating: b.rating,
  hardcoverRatingsCount: b.ratings,
  authors: [{ id: 300 + b.id, hardcoverId: AUTHOR_IDS[b.author] ?? null, name: b.author, role: 'author' }],
  series: b.series ? [{ id: b.series.hardcoverId, hardcoverId: b.series.hardcoverId, name: b.series.name, position: b.series.position }] : [],
  genres: b.genres ?? ['Classics'],
  editions: [{
    id: 1000 + b.id,
    isbn13: null,
    isbn10: null,
    format: 'print',
    pageCount: b.pages,
    audioSeconds: null,
    publisher: null,
    releaseDate: `${b.year}-01-01`,
    language: 'English',
    coverUrl: cover(b),
  }],
})

const NO_RELATED: RelatedBooks = { similar: [], author: null, authorHardcoverId: null, byAuthor: [] }

const RELATED: Record<number, RelatedBooks> = {
  1: { similar: suggestions(5, 17, 15, 22), author: 'Arthur Conan Doyle', authorHardcoverId: 9001, byAuthor: suggestions(2, 3, 4, 5, 6) },
  7: { similar: suggestions(9, 12, 19, 33, 10), author: 'Jane Austen', authorHardcoverId: 9002, byAuthor: suggestions(8, 9, 10, 11) },
}

const SHELVES: CustomShelf[] = [
  { id: 1, name: 'Gothic', ids: [16, 13, 12, 27, 15, 14] },
  { id: 2, name: 'The Russians', ids: [23, 25, 24] },
].map(({ id, name, ids }) => ({
  id,
  name,
  isPublic: true,
  books: ids.map((bookId) => ({ book: libraryBook(book(bookId)), addedAt: `${LIBRARY.find((s) => s.id === bookId)!.on}T19:31:00Z` })),
}))

const SHERLOCK_SERIES: SeriesDetail = {
  hardcoverId: SHERLOCK.hardcoverId,
  name: SHERLOCK.name,
  author: 'Arthur Conan Doyle',
  isCompleted: true,
  books: CATALOGUE.filter((b) => b.series?.hardcoverId === SHERLOCK.hardcoverId).map((b) => ({
    hardcoverId: hardcoverId(b),
    position: b.series!.position,
    title: b.title,
    authors: [b.author],
    releaseYear: b.year,
    coverUrl: cover(b),
    hardcoverRating: b.rating,
    hardcoverRatingsCount: b.ratings,
  })),
  otherBooks: [],
}

const CONAN_DOYLE: AuthorDetail = {
  hardcoverId: 9001,
  name: 'Arthur Conan Doyle',
  photoUrl: image('conan-doyle.jpg'),
  bornYear: 1859,
  deathYear: 1930,
  location: 'Scotland',
  bio: 'Sir Arthur Conan Doyle (1859–1930) was a Scottish doctor and writer, best known for the detective Sherlock Holmes, who first appeared in A Study in Scarlet in 1887. He also wrote historical novels, science fiction, plays, poetry, and history, and campaigned for the wrongly convicted.',
  series: [{ hardcoverId: SHERLOCK.hardcoverId, name: SHERLOCK.name, books: suggestions(1, 2, 3, 4, 5, 6) }],
  standalones: [],
}

/** Every response the screenshots need, by the API path (without its query) that returns it. */
export function fixtures(): Record<string, unknown> {
  const library = LIBRARY.map(libraryItem)
  const profile: Profile = { username: USERNAME, isPublic: true, avatarUrl: null, goals: GOALS }
  const follows: OwnFollows = { followingCount: 12, followersCount: 8, requests: [] }
  const reader: Reader = {
    username: USERNAME,
    isPublic: true,
    avatarUrl: null,
    goals: GOALS,
    library,
    shelves: SHELVES,
    followingCount: follows.followingCount,
    followersCount: follows.followersCount,
    follow: null,
    restricted: false,
  }
  const discover: DiscoverShelves = {
    popular: suggestions(3, 5, 9, 24, 30, 22),
    newReleases: suggestions(32, 6, 11, 17, 29),
    comingSoon: suggestions(2, 4, 10, 8),
    topRated: suggestions(3, 6, 25, 9, 4),
  }
  const genrePicks: GenrePicks = { genre: 'Classics', books: suggestions(3, 9, 8, 10, 6, 11) }
  const topGenrePicks: TopGenrePicks[] = [{ genre: 'Classics', readerBooks: 14, books: genrePicks.books }]

  const responses: Record<string, unknown> = {
    '/profile': profile,
    '/profile/follows': follows,
    '/library': library,
    '/shelves': SHELVES,
    [`/readers/${USERNAME}`]: reader,
    '/library/next-in-series': suggestions(2, 32),
    '/library/genre-picks': genrePicks,
    '/library/genre-picks/top': topGenrePicks,
    '/library/top-genres': [{ name: 'Classics', slug: 'classics' }],
    '/discover': discover,
    '/authors/hardcover/9001': CONAN_DOYLE,
    [`/series/hardcover/${SHERLOCK.hardcoverId}`]: SHERLOCK_SERIES,
  }
  for (const item of library) responses[`/library/books/${item.book.id}`] = item.entry
  for (const b of CATALOGUE) {
    responses[`/books/${b.id}`] = bookDetail(b)
    responses[`/books/hardcover/${hardcoverId(b)}`] = bookDetail(b)
    responses[`/books/${b.id}/related`] = RELATED[b.id] ?? NO_RELATED
  }
  return responses
}
