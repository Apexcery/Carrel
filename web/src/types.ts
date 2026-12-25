// Shapes returned by the Carrel API (see api/Carrel.Api/Books/BookDtos.cs).

export interface BookSearchResponse {
  found: number
  results: BookSearchResult[]
}

export interface BookSearchResult {
  hardcoverId: number | null
  openLibraryWorkId: string | null
  title: string
  subtitle: string | null
  authors: string[]
  releaseYear: number | null
  coverUrl: string | null
  hardcoverRating: number | null
  hardcoverRatingsCount: number | null
  seriesHardcoverId: number | null
  seriesName: string | null
  seriesPosition: number | null
}

export interface BookDetail {
  id: number
  hardcoverId: number | null
  title: string
  subtitle: string | null
  description: string | null
  descriptionSource: 'hardcover' | 'open_library' | 'google_books' | null
  descriptionUrl: string | null
  coverUrl: string | null
  firstPublishedYear: number | null
  hardcoverRating: number | null
  hardcoverRatingsCount: number | null
  authors: Contributor[]
  series: SeriesEntry[]
  genres: string[]
  editions: Edition[]
}

export interface Contributor {
  id: number
  /** Null for contributors only Open Library knows, who have no author page. */
  hardcoverId: number | null
  name: string
  role: string
}

export interface SeriesEntry {
  id: number
  hardcoverId: number | null
  name: string
  position: number | null
}

export interface Edition {
  id: number
  isbn13: string | null
  isbn10: string | null
  format: 'print' | 'ebook' | 'audio' | null
  pageCount: number | null
  audioSeconds: number | null
  publisher: string | null
  releaseDate: string | null
  language: string | null
  coverUrl: string | null
}

export interface SeriesDetail {
  hardcoverId: number
  name: string
  author: string | null
  isCompleted: boolean | null
  books: SeriesBook[]
  otherBooks: SeriesBook[]
}

export interface SeriesBook {
  hardcoverId: number
  position: number | null
  title: string
  authors: string[]
  releaseYear: number | null
  coverUrl: string | null
  hardcoverRating: number | null
  hardcoverRatingsCount: number | null
}

/** A suggested book from Hardcover; opening it imports it. */
export interface BookSuggestion {
  hardcoverId: number
  title: string
  authors: string[]
  releaseYear: number | null
  coverUrl: string | null
  seriesName: string | null
  seriesPosition: number | null
}

export interface RelatedBooks {
  similar: BookSuggestion[]
  /** The book's first author, whose other books are in byAuthor. */
  author: string | null
  authorHardcoverId: number | null
  byAuthor: BookSuggestion[]
}

/** An author's page: their books grouped by series (most read first), then the books in no series. */
export interface AuthorDetail {
  hardcoverId: number
  name: string
  photoUrl: string | null
  bornYear: number | null
  deathYear: number | null
  location: string | null
  bio: string | null
  series: AuthorSeries[]
  standalones: BookSuggestion[]
}

export interface AuthorSeries {
  hardcoverId: number
  name: string
  books: BookSuggestion[]
}

/** An author search hit; knownFor holds a few of their most read titles. */
export interface AuthorSearchResult {
  hardcoverId: number
  name: string
  photoUrl: string | null
  knownFor: string[]
}

/** Popular books in the reader's top genre; genre is null until their books have one. */
export interface GenrePicks {
  genre: string | null
  books: BookSuggestion[]
}

/** Popular books in one of the reader's top genres, and how many of the books they've read or are reading have it. */
export interface TopGenrePicks {
  genre: string
  readerBooks: number
  books: BookSuggestion[]
}

export interface GenreLink {
  name: string
  slug: string
}

/**
 * The genres listed for browsing, in two groups, and the rest of Hardcover's well-used genres (most used first) for
 * searching; other is empty while Hardcover can't be reached.
 */
export interface GenreIndex {
  fiction: GenreLink[]
  nonfiction: GenreLink[]
  other: GenreLink[]
}

/** A genre's page: its most read books, its best rated, and its popular new releases. */
export interface GenreShelves {
  name: string
  popular: BookSuggestion[]
  topRated: BookSuggestion[]
  newReleases: BookSuggestion[]
  comingSoon: BookSuggestion[]
  /** The genres that come up most on the shelves' books. */
  related: GenreLink[]
}

/** The Discover shelves on the home page, the same for every reader. */
export interface DiscoverShelves {
  popular: BookSuggestion[]
  newReleases: BookSuggestion[]
  comingSoon: BookSuggestion[]
  topRated: BookSuggestion[]
}

export type ReadingStatus = 'want_to_read' | 'reading' | 'paused' | 'read' | 'did_not_finish'
export type ProgressUnit = 'page' | 'percent' | 'seconds'

export interface LibraryEntry {
  id: number
  bookId: number
  status: ReadingStatus
  rating: number | null
  editionId: number | null
  progressUnit: ProgressUnit | null
  progressValue: number | null
  progressPercent: number | null
  /** Pages or seconds in the edition used for progress, when known. */
  progressTotal: number | null
  addedAt: string
  updatedAt: string
  reads: Read[]
  /** Visitors only get public reviews. An API from before reviews sends none. */
  review?: Review | null
}

export interface Review {
  text: string
  containsSpoilers: boolean
  isPrivate: boolean
  reviewedAt: string
  /** When the text last changed, if it has since it was written. */
  editedAt: string | null
}

export interface Read {
  id: number
  startedOn: string | null
  finishedOn: string | null
  /** Finished, but when isn't known; never set alongside finishedOn. */
  finishedDateUnknown: boolean
}

