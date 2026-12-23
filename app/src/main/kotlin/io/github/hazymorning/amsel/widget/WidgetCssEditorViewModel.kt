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
import io.github.hazymorning.amsel.ui.WhileShown
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
    val pictures: List<RemoteViews?> = Undrawn,
    val wallpaper: Color? = null,
)

private val Undrawn = listOf<RemoteViews?>(null, null)

/**
 * Shown on the page's widgets as typed; the widgets on the home screen take it once applied. Amsel's own colours show
 * as a sheet until another is applied, and applied unchanged none is stored.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class WidgetCssEditorViewModel(
    private val widgets: WidgetController,
    private val messages: MessageController,
    wallpaper: suspend () -> Color?,
) : ViewModel() {
    var text by mutableStateOf<String?>(null)
        private set

    private var applied by mutableStateOf<String?>(null)

    val changed: Boolean get() = text != applied

    val resettable: Boolean get() = text != null && (text != WidgetCss.Amsel || applied != WidgetCss.Amsel)

    private val draft = MutableStateFlow<WidgetCss?>(null)

    val state: StateFlow<WidgetCssEditorUiState> = combine(
        draft.filterNotNull(),
        draft.filterNotNull()
            .distinctUntilChanged { shown, edited -> shown.drawsLike(edited) }
            .mapLatest<WidgetCss, List<RemoteViews?>> { widgets.restingAndPlaying(it) }
            .onStart { emit(Undrawn) },
        flow { emit(wallpaper()) }.onStart { emit(null) },
    ) { sheet, pictures, ground -> WidgetCssEditorUiState(sheet.problems, pictures, ground) }
        .stateIn(viewModelScope, WhileShown, WidgetCssEditorUiState())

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
}
