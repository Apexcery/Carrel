using Carrel.Api.Books;
using Carrel.Api.Data;
using Carrel.Api.Profiles;
using Microsoft.EntityFrameworkCore;

namespace Carrel.Api.Previews;

/// <summary>What a chat app shows for a shared link. Description and ImageUrl are null when there's none to show.</summary>
public record LinkPreview(string Title, string? Description, string? ImageUrl);

/// <summary>
/// Link previews, for the website's script to put in the page's tags when a chat app or social site fetches a link (see
/// web/worker/index.ts). Books and readers come only from the database, so a bot following a link never imports a book
/// or uses up the signed-out allowance for book lookups. Takedowns apply as they do on the pages.
/// </summary>
public static class PreviewEndpoints
{
    /// <summary>Rate limit policy for series and author previews, which may ask Hardcover.</summary>
    public const string HardcoverPreviewsRateLimit = "hardcover-previews";

    private const int DescriptionLength = 200;
    private const int AuthorsNamed = 3;

    public static void MapPreviewEndpoints(this IEndpointRouteBuilder app)
    {
        var previews = app.MapGroup("/previews").AllowAnonymous();

        previews.MapGet("/books/{id:long}", async (long id, BookService service, CancellationToken ct) =>
            ForBook(await service.GetStoredAsync(b => b.Id == id, ct)));

        previews.MapGet("/books/hardcover/{hardcoverId:int}", async (int hardcoverId, BookService service, CancellationToken ct) =>
            ForBook(await service.GetStoredAsync(b => b.HardcoverId == hardcoverId, ct)));

        previews.MapGet("/books/openlibrary/{workId:regex(^OL\\d+W$)}", async (string workId, BookService service, CancellationToken ct) =>
            ForBook(await service.GetStoredAsync(b => b.OpenLibraryWorkKey == workId, ct)));

        previews.MapGet("/series/hardcover/{hardcoverId:int}", (int hardcoverId, SeriesService service, CancellationToken ct) =>
                BookEndpoints.FromBookSource(async () => ForSeries(await service.GetByHardcoverIdAsync(hardcoverId, ct))))
            .RequireRateLimiting(HardcoverPreviewsRateLimit);

        previews.MapGet("/authors/hardcover/{hardcoverId:int}", (int hardcoverId, AuthorService service, CancellationToken ct) =>
                BookEndpoints.FromBookSource(async () => await service.GetByHardcoverIdAsync(hardcoverId, ct) is { } author
                    ? Results.Ok(new LinkPreview(author.Name, Shorten(author.Bio), author.PhotoUrl))
                    : Results.NotFound()))
            .RequireRateLimiting(HardcoverPreviewsRateLimit);

        // Always as a signed-out visitor sees it: a private profile is not found, as if there were no such reader.
        previews.MapGet("/readers/{username}", async (string username, CarrelDbContext db, ProfilePictures pictures, CancellationToken ct) =>
        {
            if (await FollowEndpoints.FindAsync(username, db, ct) is not { IsPublic: true } profile)
            {
                return Results.NotFound();
            }
            var books = await db.LibraryEntries.CountAsync(e => e.UserId == profile.UserId, ct);
            return Results.Ok(new LinkPreview($"@{profile.Username}", $"{Books(books)} in their library",
                pictures.PublicUrl(profile.AvatarPath)));
        });
    }

    private static IResult ForBook(BookDetail? book)
    {
        if (book is null)
        {
            return Results.NotFound();
        }
        var authors = book.Authors.Where(a => a.Role == "author").Select(a => a.Name).ToArray();
        var title = authors.Length == 0 ? book.Title : $"{book.Title} by {Names(authors)}";
        return Results.Ok(new LinkPreview(title, Shorten(book.Description), book.CoverUrl));
    }

    private static IResult ForSeries(SeriesDetail? series)
    {
        if (series is null)
        {
            return Results.NotFound();
        }
        var books = Books(series.Books.Length);
        return Results.Ok(new LinkPreview(series.Name, series.Author is null ? books : $"{books} by {series.Author}",
            series.Books.FirstOrDefault()?.CoverUrl));
    }

    private static string Books(int count) => count == 1 ? "1 book" : $"{count:N0} books";

    private static string Names(string[] names) => names.Length switch
    {
        <= 2 => string.Join(" and ", names),
        <= AuthorsNamed => $"{string.Join(", ", names[..^1])}, and {names[^1]}",
        _ => $"{names[0]} and others",
    };

    /// <summary>The start of the text on one line, cut between words.</summary>
    private static string? Shorten(string? text)
    {
        var line = string.Join(' ', (text ?? "").Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries));
        if (line.Length <= DescriptionLength)
        {
            return line.Length == 0 ? null : line;
        }
        var end = line.LastIndexOf(' ', DescriptionLength);
        return $"{line[..(end > 0 ? end : DescriptionLength)].TrimEnd(',', ';', ':', '.', ' ')}…";
    }
}
