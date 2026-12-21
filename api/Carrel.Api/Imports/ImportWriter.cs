using Carrel.Api.Data;
using Microsoft.EntityFrameworkCore;

namespace Carrel.Api.Imports;

/// <summary>
/// Writes matched rows to the reader's library: one entry per book, so rows for the same book (two editions, or the
/// same book in both exports) are combined. Reads and dates come straight from the export, unlike saves from the book
/// page, which add a read finished today.
/// </summary>
public static class ImportWriter
{
    // When rows for the same book disagree, the furthest along wins: being read beats finished beats abandoned.
    private static readonly ReadingStatus[] Precedence =
        [ReadingStatus.Reading, ReadingStatus.Paused, ReadingStatus.Read, ReadingStatus.DidNotFinish, ReadingStatus.WantToRead];

    /// <summary>Writes each book's rows and marks them written; the caller saves, so the two are saved together.</summary>
    public static async Task WriteAsync(CarrelDbContext db, LibraryImport import, IReadOnlyCollection<IGrouping<long, ImportItem>> books,
        CancellationToken ct)
    {
        var bookIds = books.Select(b => b.Key).ToList();
        var entries = await db.LibraryEntries
            .Include(e => e.Reads)
            .Where(e => e.UserId == import.UserId && bookIds.Contains(e.BookId))
            .ToDictionaryAsync(e => e.BookId, ct);
        // Editions named by Carrel exports, by book and Hardcover edition id.
        var hardcoverEditionIds = books.SelectMany(b => b).Select(i => i.HardcoverEditionId).OfType<long>().Distinct().ToList();
        var editions = await db.Editions
            .Where(e => bookIds.Contains(e.BookId) && e.HardcoverEditionId != null && hardcoverEditionIds.Contains(e.HardcoverEditionId.Value))
            .ToDictionaryAsync(e => (e.BookId, e.HardcoverEditionId!.Value), e => e.Id, ct);
        // Entries this import already created (another row for the same book, written earlier) take more rows in.
        var created = await db.ImportItems
            .Where(i => i.ImportId == import.Id && i.CreatedEntry && i.BookId != null && bookIds.Contains(i.BookId.Value))
            .Select(i => i.BookId!.Value)
            .Distinct()
            .ToListAsync(ct);

        foreach (var book in books)
        {
            // Rows that only shelve the book make no entry (see ShelveAsync).
            var rows = book.Where(r => !r.ShelveOnly).ToList();
            if (rows.Count == 0)
            {
                book.ToList().ForEach(r => r.Written = true);
                continue;
            }
            if (!entries.TryGetValue(book.Key, out var entry))
            {
                entry = new LibraryEntry { UserId = import.UserId, BookId = book.Key };
                db.LibraryEntries.Add(entry);
                Replace(entry, rows, editions);
                rows.ForEach(r => r.CreatedEntry = true);
            }
            else if (created.Contains(book.Key))
            {
                Merge(entry, rows, editions);
                rows.ForEach(r => r.CreatedEntry = true);
            }
            else if (import.OverwriteExisting)
            {
                Replace(entry, rows, editions);
            }
            // Otherwise the book was already in the library and the reader chose to leave those alone.
            book.ToList().ForEach(r => r.Written = true);
        }
        await ShelveAsync(db, import.UserId, books, ct);
    }

    /// <summary>
    /// Puts each book on the custom shelves its rows name, matching the reader's shelves ignoring case and making
    /// (private) ones they don't have yet. Only ever adds, and nothing twice, so importing the same file again changes
    /// nothing; that includes books already in the library, since shelving them loses nothing.
    /// </summary>
    private static async Task ShelveAsync(CarrelDbContext db, Guid userId, IReadOnlyCollection<IGrouping<long, ImportItem>> books,
        CancellationToken ct)
    {
        var wanted = books
            .SelectMany(book => book.SelectMany(r => r.Shelves).Select(name => (BookId: book.Key, Name: name)))
            .DistinctBy(w => (w.BookId, w.Name.ToLowerInvariant()))
            .ToList();
        if (wanted.Count == 0)
        {
            return;
        }
        var shelves = await ShelvesAsync(db, userId, wanted.Select(w => w.Name), ct);
        var shelfIds = shelves.Values.Where(s => s.Id != 0).Select(s => s.Id).ToList();
        var bookIds = wanted.Select(w => w.BookId).Distinct().ToList();
        var existing = (await db.CustomShelfEntries
                .Where(e => shelfIds.Contains(e.ShelfId) && bookIds.Contains(e.BookId))
                .Select(e => new { e.ShelfId, e.BookId })
                .ToListAsync(ct))
            .Select(e => (e.ShelfId, e.BookId))
            .ToHashSet();
        var now = DateTimeOffset.UtcNow;
        foreach (var (bookId, name) in wanted)
        {
            var shelf = shelves[name.ToLowerInvariant()];
            // A new shelf has no id yet, and nothing on it.
            if (shelf.Id == 0 || !existing.Contains((shelf.Id, bookId)))
            {
                shelf.Entries.Add(new CustomShelfEntry { BookId = bookId, AddedAt = now });
            }
        }
    }

