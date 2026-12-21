namespace Carrel.Api.Data;

/// <summary>
/// One reader following another. Following a public profile is approved straight away; following a private one is a
/// request until its reader approves it. Unfollowing, withdrawing, declining, and removing a follower delete the row.
/// </summary>
public class Follow
{
    /// <summary>The reader who follows (profiles.user_id).</summary>
    public Guid FollowerId { get; set; }

    /// <summary>The reader being followed (profiles.user_id).</summary>
    public Guid FolloweeId { get; set; }

    /// <summary>False while it's a request to follow a private profile. Approved followers see a private profile.</summary>
    public bool Approved { get; set; }

    /// <summary>When the follow, or the request, was made.</summary>
    public DateTimeOffset CreatedAt { get; set; }
}
