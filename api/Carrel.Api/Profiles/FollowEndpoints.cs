using System.Security.Claims;
using System.Text.RegularExpressions;
using Carrel.Api.Data;
using Microsoft.EntityFrameworkCore;
using Npgsql;

namespace Carrel.Api.Profiles;

/// <summary>Where the viewer stands with another reader. Requested is a request to follow a private profile.</summary>
public enum FollowState
{
    None,
    Requested,
    Following,
}

public record FollowResultDto(FollowState Follow);

/// <summary>A reader in a follower list or the requests list. AvatarUrl is null without a picture.</summary>
public record ReaderSummaryDto(string Username, string? AvatarUrl);

/// <summary>
/// A page of a follower or following list: the readers the viewer may see, and how many others there are in the whole
/// list with profiles the viewer can't see.
/// </summary>
public record FollowListDto(ReaderSummaryDto[] Readers, bool HasMore, int Hidden);

/// <summary>A request to follow the signed-in reader. The picture shows only when the viewer can see that profile.</summary>
public record FollowRequestDto(string Username, string? AvatarUrl, DateTimeOffset RequestedAt);

/// <summary>The signed-in reader's own counts and the requests waiting for them, newest first.</summary>
public record OwnFollowsDto(int FollowingCount, int FollowersCount, FollowRequestDto[] Requests);

/// <summary>
/// Following other readers. A public profile is followed straight away; a private one gets a request its reader
/// approves or declines. Approved followers see a private profile as visitors see a public one.
/// </summary>
public static partial class FollowEndpoints
{
    public const int ListPageSize = 50;
    private const int SearchLimit = 20;

