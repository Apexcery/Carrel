namespace Carrel.Api.Data;

/// <summary>
/// A page the reader marked in a book in the eReader, on the website or in the app, shown on all their devices. Deleted
/// with the library entry (removing the book, deleting the library, or deleting the account).
/// </summary>
public class Bookmark
{
    /// <summary>The most bookmarks a book can have. The readers have the same limit, to say so before saving.</summary>
    public const int MaxPerBook = 200;

    public long LibraryEntryId { get; set; }
    public LibraryEntry LibraryEntry { get; set; } = null!;

    /// <summary>Chosen by the device that made it, so sending it again (after a lost reply, say) doesn't add another.</summary>
    public Guid Id { get; set; }

    /// <summary>The top of the page as a Readium Locator (JSON), with its first words and its chapter's title.</summary>
    public string Locator { get; set; } = "";

    /// <summary>How far through the book, from 0 to 1: the list's order, and the place in a different copy.</summary>
    public decimal Progression { get; set; }

    /// <summary>When the page was marked, by the device's clock (never later than the server's).</summary>
    public DateTimeOffset CreatedAt { get; set; }
}