    /// <summary>
    /// The reader's shelves by name in lower case, with new (private) ones added for any of `names` they don't have,
    /// for the caller to save. A reader has a handful of shelves, so all of them are matched here rather than in SQL.
    /// </summary>
    public static async Task<Dictionary<string, CustomShelf>> ShelvesAsync(CarrelDbContext db, Guid userId, IEnumerable<string> names,
        CancellationToken ct)
    {
        var shelves = (await db.CustomShelves.Where(s => s.UserId == userId).ToListAsync(ct))
            .DistinctBy(s => s.Name.ToLowerInvariant())
            .ToDictionary(s => s.Name.ToLowerInvariant());
        var now = DateTimeOffset.UtcNow;
        foreach (var name in names)
        {
            if (shelves.ContainsKey(name.ToLowerInvariant()))
            {
                continue;
            }
            // Postgres can lower a name differently from .NET (İ, say), and the unique index is on its lower(name), so
            // before making a shelf, one it counts as the same is looked for there, lowering both sides in SQL.
            var shelf = await db.CustomShelves.FirstOrDefaultAsync(s => s.UserId == userId && s.Name.ToLower() == EF.Constant(name).ToLower(), ct);
            if (shelf is null)
            {
                shelf = new CustomShelf { UserId = userId, Name = name, IsPublic = false, CreatedAt = now, UpdatedAt = now };
                db.CustomShelves.Add(shelf);
            }
            shelves[name.ToLowerInvariant()] = shelf;
        }
        return shelves;
    }

    private static void Replace(LibraryEntry entry, List<ImportItem> rows, Dictionary<(long, long), long> editions)
    {
        entry.Status = Furthest(rows.Select(r => r.Status));
        entry.Rating = rows.Max(r => r.Rating);
        entry.Reads.Clear();
        foreach (var read in CombineReads(entry.Status, rows.SelectMany(r => r.Reads)))
        {
            entry.Reads.Add(read);
        }
        entry.AddedAt = Earliest(rows) ?? DateTimeOffset.UtcNow;
        RestoreProgress(entry, rows, editions);
        ApplyProgress(entry);
        // Unlike a rating, a review the rows don't have stays: it's the reader's own writing.
        ApplyReview(entry, rows);
        entry.UpdatedAt = LastActivity(entry);
    }

    private static void Merge(LibraryEntry entry, List<ImportItem> rows, Dictionary<(long, long), long> editions)
    {
        entry.Status = Furthest(rows.Select(r => r.Status).Append(entry.Status));
        entry.Rating ??= rows.Max(r => r.Rating);
        var existing = entry.Reads.Select(r => new ImportedRead(r.StartedOn, r.FinishedOn, r.FinishedDateUnknown));
        var combined = CombineReads(entry.Status, existing.Concat(rows.SelectMany(r => r.Reads)));
        entry.Reads.Clear();
        entry.Reads.AddRange(combined);
        if (Earliest(rows) is { } added && added < entry.AddedAt)
        {
            entry.AddedAt = added;
        }
        if (entry.EditionId is null && entry.ProgressUnit is null)
        {
            RestoreProgress(entry, rows, editions);
        }
        ApplyProgress(entry);
        if (entry.Review is null)
        {
            ApplyReview(entry, rows);
        }
        entry.UpdatedAt = LastActivity(entry);
    }