    public static void MapFollowEndpoints(this IEndpointRouteBuilder app)
    {
        // Readers with public profiles whose usernames contain the search, closest first. Private ones never show, even to
        // their followers. Anything that couldn't be part of a username, such as a title with spaces, finds no one.
        app.MapGet("/readers", async (string? q, CarrelDbContext db, ProfilePictures pictures, CancellationToken ct) =>
            {
                var part = (q ?? "").Trim().TrimStart('@').ToLowerInvariant();
                if (!UsernamePart().IsMatch(part))
                {
                    return [];
                }
                var found = await db.Profiles
                    .Where(p => p.IsPublic && p.Username.ToLower().Contains(part))
                    .OrderByDescending(p => p.Username.ToLower() == part)
                    .ThenByDescending(p => p.Username.ToLower().StartsWith(part))
                    .ThenBy(p => p.Username.ToLower())
                    .Take(SearchLimit)
                    .Select(p => new { p.Username, p.AvatarPath })
                    .ToListAsync(ct);
                return found.Select(p => new ReaderSummaryDto(p.Username, pictures.PublicUrl(p.AvatarPath))).ToArray();
            })
            .AllowAnonymous()
            .RequireRateLimiting(ProfileEndpoints.ReadersRateLimit);

        var readers = app.MapGroup("/readers/{username}");

        readers.MapPost("/follow", async (string username, ClaimsPrincipal user, CarrelDbContext db, CancellationToken ct) =>
            {
                var viewerId = ViewerId(user)!.Value;
                var target = await FindAsync(username, db, ct);
                if (target is null || target.UserId == viewerId)
                {
                    return Results.NotFound();
                }
                if (!await db.Profiles.AnyAsync(p => p.UserId == viewerId, ct))
                {
                    return Results.ValidationProblem(new Dictionary<string, string[]>
                        { ["username"] = ["Choose a username before following readers."] });
                }
                var existing = await db.Follows
                    .FirstOrDefaultAsync(f => f.FollowerId == viewerId && f.FolloweeId == target.UserId, ct);
                if (existing is not null)
                {
                    // A request made while the profile was going public.
                    if (!existing.Approved && target.IsPublic)
                    {
                        existing.Approved = true;
                        await db.SaveChangesAsync(ct);
                    }
                    return Results.Ok(new FollowResultDto(existing.Approved ? FollowState.Following : FollowState.Requested));
                }
                db.Follows.Add(new Follow
                    { FollowerId = viewerId, FolloweeId = target.UserId, Approved = target.IsPublic, CreatedAt = DateTimeOffset.UtcNow });
                try
                {
                    await db.SaveChangesAsync(ct);
                }
                catch (DbUpdateException e) when (e.InnerException is PostgresException { SqlState: PostgresErrorCodes.UniqueViolation })
                {
                    // A second tap got there first; it made the same follow.
                }
                return Results.Ok(new FollowResultDto(target.IsPublic ? FollowState.Following : FollowState.Requested));
            })
            .RequireRateLimiting(ProfileEndpoints.ReadersRateLimit);

        // Unfollows, or withdraws a request.
        readers.MapDelete("/follow", async (string username, ClaimsPrincipal user, CarrelDbContext db, CancellationToken ct) =>
            {
                var viewerId = ViewerId(user)!.Value;
                var lower = username.ToLowerInvariant();
                await db.Follows
                    .Where(f => f.FollowerId == viewerId && db.Profiles.Any(p => p.UserId == f.FolloweeId && p.Username.ToLower() == lower))
                    .ExecuteDeleteAsync(ct);
                return Results.NoContent();
            })
            .RequireRateLimiting(ProfileEndpoints.ReadersRateLimit);

        readers.MapGet("/followers", (string username, int? offset, ClaimsPrincipal user, CarrelDbContext db, ProfilePictures pictures,
                CancellationToken ct) =>
                ListAsync(username, offset, followers: true, user, db, pictures, ct))
            .AllowAnonymous()
            .RequireRateLimiting(ProfileEndpoints.ReadersRateLimit);

        readers.MapGet("/following", (string username, int? offset, ClaimsPrincipal user, CarrelDbContext db, ProfilePictures pictures,
                CancellationToken ct) =>
                ListAsync(username, offset, followers: false, user, db, pictures, ct))
            .AllowAnonymous()
            .RequireRateLimiting(ProfileEndpoints.ReadersRateLimit);

        var own = app.MapGroup("/profile");

        own.MapGet("/follows", async (ClaimsPrincipal user, CarrelDbContext db, ProfilePictures pictures, CancellationToken ct) =>
        {
            var viewerId = ViewerId(user)!.Value;
            var (following, followers) = await CountsAsync(viewerId, db, ct);
            var requests = await db.Follows
                .Where(f => f.FolloweeId == viewerId && !f.Approved)
                .OrderByDescending(f => f.CreatedAt)
                .Join(db.Profiles, f => f.FollowerId, p => p.UserId, (f, p) => new
                {
                    p.Username,
                    // The requester's picture, only where the reader could see their profile.
                    AvatarPath = p.IsPublic || db.Follows.Any(back => back.FollowerId == viewerId && back.FolloweeId == p.UserId && back.Approved)
                        ? p.AvatarPath
                        : null,
                    f.CreatedAt,
                })
                .ToListAsync(ct);
            return new OwnFollowsDto(following, followers,
                requests.Select(r => new FollowRequestDto(r.Username, pictures.PublicUrl(r.AvatarPath), r.CreatedAt)).ToArray());
        });

        own.MapPost("/follow-requests/{username}", async (string username, ClaimsPrincipal user, CarrelDbContext db, CancellationToken ct) =>
        {
            var viewerId = ViewerId(user)!.Value;
            var lower = username.ToLowerInvariant();
            var approved = await db.Follows
                .Where(f => f.FolloweeId == viewerId && !f.Approved && db.Profiles.Any(p => p.UserId == f.FollowerId && p.Username.ToLower() == lower))
                .ExecuteUpdateAsync(s => s.SetProperty(f => f.Approved, true), ct);
            return approved > 0 ? Results.NoContent() : Results.NotFound();
        });

        // Declines a request, or removes a follower. They aren't told, and can ask or follow again.
        own.MapDelete("/followers/{username}", async (string username, ClaimsPrincipal user, CarrelDbContext db, CancellationToken ct) =>
        {
            var viewerId = ViewerId(user)!.Value;
            var lower = username.ToLowerInvariant();
            var removed = await db.Follows
                .Where(f => f.FolloweeId == viewerId && db.Profiles.Any(p => p.UserId == f.FollowerId && p.Username.ToLower() == lower))
                .ExecuteDeleteAsync(ct);
            return removed > 0 ? Results.NoContent() : Results.NotFound();
        });
    }

