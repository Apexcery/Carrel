using Carrel.Api.Data;
using Microsoft.EntityFrameworkCore;
using Npgsql;

namespace Carrel.Api.Library;

/// <summary>A page marked in the eReader: its place, a Readium Locator (JSON), and how far through the book, 0 to 1.</summary>
public record BookmarkDto(Guid Id, string Locator, decimal Progression, DateTimeOffset CreatedAt);

/// <param name="CreatedAt">When the page was marked, by the device's clock, as the app may send it later.</param>
public record SaveBookmarkRequest(string Locator, decimal Progression, DateTimeOffset CreatedAt);

/// <summary>The reader's bookmarks in the books in their library.</summary>
public class BookmarkService(CarrelDbContext db)
{
    /// <summary>The book's bookmarks, in book order; null if it isn't in the library.</summary>
    public async Task<BookmarkDto[]?> ListAsync(Guid userId, long bookId, CancellationToken ct)
    {
        if (await EntryIdAsync(userId, bookId, ct) is not { } entryId)
        {
            return null;
        }
        return await db.Bookmarks
            .Where(b => b.LibraryEntryId == entryId)
            .OrderBy(b => b.Progression).ThenBy(b => b.CreatedAt)
            .Select(b => new BookmarkDto(b.Id, b.Locator, b.Progression, b.CreatedAt))
            .ToArrayAsync(ct);
    }

    /// <summary>
    /// Adds a bookmark to a book in the library; null if the book isn't in it. One already there stays as it is, so the
    /// same bookmark can be sent again.
    /// </summary>
    public async Task<BookmarkDto?> AddAsync(Guid userId, long bookId, Guid id, SaveBookmarkRequest request, CancellationToken ct)
    {
        LibraryService.ValidatePlace(request.Locator, request.Progression);
        if (await EntryIdAsync(userId, bookId, ct) is not { } entryId)
        {
            return null;
        }
        if (await FindAsync(entryId, id, ct) is { } existing)
        {
            return existing;
        }
        if (await db.Bookmarks.CountAsync(b => b.LibraryEntryId == entryId, ct) >= Bookmark.MaxPerBook)
        {
            throw new LibraryValidationException("bookmark", $"You can keep up to {Bookmark.MaxPerBook} bookmarks in a book.");
        }
        var bookmark = new Bookmark
        {
            LibraryEntryId = entryId,
            Id = id,
            Locator = request.Locator,
            Progression = Math.Round(request.Progression, 6),
            CreatedAt = LibraryService.ChangedAt(request.CreatedAt, DateTimeOffset.UtcNow),
        };
        db.Bookmarks.Add(bookmark);
        try
        {
            await db.SaveChangesAsync(ct);
        }
        catch (DbUpdateException e) when (e.InnerException is PostgresException { SqlState: PostgresErrorCodes.UniqueViolation })
        {
            // The same bookmark, sent twice at once.
            return await FindAsync(entryId, id, ct);
        }
        return new BookmarkDto(bookmark.Id, bookmark.Locator, bookmark.Progression, bookmark.CreatedAt);
    }

    /// <summary>Removes a bookmark; false if it wasn't there.</summary>
    public async Task<bool> DeleteAsync(Guid userId, long bookId, Guid id, CancellationToken ct) =>
        await db.Bookmarks
            .Where(b => b.LibraryEntry.UserId == userId && b.LibraryEntry.BookId == bookId && b.Id == id)
            .ExecuteDeleteAsync(ct) > 0;

    private Task<long?> EntryIdAsync(Guid userId, long bookId, CancellationToken ct) =>
        db.LibraryEntries.Where(e => e.UserId == userId && e.BookId == bookId).Select(e => (long?)e.Id).FirstOrDefaultAsync(ct);

    private Task<BookmarkDto?> FindAsync(long entryId, Guid id, CancellationToken ct) =>
        db.Bookmarks
            .Where(b => b.LibraryEntryId == entryId && b.Id == id)
            .Select(b => new BookmarkDto(b.Id, b.Locator, b.Progression, b.CreatedAt))
            .FirstOrDefaultAsync(ct);
}