    /// <summary>
    /// The rows' review, if they have one. Goodreads and StoryGraph don't date reviews, so one from them is dated by the
    /// reader's last activity with the book rather than the day of the import.
    /// </summary>
    private static void ApplyReview(LibraryEntry entry, List<ImportItem> rows)
    {
        if (rows.FirstOrDefault(r => r.Review is not null) is not { } row)
        {
            return;
        }
        entry.Review = row.Review;
        entry.ReviewContainsSpoilers = row.ReviewContainsSpoilers;
        entry.ReviewIsPrivate = row.ReviewIsPrivate;
        entry.ReviewedAt = row.ReviewedAt ?? LastActivity(entry);
        entry.ReviewEditedAt = row.ReviewEditedAt;
    }

    /// <summary>
    /// The reads to keep: each dated read once (two rows can record the same read), every read finished on an unknown
    /// date, and, for a book being read, one open read.
    /// </summary>
    private static List<Read> CombineReads(ReadingStatus status, IEnumerable<ImportedRead> reads)
    {
        var all = reads.ToList();
        var kept = all.Where(r => r.FinishedOn is not null).Distinct()
            .Concat(all.Where(r => r.FinishedDateUnknown))
            .ToList();
        if (status is ReadingStatus.Reading or ReadingStatus.Paused
            && all.Where(r => r.FinishedOn is null && !r.FinishedDateUnknown).MaxBy(r => r.StartedOn) is { } open)
        {
            kept.Add(open);
        }
        return kept.Select(r => new Read { StartedOn = r.StartedOn, FinishedOn = r.FinishedOn, FinishedDateUnknown = r.FinishedDateUnknown })
            .ToList();
    }

    private static ReadingStatus Furthest(IEnumerable<ReadingStatus> statuses) => statuses.MinBy(s => Array.IndexOf(Precedence, s));

    private static DateTimeOffset? Earliest(List<ImportItem> rows) =>
        rows.Select(r => r.AddedAt ?? (r.AddedOn is { } date ? AtMidnight(date) : null)).Min();

    /// <summary>
    /// The edition and progress from a Carrel export. Pages and seconds only mean something in their edition, so if
    /// that edition isn't found (Hardcover dropped it, or Carrel doesn't have it), the progress is kept as a percentage.
    /// </summary>
    private static void RestoreProgress(LibraryEntry entry, List<ImportItem> rows, Dictionary<(long, long), long> editions)
    {
        if (rows.FirstOrDefault(r => r.HardcoverEditionId is not null || r.ProgressUnit is not null) is not { } row)
        {
            return;
        }
        long? editionId = row.HardcoverEditionId is { } id && editions.TryGetValue((entry.BookId, id), out var found) ? found : null;
        entry.EditionId = editionId;
        if (row.ProgressUnit == ProgressUnit.Percent || (row.ProgressUnit is not null && editionId is not null))
        {
            entry.ProgressUnit = row.ProgressUnit;
            entry.ProgressValue = row.ProgressValue;
            entry.ProgressPercent = row.ProgressPercent;
        }
        else if (row.ProgressPercent is { } percent)
        {
            entry.ProgressUnit = ProgressUnit.Percent;
            entry.ProgressValue = percent;
            entry.ProgressPercent = percent;
        }
    }

    /// <summary>Finished books are complete; books not being read have no progress.</summary>
    private static void ApplyProgress(LibraryEntry entry)
    {
        if (entry.Status == ReadingStatus.Read)
        {
            entry.ProgressPercent = 100;
        }
        else if (entry.Status is not (ReadingStatus.Reading or ReadingStatus.Paused))
        {
            entry.ProgressUnit = null;
            entry.ProgressValue = null;
            entry.ProgressPercent = null;
        }
    }

    /// <summary>
    /// When the reader last did something with the book, by the export's dates, rather than when it was imported. The
    /// library is ordered by this, so imported books fall into place among the rest.
    /// </summary>
    private static DateTimeOffset LastActivity(LibraryEntry entry) =>
        entry.Reads.SelectMany(r => new[] { r.FinishedOn, r.StartedOn }).OfType<DateOnly>().Select(AtMidnight)
            .Append(entry.AddedAt)
            .Max();

    private static DateTimeOffset AtMidnight(DateOnly date) => new(date.ToDateTime(TimeOnly.MinValue), TimeSpan.Zero);
}
