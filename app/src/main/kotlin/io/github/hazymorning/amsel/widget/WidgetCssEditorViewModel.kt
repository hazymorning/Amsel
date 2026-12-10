package io.github.hazymorning.amsel.widget

import android.widget.RemoteViews
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
internal data class WidgetCssEditorUiState(
    val problems: List<CssProblem> = emptyList(),
    /** At rest and as it plays; null until drawn. */
    val pictures: List<RemoteViews?> = Undrawn,
    val wallpaper: Color? = null,
)

private val Undrawn = listOf<RemoteViews?>(null, null)

/** Shows Amsel's own colours as a sheet until another is written; written back unchanged, none is stored. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class WidgetCssEditorViewModel(private val widgets: WidgetController, wallpaper: suspend () -> Color?) :
    ViewModel() {
    /** As typed, so the field never waits for a flow; null until read. */
    var text by mutableStateOf<String?>(null)
        private set

    // The problems show at once; the pictures follow once drawn, and only where an edit changes them.
    val state: StateFlow<WidgetCssEditorUiState> = combine(
        widgets.css.sheets,
        widgets.css.sheets
            .distinctUntilChanged { shown, edited -> shown.drawsLike(edited) }
            .mapLatest<WidgetCss, List<RemoteViews?>> { widgets.styled(it) }
            .onStart { emit(Undrawn) },
        flow { emit(wallpaper()) }.onStart { emit(null) },
    ) { sheet, pictures, ground -> WidgetCssEditorUiState(sheet.problems, pictures, ground) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_AFTER_MS), WidgetCssEditorUiState())

    init {
        viewModelScope.launch { text = widgets.css.current().text.ifEmpty { WidgetCss.Amsel } }
    }

    fun edit(written: String) {
        val kept = written.take(WidgetCss.MAX_LENGTH)
        text = kept
        widgets.css.edit(if (kept == WidgetCss.Amsel) "" else kept)
    }

    fun reset() = edit(WidgetCss.Amsel)

    private companion object {
        const val STOP_AFTER_MS = 5_000L
    }
}
