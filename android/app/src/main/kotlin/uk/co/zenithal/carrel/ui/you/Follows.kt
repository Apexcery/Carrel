package uk.co.zenithal.carrel.ui.you

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import uk.co.zenithal.carrel.LocalContainer
import uk.co.zenithal.carrel.data.ApiException
import uk.co.zenithal.carrel.data.FollowList
import uk.co.zenithal.carrel.data.FollowListKind
import uk.co.zenithal.carrel.data.FollowState
import uk.co.zenithal.carrel.data.OWN_FOLLOWS_PATH
import uk.co.zenithal.carrel.data.OwnFollows
import uk.co.zenithal.carrel.data.ReaderSummary
import uk.co.zenithal.carrel.ui.components.ErrorNotice
import uk.co.zenithal.carrel.ui.components.FormMessage
import uk.co.zenithal.carrel.ui.components.LinkButton
import uk.co.zenithal.carrel.ui.components.PrimaryButton
import uk.co.zenithal.carrel.ui.components.SecondaryButton
import uk.co.zenithal.carrel.ui.components.SkeletonLine
import uk.co.zenithal.carrel.ui.components.Tone
import uk.co.zenithal.carrel.ui.rememberLoaded
import uk.co.zenithal.carrel.ui.theme.Carrel

/** "12 following · 8 followers", each opening its list. */
@Composable
fun FollowCounts(following: Int, followers: Int, openList: (FollowListKind) -> Unit, modifier: Modifier = Modifier) {
    val colors = Carrel.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        LinkButton("$following following", { openList(FollowListKind.Following) }, color = colors.inkSoft)
        Text(" · ", style = Carrel.type.mono, color = colors.inkSoft)
        LinkButton("$followers ${if (followers == 1) "follower" else "followers"}", { openList(FollowListKind.Followers) }, color = colors.inkSoft)
    }
}

/**
 * Follow, Request to follow (a private profile), Requested, or Following; the last two undo it. Nothing when `follow`
 * is null (signed out, or the reader's own). Leaving a private profile asks first, since following again means asking
 * again.
 */
@Composable
fun FollowButton(username: String, follow: FollowState?, isPublic: Boolean, modifier: Modifier = Modifier) {
    if (follow == null) return
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val colors = Carrel.colors
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirming by remember { mutableStateOf(false) }
    val change = { on: Boolean ->
        scope.launch {
            busy = true
            error = null
            try {
                container.follows.follow(username, on)
            } catch (e: ApiException) {
                error = e.message
            } finally {
                busy = false
            }
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (follow) {
            FollowState.None -> PrimaryButton(if (isPublic) "Follow" else "Request to follow", { if (!busy) change(true) }, enabled = !busy)
            FollowState.Requested -> SecondaryButton("Requested", { if (!busy) change(false) })
            FollowState.Following -> SecondaryButton("Following", { if (busy) Unit else if (isPublic) change(false) else confirming = true })
        }
        if (follow == FollowState.Requested) {
            Text("Tap to withdraw your request.", style = Carrel.type.mono, color = colors.inkSoft)
        }
        error?.let { FormMessage(it, Tone.Error) }
    }

    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            containerColor = colors.paperRaised,
            text = { Text("Unfollow @$username? Their profile is private, so you’d need to ask again to see it.", style = Carrel.type.body, color = colors.ink) },
            confirmButton = {
                LinkButton("Unfollow", {
                    confirming = false
                    change(false)
                }, Modifier.padding(horizontal = 8.dp), color = colors.danger)
            },
            dismissButton = { LinkButton("Cancel", { confirming = false }, Modifier.padding(horizontal = 8.dp)) },
        )
    }
}

/** A private profile seen by someone who isn't an approved follower: the username, and a way to ask to follow. */
@Composable
fun RestrictedProfile(username: String, follow: FollowState?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Avatar(null, "@$username")
        Column(Modifier.padding(start = 18.dp)) { ProfileName(username) }
    }
    Text(
        "This profile is private. Its reader approves who can see it.",
        style = Carrel.type.body,
        color = Carrel.colors.inkSoft,
        modifier = Modifier.padding(top = 24.dp, bottom = 16.dp),
    )
    FollowButton(username, follow, isPublic = false)
}

/**
 * A reader's followers, or the readers they follow (the website's /@username/followers): only the readers the
 * signed-in reader may see, with a line for the rest. On the reader's own followers (`own`), each can be removed.
 */
