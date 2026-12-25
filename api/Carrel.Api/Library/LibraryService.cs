using Carrel.Api.Books;
using Carrel.Api.Data;
using Microsoft.EntityFrameworkCore;
using Npgsql;

namespace Carrel.Api.Library;

/// <summary>Thrown for requests that are well-formed but not acceptable; the message is shown to the user.</summary>
public class LibraryValidationException(string field, string message) : Exception(message)
{
    public string Field { get; } = field;
}

/// <summary>Thrown when a change made offline is older than the entry's last change, which wins.</summary>
public class LibraryConflictException() : Exception("This book was changed more recently somewhere else.");

/// <summary>A user's library. Every query is scoped to the signed-in user's id.</summary>
public class LibraryService(CarrelDbContext db)
{
    public Task<LibraryItemDto[]> ListAsync(Guid userId, CancellationToken ct) => ListAsync(userId, visitor: false, ct);

    /// <summary>
    /// The library as anyone but its reader may see it, on their profile: without private reviews, or reviews hidden
    /// after a takedown. Everything that shows a reader's library to someone else goes through this.
    /// </summary>
    public Task<LibraryItemDto[]> ListForVisitorAsync(Guid userId, CancellationToken ct) => ListAsync(userId, visitor: true, ct);

    private async Task<LibraryItemDto[]> ListAsync(Guid userId, bool visitor, CancellationToken ct)
    {
        var entries = await db.LibraryEntries
            .Where(e => e.UserId == userId)
            .Include(e => e.Reads)
            .Include(e => e.Edition)
            .Include(e => e.Book).ThenInclude(b => b.Authors).ThenInclude(ba => ba.Author)
            .Include(e => e.Book).ThenInclude(b => b.Series).ThenInclude(bs => bs.Series)
            .Include(e => e.Book).ThenInclude(b => b.Editions)
            .AsSplitQuery()
            .OrderByDescending(e => e.UpdatedAt)
            .ToListAsync(ct);
        return entries.Select(e => new LibraryItemDto(ToDto(e, visitor), ToBook(e.Book, e.Edition))).ToArray();
    }

    public async Task<LibraryEntryDto?> GetAsync(Guid userId, long bookId, CancellationToken ct) =>
        await LoadAsync(userId, bookId, ct) is { } entry ? ToDto(entry, visitor: false) : null;

    /// <summary>Creates or updates the entry; null if the book doesn't exist.</summary>
    public async Task<LibraryEntryDto?> SaveAsync(Guid userId, long bookId, SaveEntryRequest request, CancellationToken ct)
    {
        var book = await db.Books.Include(b => b.Editions).FirstOrDefaultAsync(b => b.Id == bookId, ct);
        if (book is null)
        {
            return null;
        }
        Validate(request, book);

        var entry = await LoadAsync(userId, bookId, ct);
        var now = DateTimeOffset.UtcNow;
        var changedAt = ChangedAt(request.ChangedAt, now);
        // The app only changes books already in the library while offline, so if the entry has gone since, it was
        // removed elsewhere after that change was made, and the removal wins.
        if ((entry is not null && entry.UpdatedAt > changedAt) || (entry is null && request.ChangedAt is not null))
        {
            throw new LibraryConflictException();
        }
        var isNew = entry is null;
        if (entry is null)
        {
            entry = new LibraryEntry { UserId = userId, BookId = bookId, Book = book, AddedAt = now };
            db.LibraryEntries.Add(entry);
        }

        if (request.Reads is not null)
        {
            SyncReads(entry, request.Reads);
        }
        var today = request.Today ?? DateOnly.FromDateTime(now.UtcDateTime);
        var activity = ApplyStatusChange(entry, request.Status, today);

        entry.Status = request.Status;
        entry.EditionId = request.EditionId;
        entry.Edition = request.EditionId is { } editionId ? book.Editions.First(e => e.Id == editionId) : null;
        entry.Rating = request.Rating;
        entry.ProgressUnit = request.ProgressUnit;
        entry.ProgressValue = request.ProgressValue;
        var hadReview = entry.Review is not null;
        if (request.Review is { } review)
        {
            ApplyReview(entry, review, changedAt);
        }
        if (request.Status == ReadingStatus.Read)
        {
            entry.ProgressPercent = 100;
        }
        else
        {
            var total = ProgressTotal(entry);
            entry.ProgressPercent = (entry.ProgressUnit, entry.ProgressValue, total) switch
            {
                (ProgressUnit.Percent, { } value, _) => value,
                (_, { } value, > 0) => Math.Min(100, Math.Round(value / total.Value * 100, 2)),
                _ => null,
            };
        }
        entry.UpdatedAt = changedAt;

        try
        {
            await db.SaveChangesAsync(ct);
        }
        catch (DbUpdateException e) when (isNew && e.InnerException is PostgresException
                   { SqlState: PostgresErrorCodes.UniqueViolation, ConstraintName: "ix_library_entries_user_id_book_id" })
        {
            // Another request added the book between the check and the save: save over its entry instead.
            db.ChangeTracker.Clear();
            return await SaveAsync(userId, bookId, request, ct);
        }
        if (activity is { } kind)
        {
            await RecordAsync(userId, entry.Id, kind, changedAt, ct);
        }
        // A new review, not an edit, and private ones too, in case they're made public; the feed checks that.
        if (!hadReview && entry.Review is not null)
        {
            await RecordAsync(userId, entry.Id, ActivityKind.Reviewed, changedAt, ct);
        }
        return ToDto(entry, visitor: false);
    }

