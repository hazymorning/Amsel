package io.github.hazymorning.amsel.widget

import android.widget.RemoteViews
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.MessageController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
internal data class WidgetCssEditorUiState(
    val problems: List<CssProblem> = emptyList(),
    /** At rest and as it plays, as the sheet on the page draws them; null until drawn. */
    val pictures: List<RemoteViews?> = Undrawn,
    val wallpaper: Color? = null,
)

private val Undrawn = listOf<RemoteViews?>(null, null)

/**
 * The page's sheet, shown on the page's widgets as typed; the widgets on the home screen take it once applied. Amsel's
 * own colours show as a sheet until another is applied, and applied unchanged none is stored.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class WidgetCssEditorViewModel(
    private val widgets: WidgetController,
    private val messages: MessageController,
    wallpaper: suspend () -> Color?,
) : ViewModel() {
    /** As typed, so the field never waits for a flow; null until read. */
    var text by mutableStateOf<String?>(null)
        private set

    /** As the page shows the sheet the widgets have; null until read. */
    private var applied by mutableStateOf<String?>(null)

    /** The page's sheet differs from the widgets'. */
    val changed: Boolean get() = text != applied

    /** Something other than Amsel's own colours is on the page or on the widgets. */
    val resettable: Boolean get() = text != null && (text != WidgetCss.Amsel || applied != WidgetCss.Amsel)

    private val draft = MutableStateFlow<WidgetCss?>(null)

    // The problems show at once; the pictures follow once drawn, and only where an edit changes them.
    val state: StateFlow<WidgetCssEditorUiState> = combine(
        draft.filterNotNull(),
        draft.filterNotNull()
            .distinctUntilChanged { shown, edited -> shown.drawsLike(edited) }
            .mapLatest<WidgetCss, List<RemoteViews?>> { widgets.styled(it) }
            .onStart { emit(Undrawn) },
        flow { emit(wallpaper()) }.onStart { emit(null) },
    ) { sheet, pictures, ground -> WidgetCssEditorUiState(sheet.problems, pictures, ground) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), WidgetCssEditorUiState())

    init {
        viewModelScope.launch {
            val shown = widgets.css.text().ifEmpty { WidgetCss.Amsel }
            applied = shown
            edit(shown)
        }
    }

    fun edit(written: String) {
        val kept = written.take(WidgetCss.MAX_LENGTH)
        text = kept
        draft.value = widgets.css.parse(kept)
    }

    fun apply() {
        store(text ?: return)
        messages.show(R.string.widget_css_applied)
    }

    /** At once, on the page and the widgets; Undo brings back both as they were. */
    fun reset() {
        val typed = text ?: return
        val before = applied ?: return
        edit(WidgetCss.Amsel)
        store(WidgetCss.Amsel)
        messages.showUndo(R.string.widget_css_reset_done) {
            edit(typed)
            store(before)
        }
    }

    private fun store(shown: String) {
        applied = shown
        widgets.css.apply(if (shown == WidgetCss.Amsel) "" else shown)
    }

    private companion object {
        const val STOP_AFTER_MS = 5_000L
    }
}
