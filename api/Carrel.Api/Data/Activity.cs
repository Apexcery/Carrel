namespace Carrel.Api.Data;

/// <summary>
/// Something a reader did with a book in their library, for their followers' feed. Recorded when the reader changes
/// the book themselves, never by imports. One per book per kind: doing it again moves it to the new time. Who may see
/// it is decided when the feed is read, and it goes with its library entry.
/// </summary>
public class Activity
{
    public long Id { get; set; }

    /// <summary>Supabase Auth user id (auth.users.id) of the reader, the same as the library entry's.</summary>
    public Guid UserId { get; set; }

    public long LibraryEntryId { get; set; }
    public LibraryEntry LibraryEntry { get; set; } = null!;

    public ActivityKind Kind { get; set; }

    public DateTimeOffset OccurredAt { get; set; }
}

public enum ActivityKind
{
    /// <summary>Started a new read.</summary>
    Started,
    Finished,
    DidNotFinish,
    Reviewed,
}