    /// <summary>
    /// Removes the book from the library; false if it wasn't there. `changedAt` is when the reader removed it, for a
    /// removal made offline, which is turned away if the entry has changed since.
    /// </summary>
    public async Task<bool> DeleteAsync(Guid userId, long bookId, DateTimeOffset? changedAt, CancellationToken ct)
    {
        var entries = db.LibraryEntries.Where(e => e.UserId == userId && e.BookId == bookId);
        if (changedAt is not null)
        {
            var updatedAt = await entries.Select(e => (DateTimeOffset?)e.UpdatedAt).FirstOrDefaultAsync(ct);
            if (updatedAt > ChangedAt(changedAt, DateTimeOffset.UtcNow))
            {
                throw new LibraryConflictException();
            }
        }
        return await entries.ExecuteDeleteAsync(ct) > 0;
    }

    /// <summary>Where the reader is in a book in their library, as saved by the app; null if it's not saved, or not in the library.</summary>
    public async Task<ReadingPositionDto?> GetPositionAsync(Guid userId, long bookId, CancellationToken ct) =>
        await db.ReadingPositions
            .Where(p => p.LibraryEntry.UserId == userId && p.LibraryEntry.BookId == bookId)
            .Select(p => new ReadingPositionDto(p.Locator, p.Progression, p.UpdatedAt))
            .FirstOrDefaultAsync(ct);

    /// <summary>
    /// Saves where the reader is in a book in their library; null if it isn't in it. An older place than the one saved
    /// (from a device read less recently) is turned away.
    /// </summary>
    public async Task<ReadingPositionDto?> SavePositionAsync(Guid userId, long bookId, SavePositionRequest request, CancellationToken ct)
    {
        ValidatePlace(request.Locator, request.Progression);
        var entryId = await db.LibraryEntries.Where(e => e.UserId == userId && e.BookId == bookId).Select(e => (long?)e.Id).FirstOrDefaultAsync(ct);
        if (entryId is null)
        {
            return null;
        }
        var changedAt = ChangedAt(request.ChangedAt, DateTimeOffset.UtcNow);
        var position = await db.ReadingPositions.FirstOrDefaultAsync(p => p.LibraryEntryId == entryId, ct);
        if (position is null)
        {
            position = new ReadingPosition { LibraryEntryId = entryId.Value };
            db.ReadingPositions.Add(position);
        }
        else if (position.UpdatedAt > changedAt)
        {
            throw new LibraryConflictException();
        }
        position.Locator = request.Locator;
        position.Progression = Math.Round(request.Progression, 6);
        position.UpdatedAt = changedAt;
        await db.SaveChangesAsync(ct);
        return new ReadingPositionDto(position.Locator, position.Progression, position.UpdatedAt);
    }

    /// <summary>Checks a place in a book: a Readium Locator (JSON), and how far through, 0 to 1.</summary>
    internal static void ValidatePlace(string locator, decimal progression)
    {
        if (locator.Length > ReadingPosition.MaxLocatorLength || !IsJsonObject(locator))
        {
            throw new LibraryValidationException("locator", "That isn't a place in a book.");
        }
        if (progression is < 0 or > 1)
        {
            throw new LibraryValidationException("progression", "Progression must be from 0 to 1.");
        }
    }

    private static bool IsJsonObject(string text)
    {
        try
        {
            using var document = System.Text.Json.JsonDocument.Parse(text);
            return document.RootElement.ValueKind == System.Text.Json.JsonValueKind.Object;
        }
        catch (System.Text.Json.JsonException)
        {
            return false;
        }
    }

    /// <summary>
    /// Replaces the review, or removes it for empty text. A new review is dated when it was written; changing the text of
    /// one already there dates the edit, and changing only its ticks doesn't. The takedown flag stays either way.
    /// </summary>
    private static void ApplyReview(LibraryEntry entry, ReviewInput review, DateTimeOffset changedAt)
    {
        var text = ReviewText.Normalise(review.Text);
        if (text is null)
        {
            entry.Review = null;
            entry.ReviewContainsSpoilers = false;
            entry.ReviewIsPrivate = false;
            entry.ReviewedAt = null;
            entry.ReviewEditedAt = null;
            return;
        }
        if (entry.Review is null)
        {
            entry.ReviewedAt = changedAt;
            entry.ReviewEditedAt = null;
        }
        else if (entry.Review != text)
        {
            entry.ReviewEditedAt = changedAt;
        }
        entry.Review = text;
        entry.ReviewContainsSpoilers = review.ContainsSpoilers;
        entry.ReviewIsPrivate = review.IsPrivate;
    }