    /// <summary>
    /// Whether the viewer may see a reader's profile, lists, and activity: it's public, it's their own, or they're an
    /// approved follower. Every check of profile privacy goes through here or <see cref="Visible"/>.
    /// </summary>
    public static async Task<bool> CanSeeAsync(Guid? viewerId, Profile profile, CarrelDbContext db, CancellationToken ct) =>
        profile.IsPublic || profile.UserId == viewerId
        || (viewerId is { } viewer && await db.Follows.AnyAsync(f => f.FollowerId == viewer && f.FolloweeId == profile.UserId && f.Approved, ct));

    /// <summary>The profiles the viewer may see, by the same rule as <see cref="CanSeeAsync"/>.</summary>
    public static IQueryable<Profile> Visible(IQueryable<Profile> profiles, Guid? viewerId, CarrelDbContext db) =>
        profiles.Where(p => p.IsPublic || p.UserId == viewerId
            || db.Follows.Any(f => f.FollowerId == viewerId && f.FolloweeId == p.UserId && f.Approved));

    /// <summary>Where the viewer stands with another reader; null for signed-out visitors and the reader's own profile.</summary>
    public static async Task<FollowState?> StateAsync(Guid? viewerId, Guid readerId, CarrelDbContext db, CancellationToken ct)
    {
        if (viewerId is not { } viewer || viewer == readerId)
        {
            return null;
        }
        var approved = await db.Follows.Where(f => f.FollowerId == viewer && f.FolloweeId == readerId)
            .Select(f => (bool?)f.Approved).FirstOrDefaultAsync(ct);
        return approved switch
        {
            true => FollowState.Following,
            false => FollowState.Requested,
            null => FollowState.None,
        };
    }

    /// <summary>How many readers the reader follows, and how many follow them; requests don't count.</summary>
    public static async Task<(int Following, int Followers)> CountsAsync(Guid readerId, CarrelDbContext db, CancellationToken ct) =>
        (await db.Follows.CountAsync(f => f.FollowerId == readerId && f.Approved, ct),
            await db.Follows.CountAsync(f => f.FolloweeId == readerId && f.Approved, ct));

    public static Task<Profile?> FindAsync(string username, CarrelDbContext db, CancellationToken ct)
    {
        var lower = username.ToLowerInvariant();
        return db.Profiles.AsNoTracking().FirstOrDefaultAsync(p => p.Username.ToLower() == lower, ct);
    }

    /// <summary>The signed-in reader's Supabase user id; null for signed-out visitors.</summary>
    public static Guid? ViewerId(ClaimsPrincipal user) => user.FindFirstValue("sub") is { } sub ? Guid.Parse(sub) : null;

    /// <summary>
    /// A page of a reader's followers, or the readers they follow, newest first: only the readers the viewer may see,
    /// with a count of the rest. Not found when the viewer can't see the reader.
    /// </summary>
    private static async Task<IResult> ListAsync(string username, int? offset, bool followers, ClaimsPrincipal user, CarrelDbContext db,
        ProfilePictures pictures, CancellationToken ct)
    {
        var viewerId = ViewerId(user);
        var reader = await FindAsync(username, db, ct);
        if (reader is null || !await CanSeeAsync(viewerId, reader, db, ct))
        {
            return Results.NotFound();
        }
        var follows = followers
            ? db.Follows.Where(f => f.Approved && f.FolloweeId == reader.UserId).Select(f => new { f.CreatedAt, ReaderId = f.FollowerId })
            : db.Follows.Where(f => f.Approved && f.FollowerId == reader.UserId).Select(f => new { f.CreatedAt, ReaderId = f.FolloweeId });
        var listed = follows.Join(Visible(db.Profiles, viewerId, db), f => f.ReaderId, p => p.UserId,
            (f, p) => new { f.CreatedAt, p.UserId, p.Username, p.AvatarPath });
        var page = await listed
            .OrderByDescending(x => x.CreatedAt).ThenBy(x => x.UserId)
            .Skip(Math.Max(offset ?? 0, 0)).Take(ListPageSize + 1)
            .ToListAsync(ct);
        var hidden = await follows.CountAsync(ct) - await listed.CountAsync(ct);
        return Results.Ok(new FollowListDto(
            page.Take(ListPageSize).Select(p => new ReaderSummaryDto(p.Username, pictures.PublicUrl(p.AvatarPath))).ToArray(),
            page.Count > ListPageSize, hidden));
    }

    [GeneratedRegex("^[a-z0-9_-]{2,20}$")]
    private static partial Regex UsernamePart();
}
