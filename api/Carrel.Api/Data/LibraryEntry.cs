namespace Carrel.Api.Data;

/// <summary>A book in a user's library. One per user per book.</summary>
public class LibraryEntry
{
    public long Id { get; set; }

    /// <summary>Supabase Auth user id (auth.users.id), taken from the token's sub claim.</summary>
    public Guid UserId { get; set; }

    public long BookId { get; set; }
    public Book Book { get; set; } = null!;
    public long? EditionId { get; set; }
    public Edition? Edition { get; set; }

    public ReadingStatus Status { get; set; }

    /// <summary>Half-star rating from 0.5 to 5.</summary>
    public decimal? Rating { get; set; }

    /// <summary>Progress as the user entered it, e.g. page 120 or 45 percent.</summary>
    public ProgressUnit? ProgressUnit { get; set; }
    public decimal? ProgressValue { get; set; }

    /// <summary>Progress normalised to 0-100, for sorting and progress bars.</summary>
    public decimal? ProgressPercent { get; set; }

    /// <summary>The reader's review: plain text with line breaks. Null without one.</summary>
    public string? Review { get; set; }
    public bool ReviewContainsSpoilers { get; set; }

    /// <summary>Only the reader sees it, even on a public profile.</summary>
    public bool ReviewIsPrivate { get; set; }

    /// <summary>
    /// Hidden from everyone but the reader after a takedown, set by hand (see docs/operations.md). The reader's own edits
    /// leave it set.
    /// </summary>
    public bool ReviewHidden { get; set; }

    /// <summary>When the review was first written (from the export's dates, for an imported one); null without a review.</summary>
    public DateTimeOffset? ReviewedAt { get; set; }

    /// <summary>When its text last changed after it was first written; null if it never has.</summary>
    public DateTimeOffset? ReviewEditedAt { get; set; }

    public const int MaxReviewLength = 20_000;

    /// <summary>When the book was added; kept from the source when importing.</summary>
    public DateTimeOffset AddedAt { get; set; }
    public DateTimeOffset UpdatedAt { get; set; }

    public List<Read> Reads { get; } = [];
}

public enum ReadingStatus
{
    WantToRead,
    Reading,
    /// <summary>Started but set aside; the open read stays open, so resuming carries on with it.</summary>
    Paused,
    Read,
    DidNotFinish,
}

public enum ProgressUnit
{
    Page,
    Percent,
    Seconds,
}
