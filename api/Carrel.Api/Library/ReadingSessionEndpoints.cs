using System.Security.Claims;
using Carrel.Api.Data;
using Microsoft.EntityFrameworkCore;

namespace Carrel.Api.Library;

/// <summary>StartedOn is the date it started on the reader's device; the times are by the device's clock.</summary>
public record SaveSessionRequest(DateTimeOffset StartedAt, DateOnly StartedOn, DateTimeOffset LastReadAt, int Seconds,
    decimal StartProgression, decimal EndProgression);

public record SessionDto(DateOnly StartedOn, int Seconds, decimal StartProgression, decimal EndProgression);

/// <summary>Time read in one book: all its sessions counted and added up, and the latest few, newest first.</summary>
public record BookSessionsDto(int Count, long Seconds, SessionDto[] Latest);

public record ReadingDayDto(DateOnly Date, long Seconds);

/// <summary>Time spent reading in the eReader, which only the reader sees.</summary>
public static class ReadingSessionEndpoints
{
    private const int LatestSessions = 5;

    public static void MapReadingSessionEndpoints(this IEndpointRouteBuilder app)
    {
        // The website and app send a session as it goes on, and again if they can't tell whether it arrived, so the same
        // id updates its row. Sends can arrive out of order: it never goes back to less than was already saved.
        app.MapPut("/library/books/{bookId:long}/sessions/{id:guid}", async (long bookId, Guid id, SaveSessionRequest request,
            ClaimsPrincipal user, CarrelDbContext db, CancellationToken ct) =>
        {
            var now = DateTimeOffset.UtcNow;
            if (Problem(request, now) is { } problem)
            {
                return Results.ValidationProblem(new Dictionary<string, string[]> { ["session"] = [problem] });
            }
            var userId = UserId(user);
            // Checked here too, as a device can send sessions from before it knew they were turned off.
            if (await db.Profiles.AnyAsync(p => p.UserId == userId && !p.RecordsSessions, ct))
            {
                return Results.Problem("Reading sessions are turned off.", statusCode: StatusCodes.Status409Conflict);
            }
            var startedAt = Earlier(request.StartedAt, now);
            var lastReadAt = Earlier(request.LastReadAt, now);
            var start = Math.Round(request.StartProgression, 6);
            var end = Math.Round(request.EndProgression, 6);
            var saved = await db.Database.ExecuteSqlAsync($"""
                insert into reading_sessions as s
                    (library_entry_id, id, started_at, started_on, last_read_at, seconds, start_progression, end_progression)
                select e.id, {id}, {startedAt}, {request.StartedOn}, {lastReadAt}, {request.Seconds}, {start}, {end}
                from library_entries e
                where e.user_id = {userId} and e.book_id = {bookId}
                on conflict (library_entry_id, id) do update set
                    end_progression = case when excluded.last_read_at >= s.last_read_at then excluded.end_progression else s.end_progression end,
                    last_read_at = greatest(s.last_read_at, excluded.last_read_at),
                    seconds = greatest(s.seconds, excluded.seconds)
                """, ct);
            return saved > 0 ? Results.NoContent() : Results.NotFound();
        });

        // None, rather than not found, for a book that isn't in the library: the book's page asks either way.
        app.MapGet("/library/books/{bookId:long}/sessions", async (long bookId, ClaimsPrincipal user, CarrelDbContext db, CancellationToken ct) =>
        {
            var userId = UserId(user);
            var sessions = db.ReadingSessions.Where(s => s.LibraryEntry.UserId == userId && s.LibraryEntry.BookId == bookId);
            var total = await sessions.GroupBy(_ => 1).Select(g => new { Count = g.Count(), Seconds = g.Sum(s => (long)s.Seconds) }).FirstOrDefaultAsync(ct);
            var latest = await sessions.OrderByDescending(s => s.StartedAt).Take(LatestSessions)
                .Select(s => new SessionDto(s.StartedOn, s.Seconds, s.StartProgression, s.EndProgression)).ToArrayAsync(ct);
            return new BookSessionsDto(total?.Count ?? 0, total?.Seconds ?? 0, latest);
        });

        // Every day with any reading, oldest first. The website and app work out this week and the streaks from it, as
        // they depend on the date where the reader is.
        app.MapGet("/library/sessions/days", async (ClaimsPrincipal user, CarrelDbContext db, CancellationToken ct) =>
        {
            var userId = UserId(user);
            return await db.ReadingSessions.Where(s => s.LibraryEntry.UserId == userId)
                .GroupBy(s => s.StartedOn).OrderBy(g => g.Key)
                .Select(g => new ReadingDayDto(g.Key, g.Sum(s => (long)s.Seconds))).ToArrayAsync(ct);
        });

        app.MapDelete("/library/sessions", async (ClaimsPrincipal user, CarrelDbContext db, CancellationToken ct) =>
        {
            var userId = UserId(user);
            await db.ReadingSessions.Where(s => s.LibraryEntry.UserId == userId).ExecuteDeleteAsync(ct);
            return Results.NoContent();
        });
    }

    private static string? Problem(SaveSessionRequest request, DateTimeOffset now)
    {
        if (request.Seconds is < ReadingSession.MinSeconds or > ReadingSession.MaxSeconds)
        {
            return "A session must be from a minute to a day long.";
        }
        if (request.StartProgression is < 0 or > 1 || request.EndProgression is < 0 or > 1)
        {
            return "Progression must be from 0 to 1.";
        }
        // Dates differ from UTC's by up to a day around the world. A clock further ahead than that is wrong.
        var utcDay = DateOnly.FromDateTime(request.StartedAt.UtcDateTime).DayNumber;
        if (request.LastReadAt < request.StartedAt || Math.Abs(request.StartedOn.DayNumber - utcDay) > 1 || request.StartedAt > now.AddDays(1))
        {
            return "Those times don't fit together.";
        }
        return null;
    }

    /// <summary>The device's time in UTC, but never later than now.</summary>
    private static DateTimeOffset Earlier(DateTimeOffset at, DateTimeOffset now) => (at < now ? at : now).ToUniversalTime();

    /// <summary>The Supabase user id from the validated token.</summary>
    private static Guid UserId(ClaimsPrincipal user) => Guid.Parse(user.FindFirstValue("sub")!);
}
