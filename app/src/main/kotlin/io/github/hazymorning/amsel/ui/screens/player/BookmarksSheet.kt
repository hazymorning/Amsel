package io.github.hazymorning.amsel.ui.screens.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.Bookmark
import io.github.hazymorning.amsel.data.wholeSeconds
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.components.AlignedText
import io.github.hazymorning.amsel.ui.components.LabelledField
import io.github.hazymorning.amsel.ui.components.ListRow
import io.github.hazymorning.amsel.ui.components.SheetHeader
import io.github.hazymorning.amsel.ui.components.TextAction
import io.github.hazymorning.amsel.ui.components.accessibilityAction
import io.github.hazymorning.amsel.ui.components.dateText
import io.github.hazymorning.amsel.ui.components.formatDuration
import io.github.hazymorning.amsel.ui.components.sheetEdges
import io.github.hazymorning.amsel.ui.model.DOT_SEPARATOR
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.capHeight
import io.github.hazymorning.amsel.ui.theme.lineHeight
import java.time.Instant
import java.time.ZoneId

@Composable
fun BookmarksSheetContent(
    bookmarks: List<Bookmark>,
    onJump: (Bookmark) -> Unit,
    onDelete: (Bookmark) -> Unit,
    onNote: (Bookmark, String) -> Unit,
    titles: Boolean,
) {
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    val end = if (bookmarks.isEmpty()) Space.SheetEdge else bookmarkEnd()
    Column(Modifier.fillMaxWidth().padding(bottom = end)) {
        SheetHeader(stringResource(R.string.bookmarks))
        Spacer(Modifier.height(if (bookmarks.isEmpty()) Space.HeaderToContent else Space.HeaderToRows))
        if (bookmarks.isEmpty()) {
            AlignedText(
                stringResource(R.string.bookmarks_empty),
                Modifier.padding(horizontal = Keyline.Margin),
                MaterialTheme.typography.bodyLarge,
            )
            return@Column
        }
        val list = rememberLazyListState()
        LazyColumn(Modifier.sheetEdges(list), state = list) {
            items(bookmarks, key = { it.id }) { bookmark ->
                if (editing == bookmark.id) {
                    NoteField(bookmark, onSave = { onNote(bookmark, it) }, onFinish = { editing = null })
                } else {
                    BookmarkRow(bookmark, titles, onJump, onDelete, onEditNote = { editing = bookmark.id })
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookmarkRow(
    bookmark: Bookmark,
    titles: Boolean,
    onJump: (Bookmark) -> Unit,
    onDelete: (Bookmark) -> Unit,
    onEditNote: () -> Unit,
) {
    val where = listOfNotNull(
        bookmark.itemTitle.takeIf { titles },
        bookmark.chapter?.let { stringResource(R.string.chapter, it) },
        formatDuration(bookmark.positionMs.wholeSeconds()),
    ).joinToString(DOT_SEPARATOR)
    val date = dateText(
        remember(bookmark.createdAtMs) {
            Instant.ofEpochMilli(bookmark.createdAtMs).atZone(ZoneId.systemDefault()).toLocalDate()
        },
    )
    val delete = stringResource(R.string.bookmark_delete)
    val state = rememberSwipeToDismissBoxState()
    SwipeToDismissBox(
        state,
        backgroundContent = {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = Keyline.Margin),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Text(
                    delete,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        enableDismissFromStartToEnd = false,
        onDismiss = { if (it != SwipeToDismissBoxValue.Settled) onDelete(bookmark) },
    ) {
        Column(
            Modifier
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .semantics {
                    customActions = listOf(accessibilityAction(delete) { onDelete(bookmark) })
                },
        ) {
            ListRow(
                title = where,
                subtitle = date,
                onClick = { onJump(bookmark) },
            )
            Box(Modifier.padding(start = Keyline.Margin, end = Keyline.Margin, bottom = Space.S3)) {
                TextAction(
                    bookmark.note.ifBlank { stringResource(R.string.bookmark_note_add) },
                    onEditNote,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    icon = if (bookmark.note.isBlank()) R.drawable.ic_edit else null,
                )
            }
        }
    }
}

@Composable
private fun bookmarkEnd(): Dp {
    val style = MaterialTheme.typography.bodyMedium
    val below = with(LocalDensity.current) { (lineHeight(style) - capHeight(style)) / 2 }
    return (Space.SheetEdge - Space.S3 - below).coerceAtLeast(0.dp)
}

@Composable
private fun NoteField(bookmark: Bookmark, onSave: (String) -> Unit, onFinish: () -> Unit) {
    var text by rememberSaveable(bookmark.id) { mutableStateOf(bookmark.note) }
    val typed by rememberUpdatedState(text)
    val save by rememberUpdatedState(onSave)
    DisposableEffect(bookmark.id) { onDispose { if (typed != bookmark.note) save(typed) } }
    LabelledField(
        text,
        { text = it },
        stringResource(R.string.bookmark_note),
        Modifier.padding(horizontal = Keyline.Margin, vertical = Space.S2),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onFinish() }),
    )
}

@Composable
fun BookmarksRoute(item: MediaUi, onClose: () -> Unit) {
    val graph = LocalContext.current.graph
    val all by graph.bookmarks.all.collectAsStateWithLifecycle()
    val podcast = item.kind == MediaKind.Podcast
    val shown = remember(all, item.key) {
        all.filter { (if (podcast) it.parentKey else it.itemKey) == item.key }
    }
    BookmarksSheetContent(
        shown,
        onJump = {
            graph.bookmarks.play(it)
            onClose()
        },
        onDelete = graph.bookmarks::delete,
        onNote = { bookmark, note -> graph.bookmarks.setNote(bookmark.id, note) },
        titles = podcast,
    )
}