    /// <summary>When a change was made: the app's time for one saved offline, but never later than now.</summary>
    internal static DateTimeOffset ChangedAt(DateTimeOffset? changedAt, DateTimeOffset now) =>
        changedAt is { } at && at < now ? at : now;

    /// <summary>
    /// Deletes every entry in the user's library (their reads go with them), their custom shelves (and the books on
    /// them), and their imports, keeping the account. False, deleting nothing, while an import is running, since it
    /// would carry on adding books.
    /// </summary>
    public async Task<bool> DeleteAllAsync(Guid userId, CancellationToken ct)
    {
        await using var transaction = await db.Database.BeginTransactionAsync(ct);
        if (await db.LibraryImports.AnyAsync(i => i.UserId == userId && (i.State == ImportState.Matching || i.State == ImportState.Waiting), ct))
        {
            return false;
        }
        await db.LibraryImports.Where(i => i.UserId == userId).ExecuteDeleteAsync(ct);
        await db.LibraryEntries.Where(e => e.UserId == userId).ExecuteDeleteAsync(ct);
        await db.CustomShelves.Where(s => s.UserId == userId).ExecuteDeleteAsync(ct);
        await transaction.CommitAsync(ct);
        return true;
    }

    /// <summary>
    /// Keeps read dates in step with status: starting to read opens a read dated today; finishing closes the open
    /// read today (or records a read finished today if there was none). Other changes leave reads alone. Returns the
    /// activity the change makes for followers' feeds: starting a new read (not resuming one), finishing, or not
    /// finishing.
    /// </summary>
    private static ActivityKind? ApplyStatusChange(LibraryEntry entry, ReadingStatus newStatus, DateOnly today)
    {
        if (entry.Id != 0 && entry.Status == newStatus)
        {
            return null;
        }
        var openRead = entry.Reads.Where(r => r.IsOpen).OrderByDescending(r => r.Id).FirstOrDefault();
        switch (newStatus)
        {
            case ReadingStatus.Reading when openRead is null:
                entry.Reads.Add(new Read { StartedOn = today });
                return ActivityKind.Started;
            case ReadingStatus.Read when openRead is not null:
                openRead.FinishedOn = openRead.StartedOn > today ? openRead.StartedOn : today;
                return ActivityKind.Finished;
            case ReadingStatus.Read:
                entry.Reads.Add(new Read { FinishedOn = today });
                return ActivityKind.Finished;
            case ReadingStatus.DidNotFinish:
                return ActivityKind.DidNotFinish;
            default:
                return null;
        }
    }

    /// <summary>Records activity for followers' feeds; doing the same again with a book moves it to the new time.</summary>
    private Task RecordAsync(Guid userId, long entryId, ActivityKind kind, DateTimeOffset at, CancellationToken ct) =>
        db.Database.ExecuteSqlAsync($"""
            insert into activities (user_id, library_entry_id, kind, occurred_at)
            values ({userId}, {entryId}, {SnakeCaseEnumConverter<ActivityKind>.ToDb(kind)}, {at.ToUniversalTime()})
            on conflict (library_entry_id, kind) do update set occurred_at = excluded.occurred_at
            """, ct);

    private static void SyncReads(LibraryEntry entry, ReadInput[] reads)
    {
        if (reads.Any(r => r.Id is { } id && entry.Reads.All(existing => existing.Id != id)))
        {
            throw new LibraryValidationException("reads", "One of those reads doesn't belong to this book.");
        }
        entry.Reads.RemoveAll(existing => reads.All(r => r.Id != existing.Id));
        foreach (var input in reads)
        {
            var read = entry.Reads.FirstOrDefault(r => input.Id is not null && r.Id == input.Id);
            if (read is null)
            {
                read = new Read();
                entry.Reads.Add(read);
            }
            read.StartedOn = input.StartedOn;
            read.FinishedOn = input.FinishedOn;
            read.FinishedDateUnknown = input.FinishedDateUnknown && input.FinishedOn is null;
        }
    }

    private static int? ProgressTotal(LibraryEntry entry)
    {
        // The chosen edition, else the first edition with a length in the right unit.
        IEnumerable<Edition> editions = entry.Edition is { } chosen ? [chosen] : entry.Book.Editions.OrderBy(e => e.Id);
        return entry.ProgressUnit switch
        {
            ProgressUnit.Page => editions.Select(e => e.PageCount).FirstOrDefault(p => p > 0),
            ProgressUnit.Seconds => editions.Select(e => e.AudioSeconds).FirstOrDefault(s => s > 0),
            _ => null,
        };
    }

