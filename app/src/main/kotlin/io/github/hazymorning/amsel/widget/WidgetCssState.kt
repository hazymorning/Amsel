package io.github.hazymorning.amsel.widget

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

internal class WidgetCssState(
    private val store: WidgetStore,
    private val scope: CoroutineScope,
    private val tokens: () -> SystemTokens,
    private val applied: () -> Unit,
) {
    private val text = MutableStateFlow<String?>(null)

    @Volatile private var parsed: Parsed? = null
    private var writing: Job? = null

    val texts: Flow<String> = flow {
        text()
        emitAll(text.filterNotNull())
    }

    suspend fun text(): String {
        text.value?.let { return it }
        val read = store.css()
        text.compareAndSet(null, read)
        return text.value ?: read
    }

    suspend fun current(): WidgetCss {
        val written = text()
        val now = tokensFor(written)
        parsed?.takeIf { it.text == written && it.tokens == now }?.let { return it.css }
        return WidgetCss.parse(written, now).also { parsed = Parsed(written, now, it) }
    }

    fun parse(written: String): WidgetCss = WidgetCss.parse(written, tokensFor(written))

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

    /** No other sheet pays for looking up the phone's colours. */
    private fun tokensFor(written: String) = if (written.contains(SystemTokens.PREFIX)) tokens() else SystemTokens.None

    private class Parsed(val text: String, val tokens: SystemTokens, val css: WidgetCss)
}
