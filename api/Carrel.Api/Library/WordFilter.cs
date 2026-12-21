using System.Text.RegularExpressions;
using ComputerysProfanityFilter;

namespace Carrel.Api.Library;

/// <summary>
/// Masks slurs and the strongest swearing in the reviews visitors see; the reader's own copy stays as written. The
/// library also finds plurals, tenses, and disguised spellings ("f.u.c.k"). Its built-in list isn't used, because it
/// has words reviews need: what a book is about (Nazi, rape), and names (Philip K. Dick).
/// </summary>
public static partial class WordFilter
{
    /// <summary>
    /// Only words with no ordinary meaning, so not "coon" (Maine Coon), "chink" (in the armour), "dyke" (Van Dyke),
    /// "spic" (and span), or "fag" (a cigarette).
    /// </summary>
    private static readonly string[] Words =
    [
        // Swearing.
        "fuck", "fuk", "fcuk", "fvck", "motherfucker", "clusterfuck", "fuckwit", "fuckhead", "fuckface",
        "shit", "shitty", "bullshit", "shithead", "shithole",
        "cunt", "twat", "wanker", "cocksucker", "dickhead", "arsehole", "asshole",
        // Slurs.
        "nigger", "nigga", "faggot", "kike", "gook", "paki", "raghead", "beaner", "tranny", "retard", "wetback",
    ];

    /// <summary>
    /// Ordinary words that would match, as the library ignores doubled letters: the country, bundles of sticks, and
    /// slowed growth.
    /// </summary>
    private static readonly string[] Allowed = ["niger", "niger's", "niger’s", "fagot", "fagots", "retarded", "retarding"];

    // Safe to share between requests, and slow to build.
    private static readonly ProfanityList Filter = new(Words, alwaysCensorTerms: [], Allowed);

    /// <summary>
    /// The text with each match as asterisks, the same length. Checked a word at a time, because the library joins
    /// letters across spaces and would mask "was hit".
    /// </summary>
    public static string Mask(string text) => Word().Replace(text, word => Filter.Censor(word.Value, '*'));

    /// <summary>
    /// From a letter or digit to the last one before a space, dash, or run of dots, so without the punctuation around it:
    /// the library reads "!" as an "i", so would miss a word that ends with one.
    /// </summary>
    [GeneratedRegex(@"[\p{L}\p{N}$@](?:(?:[^\s…—–.-]|[.-](?![.-]))*[\p{L}\p{N}$@])?")]
    private static partial Regex Word();
}
