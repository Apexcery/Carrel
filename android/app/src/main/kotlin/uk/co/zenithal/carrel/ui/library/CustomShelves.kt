package uk.co.zenithal.carrel.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import uk.co.zenithal.carrel.LocalContainer
import uk.co.zenithal.carrel.data.ApiException
import uk.co.zenithal.carrel.data.BookDetail
import uk.co.zenithal.carrel.data.CustomShelvesSerializer
import uk.co.zenithal.carrel.data.LIBRARY_PATH
import uk.co.zenithal.carrel.data.Loaded
import uk.co.zenithal.carrel.data.LibrarySerializer
import uk.co.zenithal.carrel.data.MAX_SHELF_NAME
import uk.co.zenithal.carrel.data.ReadingStatus
import uk.co.zenithal.carrel.data.SHELVES_PATH
import uk.co.zenithal.carrel.data.contains
import uk.co.zenithal.carrel.data.onCustomShelf
import uk.co.zenithal.carrel.ui.Loadable
import uk.co.zenithal.carrel.ui.components.ErrorNotice
import uk.co.zenithal.carrel.ui.components.Field
import uk.co.zenithal.carrel.ui.components.FormMessage
import uk.co.zenithal.carrel.ui.components.Kicker
import uk.co.zenithal.carrel.ui.components.LinkButton
import uk.co.zenithal.carrel.ui.components.Tone
import uk.co.zenithal.carrel.ui.rememberLoaded
import uk.co.zenithal.carrel.ui.theme.Carrel

/**
 * Where a book is for the signed-in reader, as the website's picker: one button showing its status (none until it's in
 * the library) and the custom shelves it's on, opening a sheet to change them. Each choice saves straight away; custom
 * shelves work whether or not the book is in the library. Searching the shelves for a name that isn't one offers a new
 * shelf (private) with the book on it.
 * Without a signal, putting the book on a shelf or taking it off is kept on the phone to send later (see ShelfChanges);
 * a new shelf needs one. Choosing Read closes the sheet, since the panel then opens the finished sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelfPicker(book: BookDetail, status: ReadingStatus?, statusEnabled: Boolean, onStatus: (ReadingStatus) -> Unit) {
    val container = LocalContainer.current
    val colors = Carrel.colors
    val loadable = rememberLoaded(SHELVES_PATH, CustomShelvesSerializer)
    val shelves = loadable.loaded.data
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var open by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    fun change(action: suspend () -> Unit, onDone: () -> Unit = {}) = scope.change({ busy = it }, { error = it }, action, onDone)

    val label = listOfNotNull(
        status?.label ?: "Choose a status",
        shelves.orEmpty().filter { book.id in it }.joinToString(", ") { it.name }.ifEmpty { null },
    ).joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .border(1.dp, colors.ruleStrong, RoundedCornerShape(2.dp))
            .clickable(onClickLabel = "Choose status and shelves", role = Role.Button) {
                // Each opening starts the search over.
                query = ""
                error = null
                open = true
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            label,
            style = Carrel.type.mono.copy(letterSpacing = 0.04.em),
            color = colors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text("▾", style = Carrel.type.mono, color = colors.inkSoft)
    }

    if (!open) return
    val name = query.trim()
    val terms = name.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val matches = shelves.orEmpty().filter { shelf -> terms.all { it in shelf.name.lowercase() } }
    val canCreate = shelves != null && name.isNotEmpty() && shelves.none { it.name.equals(name, ignoreCase = true) }
    val create = { if (canCreate && !busy) change({ container.shelves.create(name, book.id) }) { query = "" } }

    ModalBottomSheet(
        onDismissRequest = { open = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.paper,
    ) {
        LazyColumn(Modifier.fillMaxWidth().imePadding().padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { GroupHeading("Status") }
            items(ReadingStatus.entries) { choice ->
                PickerRow(choice.label, choice == status, radio = true, enabled = statusEnabled) {
                    onStatus(choice)
                    if (choice == ReadingStatus.Read) open = false
                }
            }
            item { GroupHeading("Your shelves") }
            if (shelves == null) {
                item { loadable.loaded.error?.let { ErrorNotice(it.message.orEmpty(), loadable.retry) } }
            } else {
                item {
                    Field(
                        if (shelves.isEmpty()) "Name a new shelf" else "Search or name a new shelf",
                        query,
                        { if (it.length <= MAX_SHELF_NAME) query = it },
                        Modifier.padding(bottom = 8.dp),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        onDone = create,
                    )
                }
                items(matches, key = { it.id }) { shelf ->
                    val on = book.id in shelf
                    PickerRow(shelf.name, on, radio = false, enabled = !busy) { change({ container.shelves.setOn(shelf, book, !on) }) }
                }
                if (canCreate) {
                    item { LinkButton(if (busy) "Adding…" else "New shelf “$name”", create, Modifier.padding(vertical = 8.dp)) }
                }
            }
            error?.let { item { FormMessage(it, Tone.Error) } }
        }
    }
}

/** A group's heading in the picker's sheet, as the edition chooser's. */
@Composable
private fun GroupHeading(text: String) {
    Text(
        text.uppercase(),
        style = Carrel.type.monoMedium.copy(letterSpacing = 0.12.em),
        color = Carrel.colors.accent,
        modifier = Modifier.padding(top = 18.dp, bottom = 4.dp),
    )
}

