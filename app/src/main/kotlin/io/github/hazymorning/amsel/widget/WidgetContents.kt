package io.github.hazymorning.amsel.widget

import io.github.hazymorning.amsel.widget.WidgetStore.Companion.AMSELS
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

/** What the widgets show by speaker, under [AMSELS] for the one Amsel plays on. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class WidgetContents(private val store: WidgetStore, private val source: WidgetSource) {
    private val _shown = MutableStateFlow<Map<String, WidgetContent>?>(null)
    val shown: StateFlow<Map<String, WidgetContent>?> = _shown.asStateFlow()

    /** Shown until the content it belongs to changes. */
    private val failure = MutableStateFlow<Pair<WidgetContent, String>?>(null)

    private val tapped = MutableStateFlow<Pair<String, Boolean>?>(null)

    fun follow(speakers: Flow<Set<String>>): Flow<Map<String, WidgetContent>> = speakers
        .flatMapLatest(::known)
        .combine(failure) { contents, failure ->
            contents.mapValues { (_, content) ->
                if (content == failure?.first) content.copy(failure = failure.second) else content
            }
        }
        .map { steadyClocks(it, shown.value) }
        .distinctUntilChanged()

    /** What is not known yet stays as last shown, so a fresh process does not flash "Quiet" while music plays. */
    private fun known(speakers: Set<String>): Flow<Map<String, WidgetContent>> {
        val contents = listOf(source.content.map { AMSELS to it }) +
            speakers.map { id -> source.contentOf(id).map { id to it } }
        return combine(contents) { it.toList() }.combine(tapped) { all, tapped ->
            val last = if (all.all { it.second != null }) emptyMap() else last()
            all.associate { (speaker, content) ->
                speaker to (content ?: last[speaker].expecting(tapped?.takeIf { it.first == speaker }?.second))
            }
        }
    }

    private fun WidgetContent?.expecting(playing: Boolean?): WidgetContent {
        val still = this?.withoutFailure() ?: return WidgetContent()
        return if (playing == null) still else still.copy(playing = playing)
    }

    fun of(speaker: String?): Flow<WidgetContent> =
        (if (speaker == null) source.content else source.contentOf(speaker)).map { content ->
            content ?: last()[speaker ?: AMSELS]?.withoutFailure() ?: WidgetContent()
        }

    suspend fun last(): Map<String, WidgetContent> =
        shown.value ?: store.contents().mapValues { (_, content) -> content.atRest() }

    fun expect(speaker: String, playing: Boolean) {
        tapped.value = speaker to playing
    }

    fun fail(text: String, whose: (Map<String, WidgetContent>) -> WidgetContent?) {
        val content = shown.value?.let(whose) ?: return
        failure.value = content.withoutFailure() to text
    }

    fun show(contents: Map<String, WidgetContent>) {
        _shown.value = contents
    }

    suspend fun keep(contents: Map<String, WidgetContent>) =
        store.setContents(contents.mapValues { (_, content) -> content.withoutFailure() })

    suspend fun forget() {
        tapped.value = null
        store.forgetContents()
    }

    private fun WidgetContent.withoutFailure() = copy(failure = null)
}