@Composable
fun FollowListScreen(username: String, kind: FollowListKind, own: Boolean, openReader: (String) -> Unit) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val colors = Carrel.colors
    val readers = remember { mutableStateListOf<ReaderSummary>() }
    var hidden by remember { mutableIntStateOf(0) }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<ApiException?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var removing by remember { mutableStateOf<String?>(null) }

    suspend fun load(offset: Int) {
        loading = true
        error = null
        try {
            val page = container.api.get("/readers/$username/${kind.path}?offset=$offset", FollowList.serializer())
            if (offset == 0) readers.clear()
            readers.addAll(page.readers)
            hidden = page.hidden
            hasMore = page.hasMore
        } catch (e: ApiException) {
            error = e
        } finally {
            loading = false
        }
    }
    LaunchedEffect(attempt) { load(0) }

    Column(Modifier.fillMaxSize().background(colors.paper).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 24.dp)) {
        if (error?.status == 404) {
            NotFound()
            return@Column
        }
        LinkButton("@$username", { openReader(username) })
        Text(kind.title, style = Carrel.type.displayMedium, color = colors.ink, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
        readers.forEach { reader ->
            ReaderRow(reader, openReader) {
                if (own && kind == FollowListKind.Followers) LinkButton("Remove", { removing = reader.username })
            }
        }
        when {
            loading && readers.isEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SkeletonLine(0.6f)
                SkeletonLine(0.5f)
            }
            error != null -> ErrorNotice(error?.message.orEmpty(), { scope.launch { load(readers.size) } })
            readers.isEmpty() && hidden == 0 ->
                Text(if (kind == FollowListKind.Followers) "No followers yet." else "Not following anyone yet.", style = Carrel.type.body, color = colors.inkSoft)
        }
        if (hidden > 0) {
            Text(
                "${if (readers.isEmpty()) "" else "And "}$hidden ${if (hidden == 1) "reader" else "readers"} with a private profile.",
                style = Carrel.type.body,
                color = colors.inkSoft,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        if (hasMore) {
            PrimaryButton(if (loading) "Loading…" else "Load more", { if (!loading) scope.launch { load(readers.size) } }, Modifier.padding(top = 20.dp), enabled = !loading)
        }
    }

    removing?.let { name ->
        AlertDialog(
            onDismissRequest = { removing = null },
            containerColor = colors.paperRaised,
            text = { Text("Remove @$name from your followers? They won’t be told.", style = Carrel.type.body, color = colors.ink) },
            confirmButton = {
                LinkButton("Remove", {
                    removing = null
                    scope.launch {
                        try {
                            container.follows.remove(name)
                            attempt++
                        } catch (e: ApiException) {
                            error = e
                        }
                    }
                }, Modifier.padding(horizontal = 8.dp), color = colors.danger)
            },
            dismissButton = { LinkButton("Cancel", { removing = null }, Modifier.padding(horizontal = 8.dp)) },
        )
    }
}

/** Requests to follow the signed-in reader's private profile, newest first, to approve or decline. */
@Composable
fun FollowRequestsScreen(openReader: (String) -> Unit) {
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val colors = Carrel.colors
    val follows = rememberLoaded(OWN_FOLLOWS_PATH, OwnFollows.serializer())
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val answer = { action: suspend () -> Unit ->
        scope.launch {
            busy = true
            error = null
            try {
                action()
            } catch (e: ApiException) {
                error = e.message
            } finally {
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxSize().background(colors.paper).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 24.dp)) {
        Text("Follow requests", style = Carrel.type.displayMedium, color = colors.ink, modifier = Modifier.padding(bottom = 16.dp))
        val requests = follows.loaded.data?.requests
        when {
            requests != null -> {
                if (requests.isEmpty()) Text("No requests waiting.", style = Carrel.type.body, color = colors.inkSoft)
                requests.forEach { request ->
                    ReaderRow(ReaderSummary(request.username, request.avatarUrl), openReader) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            PrimaryButton("Approve", { if (!busy) answer { container.follows.approve(request.username) } }, enabled = !busy)
                            LinkButton("Decline", { if (!busy) answer { container.follows.remove(request.username) } })
                        }
                    }
                }
            }
            follows.loaded.error != null -> ErrorNotice(follows.loaded.error.message.orEmpty(), follows.retry)
            else -> SkeletonLine(0.6f)
        }
        error?.let { FormMessage(it, Tone.Error, Modifier.padding(top = 12.dp)) }
    }
}

/** A reader's picture and username, opening their profile, with any actions after. */
@Composable
private fun ReaderRow(reader: ReaderSummary, openReader: (String) -> Unit, actions: @Composable () -> Unit) {
    val colors = Carrel.colors
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clickable(role = Role.Button) { openReader(reader.username) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(reader.avatarUrl, "@${reader.username}’s profile picture", diameter = 32.dp, zoomable = false)
                Text(
                    "@${reader.username}",
                    style = Carrel.type.mono,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp),
                )
            }
            actions()
        }
        HorizontalDivider(color = colors.rule)
    }
}
