package uk.co.zenithal.carrel.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import uk.co.zenithal.carrel.data.ApiClient
import uk.co.zenithal.carrel.data.ApiException
import uk.co.zenithal.carrel.data.Feed
import uk.co.zenithal.carrel.data.FeedItem

/**
 * What the readers the signed-in reader follows have been reading, a page at a time. Kept while the reader opens a book
 * and comes back, but never saved on the phone: the API checks who may see what on every read, so it's asked again each
 * time the feed shows.
 */
class FeedViewModel(private val api: ApiClient) : ViewModel() {
    /** Null until the first page has loaded. */
    var items by mutableStateOf<List<FeedItem>?>(null)
        private set
    /** Asks for the page after the last one shown; null when there isn't one. */
    var next by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var pages = 1
    private var last: suspend () -> Unit = {}

    /** Loads the feed again from the top, as far as the reader had got, so they keep their place. */
    fun refresh() = load {
        val fresh = mutableListOf<FeedItem>()
        var after: String? = null
        var loaded = 0
        do {
            val page = page(after)
            fresh += page.items
            after = page.next
            loaded++
        } while (after != null && loaded < pages)
        items = fresh
        next = after
        pages = loaded
    }

    fun loadMore() {
        val after = next ?: return
        load {
            val page = page(after)
            items = items.orEmpty() + page.items
            next = page.next
            pages++
        }
    }

    /** Tries whatever failed again. */
    fun retry() = load(last)

    private suspend fun page(before: String?) = api.get(if (before == null) "/feed" else "/feed?before=$before", Feed.serializer())

    private fun load(block: suspend () -> Unit) {
        if (loading) return
        last = block
        loading = true
        error = null
        viewModelScope.launch {
            try {
                block()
            } catch (e: ApiException) {
                error = e.message
            } finally {
                loading = false
            }
        }
    }
}
