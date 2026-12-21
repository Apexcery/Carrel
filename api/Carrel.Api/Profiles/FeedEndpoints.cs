using System.Security.Claims;
using Carrel.Api.Data;
using Carrel.Api.Library;
using Microsoft.EntityFrameworkCore;

namespace Carrel.Api.Profiles;

/// <summary>
/// Something a followed reader did with a book. The rating is as it is now, and only for a book finished or reviewed;
/// the review only for a review.
/// </summary>
public record FeedItemDto(long Id, ActivityKind Kind, DateTimeOffset OccurredAt, ReaderSummaryDto Reader, LibraryBookDto Book, decimal? Rating,
    ReviewDto? Review);

/// <summary>A page of the feed, latest first. <paramref name="Next"/> asks for the page after it; null on the last.</summary>
public record FeedDto(FeedItemDto[] Items, string? Next);

/// <summary>What the readers the signed-in reader follows have been reading.</summary>
public static class FeedEndpoints
{
    private const int PageSize = 20;

    public static void MapFeedEndpoints(this IEndpointRouteBuilder app)
    {
        // Who may see what is decided here, on every read, so unfollowing, going private, and changing or removing a book
        // all take effect at once.
        app.MapGet("/feed", async (string? before, ClaimsPrincipal user, CarrelDbContext db, ProfilePictures pictures, CancellationToken ct) =>
        {
            var viewerId = FollowEndpoints.ViewerId(user)!.Value;
            var followed = db.Follows.Where(f => f.FollowerId == viewerId && f.Approved);
            var activities = db.Activities
                .Where(a => followed.Any(f => f.FolloweeId == a.UserId))
                // Only what's still true of the book: a status chosen by mistake and changed back leaves the feed.
                .Where(a =>
                    (a.Kind == ActivityKind.Started && a.LibraryEntry.Status != ReadingStatus.WantToRead)
                    || (a.Kind == ActivityKind.Finished && a.LibraryEntry.Status == ReadingStatus.Read)
                    || (a.Kind == ActivityKind.DidNotFinish && a.LibraryEntry.Status == ReadingStatus.DidNotFinish)
                    || (a.Kind == ActivityKind.Reviewed && a.LibraryEntry.Review != null && !a.LibraryEntry.ReviewIsPrivate
                        && !a.LibraryEntry.ReviewHidden));
            if (before is not null)
            {
                if (ParseCursor(before) is not var (at, id))
                {
                    return Results.ValidationProblem(new Dictionary<string, string[]> { ["before"] = ["That isn't a place in the feed."] });
                }
                activities = activities.Where(a => a.OccurredAt < at || (a.OccurredAt == at && a.Id < id));
            }

            // A book finished and reviewed in one go has two activities at the same time, so the id settles the order.
            var page = await activities
                .Join(FollowEndpoints.Visible(db.Profiles, viewerId, db), a => a.UserId, p => p.UserId,
                    (a, p) => new { a.Id, a.Kind, a.OccurredAt, a.LibraryEntryId, p.Username, p.AvatarPath })
                .OrderByDescending(x => x.OccurredAt).ThenByDescending(x => x.Id)
                .Take(PageSize + 1)
                .ToListAsync(ct);
            var shown = page.Take(PageSize).ToArray();

            var entryIds = shown.Select(x => x.LibraryEntryId).Distinct().ToArray();
            var entries = await db.LibraryEntries
                .Where(e => entryIds.Contains(e.Id))
                .Include(e => e.Edition)
                .Include(e => e.Book).ThenInclude(b => b.Authors).ThenInclude(ba => ba.Author)
                .Include(e => e.Book).ThenInclude(b => b.Series).ThenInclude(bs => bs.Series)
                .Include(e => e.Book).ThenInclude(b => b.Editions)
                .AsSplitQuery()
                .AsNoTracking()
                .ToDictionaryAsync(e => e.Id, ct);

            var items = new List<FeedItemDto>();
            foreach (var x in shown)
            {
                // Gone if the book was removed, or its review made private, since the first query.
                if (!entries.TryGetValue(x.LibraryEntryId, out var entry))
                {
                    continue;
                }
                var review = x.Kind == ActivityKind.Reviewed ? LibraryService.ToReview(entry, visitor: true) : null;
                if (x.Kind == ActivityKind.Reviewed && review is null)
                {
                    continue;
                }
                items.Add(new FeedItemDto(x.Id, x.Kind, x.OccurredAt, new ReaderSummaryDto(x.Username, pictures.PublicUrl(x.AvatarPath)),
                    LibraryService.ToBook(entry.Book, entry.Edition),
                    x.Kind is ActivityKind.Finished or ActivityKind.Reviewed ? entry.Rating : null, review));
            }
            var next = page.Count > PageSize ? $"{shown[^1].OccurredAt.UtcTicks}-{shown[^1].Id}" : null;
            return Results.Ok(new FeedDto(items.ToArray(), next));
        });
    }

    /// <summary>The time and id of a page's last activity, from its Next; null for anything else.</summary>
    private static (DateTimeOffset At, long Id)? ParseCursor(string cursor) =>
        cursor.Split('-') is [var ticks, var id]
        && long.TryParse(ticks, out var t) && t >= 0 && t <= DateTimeOffset.MaxValue.UtcTicks && long.TryParse(id, out var i)
            ? (new DateTimeOffset(t, TimeSpan.Zero), i)
            : null;
}