export interface SaveEntryRequest {
  status: ReadingStatus
  editionId: number | null
  rating: number | null
  progressUnit: ProgressUnit | null
  progressValue: number | null
  today: string
  /** When given, replaces the reading history: reads with an id are updated, without one added, missing ones deleted. */
  reads?: { id: number | null; startedOn: string | null; finishedOn: string | null; finishedDateUnknown: boolean }[]
  /** When given, replaces the review (empty text removes it); left out, the review stays as it is. */
  review?: { text: string; containsSpoilers: boolean; isPrivate: boolean }
}

export interface LibraryItem {
  entry: LibraryEntry
  book: {
    id: number
    hardcoverId: number | null
    title: string
    authors: string[]
    coverUrl: string | null
    series: SeriesEntry | null
    firstPublishedYear: number | null
    hardcoverRating: number | null
    hardcoverRatingsCount: number | null
    /** From the reader's edition, else the first edition with one. */
    pageCount: number | null
  }
}

/** How many books a reader means to finish in a year. */
export interface ReadingGoal {
  year: number
  books: number
}

export interface Profile {
  /** Null until the reader chooses one. */
  username: string | null
  /** Whether anyone can see the reader's profile and library; if not, only they can. */
  isPublic: boolean
  /** Null without a picture. */
  avatarUrl: string | null
  /** Every year's goal the reader has set, oldest first. */
  goals: ReadingGoal[]
  /** Whether time spent in the eReader is recorded. Missing from a profile saved in this browser before it was. */
  recordsSessions?: boolean
}

/**
 * A shelf the reader named themselves; a book can be on any number of them, in the library or not. Only public ones
 * show on the profile.
 */
export interface CustomShelf {
  id: number
  name: string
  isPublic: boolean
  /** Most recently shelved first. */
  books: ShelvedBook[]
}

/** A book on a custom shelf, and when it was put there. */
export interface ShelvedBook {
  book: LibraryItem['book']
  addedAt: string
}

/** A reader's profile page: their username, reading goals, whole library, and custom shelves. */
export interface Reader {
  username: string
  isPublic: boolean
  avatarUrl: string | null
  goals: ReadingGoal[]
  library: LibraryItem[]
  /** Another reader's public shelves; all of the signed-in reader's own. */
  shelves: CustomShelf[]
  /** Approved follows only; requests don't count. */
  followingCount: number
  followersCount: number
  /** Where the viewer stands with this reader; null signed out, and on the reader's own profile. */
  follow: FollowState | null
  /**
   * A private profile seen by a signed-in reader who isn't an approved follower: only the username and follow state,
   * so they can ask to follow.
   */
  restricted: boolean
}

/** Requested is a request to follow a private profile, waiting for its reader. */
export type FollowState = 'none' | 'requested' | 'following'

export interface FollowResult {
  follow: FollowState
}

/** A reader in a follower list or the requests list. */
export interface ReaderSummary {
  username: string
  avatarUrl: string | null
}

/** A page of a follower or following list, and how many in the whole list have profiles the viewer can't see. */
export interface FollowList {
  readers: ReaderSummary[]
  hasMore: boolean
  hidden: number
}

/** The signed-in reader's own follow counts, and the requests to follow them, newest first. */
export interface OwnFollows {
  followingCount: number
  followersCount: number
  requests: (ReaderSummary & { requestedAt: string })[]
}

export type ActivityKind = 'started' | 'finished' | 'did_not_finish' | 'reviewed'

/** Something a reader the signed-in reader follows did with a book. */
export interface FeedItem {
  id: number
  kind: ActivityKind
  occurredAt: string
  reader: ReaderSummary
  book: LibraryItem['book']
  /** As it is now, for a book finished or reviewed. */
  rating: number | null
  /** For a review only. */
  review: Review | null
}

/** A page of the feed, latest first; next asks for the page after it, and is null on the last. */
export interface Feed {
  items: FeedItem[]
  next: string | null
}

export interface UsernameAvailability {
  available: boolean
  reason: string | null
}

export type ImportSource = 'goodreads' | 'story_graph' | 'carrel'

/** Matching rows to books, waiting for Hardcover's daily allowance, finished, or given up after repeated failures. */
export type ImportState = 'matching' | 'waiting' | 'done' | 'failed'

export interface ImportStatus {
  id: number
  source: ImportSource
  state: ImportState
  overwriteExisting: boolean
  createdAt: string
  finishedAt: string | null
  total: number
  matched: number
  /** Matched by title and not checked yet. */
  toCheck: number
  notFound: number
  /** Still being matched. */
  remaining: number
}

export interface ImportReviewItem {
  id: number
  row: number
  /** As the export has it. */
  title: string
  authors: string[]
  match: 'by_title' | 'not_found'
  /** The book a title match found; null when nothing matched. */
  book: {
    id: number
    title: string
    authors: string[]
    coverUrl: string | null
    firstPublishedYear: number | null
    seriesName: string | null
    seriesPosition: number | null
  } | null
}

/** A sitting with a book in the eReader; the date is where the reader was, and the progressions from 0 to 1. */
export interface BookSession {
  startedOn: string
  seconds: number
  startProgression: number
  endProgression: number
}

/** Time read in a book (GET /library/books/{id}/sessions): all its sessions, and the latest few, newest first. */
export interface BookSessions {
  count: number
  seconds: number
  latest: BookSession[]
}

/** A day with some reading in the eReader (GET /library/sessions/days). */
export interface ReadingDay {
  date: string
  seconds: number
}
