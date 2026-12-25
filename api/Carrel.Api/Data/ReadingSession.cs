namespace Carrel.Api.Data;

/// <summary>
/// One sitting with a book in Carrel's eReader, which only the reader sees. Deleted with its library entry (removing the
/// book, deleting the library, or deleting the account).
/// </summary>
public class ReadingSession
{
    /// <summary>Shorter ones are opening a book to check something, so they're never sent.</summary>
    public const int MinSeconds = 60;

    public const int MaxSeconds = 24 * 60 * 60;

    public long LibraryEntryId { get; set; }
    public LibraryEntry LibraryEntry { get; set; } = null!;

    /// <summary>Made on the device, so a session sent again as it goes on updates its row. Unique within the entry.</summary>
    public Guid Id { get; set; }

    public DateTimeOffset StartedAt { get; set; }

    /// <summary>The day it started where the reader was, which it counts towards even if it carries on past midnight.</summary>
    public DateOnly StartedOn { get; set; }

    public DateTimeOffset LastReadAt { get; set; }

    /// <summary>Time spent reading, without the pauses.</summary>
    public int Seconds { get; set; }

    /// <summary>How far through the book it started and got to, from 0 to 1.</summary>
    public decimal StartProgression { get; set; }
    public decimal EndProgression { get; set; }
}
