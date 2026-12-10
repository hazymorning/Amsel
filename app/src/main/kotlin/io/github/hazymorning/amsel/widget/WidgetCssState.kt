package io.github.hazymorning.amsel.widget

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

/**
 * The widgets' style sheet, read once from [store]. An edit holds at once for the next draw and is written, and
 * [written] called, once typing pauses; the write runs in [scope], so leaving the page does not lose it.
 */
internal class WidgetCssState(
    private val store: WidgetStore,
    private val scope: CoroutineScope,
    private val written: () -> Unit,
) {
    /** Null until read. */
    private val sheet = MutableStateFlow<WidgetCss?>(null)
    private var writing: Job? = null

    /** The sheet, then each edit. */
    val sheets: Flow<WidgetCss> = flow {
        current()
        emitAll(sheet.filterNotNull())
    }

    suspend fun current(): WidgetCss {
        sheet.value?.let { return it }
        val read = WidgetCss.parse(store.css())
        // An edit made while the store was read is newer.
        sheet.compareAndSet(null, read)
        return sheet.value ?: read
    }

    @Synchronized
    fun edit(text: String) {
        val edited = WidgetCss.parse(text)
        sheet.value = edited
        writing?.cancel()
        writing = scope.launch {
            delay(PAUSE_MS)
            store.setCss(edited.text)
            written()
        }
    }

    private companion object {
        /** Long enough to type through, short enough to see the widgets follow. */
        const val PAUSE_MS = 600L
    }
}
