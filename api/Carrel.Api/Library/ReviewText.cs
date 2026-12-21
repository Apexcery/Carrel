using System.Net;
using System.Text.RegularExpressions;
using Carrel.Api.Data;

namespace Carrel.Api.Library;

/// <summary>Review text as Carrel keeps it: plain text, with line breaks as \n and no blank lines at either end.</summary>
public static partial class ReviewText
{
    /// <summary>The text to keep, or null for none.</summary>
    public static string? Normalise(string? text)
    {
        var normalised = text?.ReplaceLineEndings("\n").Trim();
        return string.IsNullOrEmpty(normalised) ? null : normalised;
    }

    /// <summary>
    /// An imported review as plain text: Goodreads writes HTML (line breaks as &lt;br/&gt;, and some formatting and
    /// links), and StoryGraph may too. Line breaks are kept, other tags dropped, and entities decoded. A review longer
    /// than Carrel keeps is cut short rather than leaving the book out.
    /// </summary>
    public static string? FromHtml(string? html)
    {
        if (string.IsNullOrWhiteSpace(html))
        {
            return null;
        }
        var text = LineBreak().Replace(html, "\n");
        text = ParagraphEnd().Replace(text, "\n\n");
        text = Tag().Replace(text, "");
        return Shorten(Normalise(WebUtility.HtmlDecode(text)));
    }

    /// <summary>For Goodreads' My Review column, which writes line breaks as &lt;br/&gt;.</summary>
    public static string ToGoodreads(string text) => text.Replace("\n", "<br/>");

    /// <summary>Cut to the longest review Carrel keeps, without splitting a character in two.</summary>
    public static string? Shorten(string? text)
    {
        if (text is not { Length: > LibraryEntry.MaxReviewLength })
        {
            return text;
        }
        var length = char.IsHighSurrogate(text[LibraryEntry.MaxReviewLength - 1]) ? LibraryEntry.MaxReviewLength - 1 : LibraryEntry.MaxReviewLength;
        return text[..length].TrimEnd();
    }

    [GeneratedRegex(@"<br\s*/?>", RegexOptions.IgnoreCase)]
    private static partial Regex LineBreak();

    [GeneratedRegex(@"</p\s*>", RegexOptions.IgnoreCase)]
    private static partial Regex ParagraphEnd();

    /// <summary>Only things that look like tags, so "<3" or "a < b" in plain text survive.</summary>
    [GeneratedRegex(@"</?[A-Za-z][^<>]*>")]
    private static partial Regex Tag();
}
