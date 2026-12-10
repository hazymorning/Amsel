package io.github.hazymorning.amsel.widget

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

/**
 * The widgets' style sheet as applied, read once from [store] and parsed with the phone's colours as they are when
 * drawn ([tokens]). [apply] holds at once for the next draw, writes in [scope], so leaving the page does not lose it,
 * then calls [applied].
 */
internal class WidgetCssState(
    private val store: WidgetStore,
    private val scope: CoroutineScope,
    private val tokens: () -> SystemTokens,
    private val applied: () -> Unit,
) {
    /** As written, empty for Amsel's own colours; null until read. */
    private val text = MutableStateFlow<String?>(null)

    @Volatile private var parsed: Parsed? = null
    private var writing: Job? = null

    /** The applied sheet as written, then each one applied. */
    val texts: Flow<String> = flow {
        text()
        emitAll(text.filterNotNull())
    }

    suspend fun text(): String {
        text.value?.let { return it }
        val read = store.css()
        // A sheet applied while the store was read is newer.
        text.compareAndSet(null, read)
        return text.value ?: read
    }

    /** The applied sheet, parsed again where the phone's colours changed since. */
    suspend fun current(): WidgetCss {
        val written = text()
        val now = tokensFor(written)
        parsed?.takeIf { it.text == written && it.tokens == now }?.let { return it.css }
        return WidgetCss.parse(written, now).also { parsed = Parsed(written, now, it) }
    }

    /** A sheet as it would look with the phone's colours now. */
    fun parse(written: String): WidgetCss = WidgetCss.parse(written, tokensFor(written))

    /** Whether the widgets look different with the phone's colours now than when last drawn. */
    suspend fun recoloured(): Boolean {
        val drawn = parsed?.css ?: return false
        return !current().drawsLike(drawn)
    }

    @Synchronized
    fun apply(written: String) {
        text.value = written
        writing?.cancel()
        writing = scope.launch {
            store.setCss(written)
            applied()
        }
    }

    /** Only a sheet that names one reads the phone's colours, so no other pays for looking them up. */
    private fun tokensFor(written: String) = if (written.contains(SystemTokens.PREFIX)) tokens() else SystemTokens.None

    private class Parsed(val text: String, val tokens: SystemTokens, val css: WidgetCss)
}
