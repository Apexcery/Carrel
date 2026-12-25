@file:OptIn(ExperimentalReadiumApi::class)

package uk.co.zenithal.carrel.reader

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.ExperimentalReadiumApi
import uk.co.zenithal.carrel.data.SavedBookmark

// Where a bookmark is in a chapter, found again however the text flows: by the page's first words, or its picture.
// Ported from the website (web/src/reader/bookmarkPlace.ts); keep the two in step, as they open each other's bookmarks.

/**
 * The page showing, as a Readium Locator (JSON): how far through the chapter it is, with its first words (and a little
 * either side), or on a page without any, its first picture. Null if the page can't be read.
 */
suspend fun pagePlace(navigator: EpubNavigatorFragment, chapter: String?): JSONObject? {
    val found = navigator.run("return pagePlace();") ?: return null
    val current = navigator.currentLocator.value
    val place = JSONObject()
        .put("href", current.href.toString())
        .put("type", current.mediaType.toString())
        .put("locations", found.getJSONObject("locations").put("totalProgression", current.locations.totalProgression ?: 0.0))
    chapter?.let { place.put("title", it.take(MAX_TITLE)) }
    found.optJSONObject("text")?.let { place.put("text", it) }
    return place
}

/** Which of the bookmarks, all in the chapter showing, are on the screen showing; null if the page can't be read. */
suspend fun bookmarksOnPage(navigator: EpubNavigatorFragment, bookmarks: List<SavedBookmark>): List<SavedBookmark>? {
    if (bookmarks.isEmpty()) return emptyList()
    val places = JSONArray(bookmarks.map { JSONObject(it.locator) })
    val shown = navigator.run("return { shown: $places.map(isOnPage) };")?.optJSONArray("shown") ?: return null
    return bookmarks.filterIndexed { i, _ -> shown.optBoolean(i) }
}

/** The words shown for a bookmark in the list, in one line, ending at a whole word; null for a picture. */
fun bookmarkWords(highlight: String?, after: String?): String? {
    val words = highlight.orEmpty().replace(SPACES, " ").trim().ifEmpty { return null }
    // All of the chapter's last words, or cut off.
    if (after.isNullOrEmpty()) return words
    val whole = if (after.first().isWhitespace() || highlight!!.last().isWhitespace()) words else words.replace(LAST_WORD, "")
    return whole.trimEnd { it.isWhitespace() || it in ",;:.–—-" } + "…"
}

private val SPACES = Regex("""\s+""")
private val LAST_WORD = Regex("""\s+\S*$""")
private const val MAX_TITLE = 200

private suspend fun EpubNavigatorFragment.run(script: String): JSONObject? = try {
    evaluateJavascript("(function() { $FUNCTIONS $script })();")?.takeIf { it != "null" }?.let(::JSONObject)
} catch (_: JSONException) {
    null
}

private val FUNCTIONS = """
    var VISIBLE = /[^\s\u200b\ufeff]/;
    var scroller = document.scrollingElement;
    // Whether something starts on the screen showing (the width is rounded, hence the pixel to spare).
    var startsOn = function(rect) {
        return rect.width > 0 && rect.height > 0 && rect.left > -1 && rect.left < window.innerWidth - 1;
    };
    // Where most of a picture is, as it can be cut, leaving a sliver at the foot of the column before.
    var pictureRect = function(picture) {
        return Array.prototype.slice.call(picture.getClientRects()).sort(function(a, b) { return b.height - a.height; })[0];
    };
    // The chapter's text, with where each of its text nodes starts in it.
    var text = '';
    var nodes = [];
    var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT | NodeFilter.SHOW_CDATA_SECTION);
    for (var next = walker.nextNode(); next; next = walker.nextNode()) {
        nodes.push({ node: next, start: text.length });
        text += next.textContent;
    }
    var letterRect = function(at) {
        var i = nodes.length - 1;
        while (nodes[i].start > at) i--;
        var range = document.createRange();
        range.setStart(nodes[i].node, at - nodes[i].start);
        range.setEnd(nodes[i].node, at - nodes[i].start + 1);
        return range.getClientRects()[0];
    };
    // A selector for just this element, by its place in the chapter.
    var selectorOf = function(element) {
        var steps = [];
        for (var at = element; at.parentElement && at !== document.body; at = at.parentElement) {
            steps.unshift(':nth-child(' + (Array.prototype.indexOf.call(at.parentElement.children, at) + 1) + ')');
        }
        return ['body'].concat(steps).join(' > ');
    };
    var pagePlace = function() {
        var progression = Math.abs(scroller.scrollLeft) / scroller.scrollWidth;
        var range = document.createRange();
        for (var n = 0; n < nodes.length; n++) {
            var node = nodes[n].node;
            var words = node.textContent;
            if (!VISIBLE.test(words)) continue;
            range.selectNodeContents(node);
            if (!Array.prototype.some.call(range.getClientRects(), startsOn)) continue;
            for (var i = 0; i < words.length; i++) {
                if (!VISIBLE.test(words[i])) continue;
                range.setStart(node, i);
                range.setEnd(node, i + 1);
                var rect = range.getClientRects()[0];
                if (!rect || !startsOn(rect)) continue;
                var at = nodes[n].start + i;
                return {
                    locations: { progression: progression },
                    text: { before: text.slice(Math.max(0, at - 32), at), highlight: text.slice(at, at + 64), after: text.slice(at + 64, at + 96) }
                };
            }
        }
        var pictures = document.querySelectorAll('img, svg, image, video');
        for (var p = 0; p < pictures.length; p++) {
            var box = pictureRect(pictures[p]);
            if (box && startsOn(box)) return { locations: { progression: progression, cssSelector: selectorOf(pictures[p]) } };
        }
        return { locations: { progression: progression } };
    };
    // Where a bookmark's words start in the chapter's text (the nearest to its place, if they're there twice), or -1.
    var wordsAt = function(place) {
        var before = place.text.before || '', highlight = place.text.highlight, after = place.text.after || '';
        var expected = ((place.locations || {}).progression || 0) * text.length;
        var nearest = function(words, offset) {
            var best = -1;
            for (var i = text.indexOf(words); i >= 0; i = text.indexOf(words, i + 1)) {
                if (best < 0 || Math.abs(i + offset - expected) < Math.abs(best - expected)) best = i + offset;
            }
            return best;
        };
        var at = nearest(before + highlight + after, before.length);
        return at < 0 ? nearest(highlight, 0) : at;
    };
    // Whether a bookmark is on the screen showing. In a copy of the book without its words or picture, it's where it was
    // by how far through the chapter it is.
    var isOnPage = function(place) {
        var locations = place.locations || {};
        var at = place.text && place.text.highlight ? wordsAt(place) : -1;
        var rect = null;
        if (at >= 0) {
            rect = letterRect(at);
        } else if (locations.cssSelector) {
            var picture = document.querySelector(locations.cssSelector);
            rect = picture && pictureRect(picture);
        }
        if (rect && rect.width > 0) return startsOn(rect);
        var left = (locations.progression || 0) * scroller.scrollWidth - Math.abs(scroller.scrollLeft);
        return left > -1 && left < window.innerWidth - 1;
    };
""".trimIndent()