    private static void Validate(SaveEntryRequest request, Book book)
    {
        if (!Enum.IsDefined(request.Status))
        {
            throw new LibraryValidationException("status", "Unknown status.");
        }
        if (request.Rating is { } rating && (rating < 0.5m || rating > 5 || rating * 2 != decimal.Truncate(rating * 2)))
        {
            throw new LibraryValidationException("rating", "Rating must be 0.5 to 5 in half stars.");
        }
        if (request.EditionId is { } editionId && book.Editions.All(e => e.Id != editionId))
        {
            throw new LibraryValidationException("editionId", "That edition isn't one of this book's.");
        }
        if ((request.ProgressUnit is null) != (request.ProgressValue is null))
        {
            throw new LibraryValidationException("progressValue", "Progress needs both a unit and a value.");
        }
        if (request.ProgressValue < 0 || (request.ProgressUnit == ProgressUnit.Percent && request.ProgressValue > 100)
                                      || request.ProgressValue > 1_000_000)
        {
            throw new LibraryValidationException("progressValue", "Progress is out of range.");
        }
        if (ReviewText.Normalise(request.Review?.Text)?.Length > LibraryEntry.MaxReviewLength)
        {
            throw new LibraryValidationException("review", $"Keep your review to {LibraryEntry.MaxReviewLength:N0} characters.");
        }
        if (request.Reads?.Any(r => r.StartedOn > r.FinishedOn) == true)
        {
            throw new LibraryValidationException("reads", "A read can't finish before it starts.");
        }
    }

    private Task<LibraryEntry?> LoadAsync(Guid userId, long bookId, CancellationToken ct) =>
        db.LibraryEntries
            .Include(e => e.Reads)
            .Include(e => e.Edition)
            .Include(e => e.Book).ThenInclude(b => b.Editions)
            .AsSplitQuery()
            .FirstOrDefaultAsync(e => e.UserId == userId && e.BookId == bookId, ct);

    /// <summary>A visitor (anyone but the reader) gets only a review that's public and not hidden, with slurs and strong swearing masked.</summary>
    internal static ReviewDto? ToReview(LibraryEntry entry, bool visitor) =>
        entry is { Review: { } text, ReviewedAt: { } reviewedAt } && (!visitor || (!entry.ReviewIsPrivate && !entry.ReviewHidden))
            ? new ReviewDto(visitor ? WordFilter.Mask(text) : text, entry.ReviewContainsSpoilers, entry.ReviewIsPrivate, reviewedAt, entry.ReviewEditedAt)
            : null;

    private static LibraryEntryDto ToDto(LibraryEntry entry, bool visitor) => new(
        entry.Id,
        entry.BookId,
        entry.Status,
        entry.Rating,
        entry.EditionId,
        entry.ProgressUnit,
        entry.ProgressValue,
        entry.ProgressPercent,
        ProgressTotal(entry),
        entry.AddedAt,
        entry.UpdatedAt,
        // Most recent first: an open read, then by finish date, then reads finished on an unknown date.
        entry.Reads
            .OrderByDescending(r => r.FinishedOn ?? (r.FinishedDateUnknown ? DateOnly.MinValue : DateOnly.MaxValue))
            .ThenByDescending(r => r.StartedOn)
            .Select(r => new ReadDto(r.Id, r.StartedOn, r.FinishedOn, r.FinishedDateUnknown))
            .ToArray(),
        ToReview(entry, visitor));

    /// <summary>Needs the book's authors, series, and editions loaded. Custom shelves and the feed use it too.</summary>
    internal static LibraryBookDto ToBook(Book book, Edition? edition)
    {
        var series = book.Series
            .OrderByDescending(bs => bs.IsFeatured)
            .ThenBy(bs => bs.Position ?? decimal.MaxValue)
            .Select(bs => new SeriesEntryDto(bs.Series.Id, bs.Series.HardcoverId, bs.Series.Name, bs.Position))
            .FirstOrDefault();
        return new LibraryBookDto(
            book.Id,
            book.HardcoverId,
            book.Title,
            book.Authors.Where(ba => ba.Role == "author").OrderBy(ba => ba.Position).Select(ba => ba.Author.Name).ToArray(),
            book.CoverSuppressed ? null : book.CoverUrl,
            series,
            book.FirstPublishedYear,
            book.HardcoverRating,
            book.HardcoverRatingsCount,
            // The reader's edition, else the first edition with a page count (an audiobook edition has none).
            edition?.PageCount ?? book.Editions.OrderBy(e => e.Id).Select(e => e.PageCount).FirstOrDefault(p => p > 0));
    }
}