/** A status to choose (a radio) or a shelf to tick (a checkbox), in the site accent. */
@Composable
private fun PickerRow(label: String, chosen: Boolean, radio: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val colors = Carrel.colors
    Row(
        Modifier
            .fillMaxWidth()
            .then(
                if (radio) Modifier.selectable(chosen, enabled = enabled, role = Role.RadioButton, onClick = onClick)
                else Modifier.toggleable(chosen, enabled = enabled, role = Role.Checkbox) { onClick() },
            )
            .alpha(if (enabled) 1f else 0.6f)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (radio) {
            RadioButton(chosen, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = colors.accent, unselectedColor = colors.ruleStrong))
        } else {
            Checkbox(
                chosen,
                onCheckedChange = null,
                colors = CheckboxDefaults.colors(checkedColor = colors.accent, uncheckedColor = colors.ruleStrong, checkmarkColor = colors.onAccent),
            )
        }
        Text(label, style = Carrel.type.body, color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Every book on one of the reader's own custom shelves, as on a status shelf, with whether it's public and ways to
 * switch that, rename it, or delete it (then `onDeleted`).
 */
@Composable
fun CustomShelfScreen(id: Long, openBook: (path: String) -> Unit, onDeleted: () -> Unit) {
    val container = LocalContainer.current
    val colors = Carrel.colors
    val shelves = rememberLoaded(SHELVES_PATH, CustomShelvesSerializer)
    val library = rememberLoaded(LIBRARY_PATH, LibrarySerializer)
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }
    fun change(action: suspend () -> Unit, onDone: () -> Unit = {}) = scope.change({ busy = it }, { error = it }, action, onDone)

    val shelf = shelves.loaded.data?.firstOrNull { it.id == id }
    // Deleted, perhaps on another device.
    if (shelves.loaded.data != null && shelf == null) {
        Column(Modifier.fillMaxSize().background(colors.paper).padding(horizontal = 16.dp, vertical = 24.dp)) {
            Kicker("Not on the shelf")
            Text("This shelf doesn’t exist.", style = Carrel.type.displayMedium, color = colors.ink, modifier = Modifier.padding(top = 8.dp))
        }
        return
    }
    // The library waits for the shelf, so the page shows when both are there.
    val books = Loadable(
        Loaded(
            library.loaded.data?.takeIf { shelf != null },
            library.loaded.refreshing || shelves.loaded.refreshing,
            library.loaded.error ?: shelves.loaded.error?.takeIf { shelf == null },
        ),
    ) {
        library.retry()
        shelves.retry()
    }

    ShelfScreen(
        shelf?.name.orEmpty(),
        null,
        "Your shelves",
        books,
        openBook,
        books = { items -> shelf?.let { onCustomShelf(items, it) }.orEmpty() },
        empty = "Nothing on this shelf yet. Put books on it from their pages.",
    ) {
        if (shelf != null) {
            Column(Modifier.padding(top = 14.dp)) {
                Text(
                    if (shelf.isPublic) "Public: shows on your profile." else "Private: only you can see it.",
                    style = Carrel.type.body,
                    color = colors.inkSoft,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    LinkButton(if (shelf.isPublic) "Make private" else "Make public", {
                        if (!busy) change({ container.shelves.save(shelf, isPublic = !shelf.isPublic) })
                    }, color = colors.ink)
                    LinkButton("Rename", {
                        error = null
                        renaming = true
                    }, color = colors.ink)
                    LinkButton("Delete shelf", { confirmingDelete = true }, color = colors.danger)
                }
                if (!renaming) error?.let { FormMessage(it, Tone.Error) }
            }
        }
    }

    if (renaming && shelf != null) {
        NameDialog(shelf.name, "Save", busy, error, { name -> change({ container.shelves.save(shelf, name = name.trim()) }) { renaming = false } }) {
            error = null
            renaming = false
        }
    }

    if (confirmingDelete && shelf != null) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            containerColor = colors.paperRaised,
            text = { Text("Delete “${shelf.name}”? Its books stay in your library and on your other shelves.", style = Carrel.type.body, color = colors.ink) },
            confirmButton = {
                LinkButton("Delete", {
                    confirmingDelete = false
                    change({ container.shelves.delete(shelf.id) }, onDeleted)
                }, Modifier.padding(horizontal = 8.dp), color = colors.danger)
            },
            dismissButton = { LinkButton("Cancel", { confirmingDelete = false }, Modifier.padding(horizontal = 8.dp)) },
        )
    }
}

/** Runs a change to the shelves, busy meanwhile, keeping the API's message if it fails. */
private fun CoroutineScope.change(
    setBusy: (Boolean) -> Unit,
    setError: (String?) -> Unit,
    action: suspend () -> Unit,
    onDone: () -> Unit,
) = launch {
    setBusy(true)
    setError(null)
    try {
        action()
        onDone()
    } catch (e: ApiException) {
        setError(e.message)
    } finally {
        setBusy(false)
    }
}

/** A shelf's name to choose, for a new shelf or renaming one. */
@Composable
private fun NameDialog(initial: String, confirm: String, busy: Boolean, error: String?, onSave: (String) -> Unit, onClose: () -> Unit) {
    val colors = Carrel.colors
    var name by rememberSaveable { mutableStateOf(initial) }
    val save = { if (!busy) onSave(name) }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = colors.paperRaised,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(
                    "Shelf name",
                    name,
                    { if (it.length <= MAX_SHELF_NAME) name = it },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    onDone = save,
                )
                error?.let { FormMessage(it, Tone.Error) }
            }
        },
        confirmButton = { LinkButton(if (busy) "Saving…" else confirm, save, Modifier.padding(horizontal = 8.dp), color = colors.ink) },
        dismissButton = { LinkButton("Cancel", onClose, Modifier.padding(horizontal = 8.dp)) },
    )
}
