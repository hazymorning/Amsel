package io.github.hazymorning.amsel.widget

import android.util.SizeF
import android.widget.RemoteViews
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.hazymorning.amsel.ui.WhileShown
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class WidgetSpeaker(val id: String, val name: String)

@Immutable
data class WidgetSetupUiState(
    val setup: WidgetSetup = WidgetSetup(),
    val content: WidgetContent = WidgetContent(),
    val picture: RemoteViews? = null,
    val size: SizeF,
    val fits: Int = 0,
    val standing: Set<Int> = emptySet(),
    val speakers: List<WidgetSpeaker> = emptyList(),
    val volumeLimit: Int = 0,
)

/** The places of [remove] and [reorder] are those in the setup, not among the rows shown. */
interface WidgetSetupActions {
    fun remove(place: Int)

    fun reorder(places: List<Int>)

    fun showWords(on: Boolean)

    fun moveWords(position: WidgetWordsPosition)
}

@OptIn(ExperimentalCoroutinesApi::class)
class WidgetSetupViewModel(
    private val widgetId: Int,
    private val widgets: WidgetController,
    speakers: Flow<List<WidgetSpeaker>>,
    volumeLimit: Flow<Int>,
) : ViewModel(),
    WidgetSetupActions {
    private val setup = MutableStateFlow<WidgetSetup?>(null)
    private val size = widgets.placed.size(widgetId)
    private val kind = widgets.placed.kindOf(widgetId)

    private val content: Flow<WidgetContent> = setup.filterNotNull()
        .map { it.speaker }
        .distinctUntilChanged()
        .flatMapLatest { widgets.contents.of(it) }
        .onStart { emit(WidgetContent()) }

    private val picture: Flow<RemoteViews?> = combine(setup.filterNotNull(), content, ::Pair)
        .mapLatest<Pair<WidgetSetup, WidgetContent>, RemoteViews?> { (setup, content) ->
            widgets.picture(widgetId, setup, content, size)
        }
        .onStart { emit(null) }

    val state: StateFlow<WidgetSetupUiState> =
        combine(setup.filterNotNull(), content, picture, speakers, volumeLimit) {
                setup,
                content,
                picture,
                rooms,
                limit,
            ->
            val fits = widgets.views.fit(size.width, size.height, kind, setup).buttons
            val standing = standing(setup.slots.indices.toList(), fits) { setup.slots[it].button }.toSet()
            WidgetSetupUiState(setup, content, picture, size, fits, standing, rooms, limit)
        }.stateIn(viewModelScope, WhileShown, WidgetSetupUiState(size = size))

    init {
        viewModelScope.launch { setup.value = widgets.placed.setup(widgetId) }
    }

    fun style(style: WidgetStyle) = change { it.copy(style = style) }

    fun speaker(id: String?) = change { it.copy(speaker = id) }

    fun cells(cells: WidgetCells) = change { it.copy(cells = cells) }

    override fun showWords(on: Boolean) = change { if (!on && it.slots.isEmpty()) it else it.copy(showsWords = on) }

    override fun moveWords(position: WidgetWordsPosition) = change { it.copy(words = position) }

    fun choose(index: Int, button: WidgetButton) = put(index, WidgetSlot(button))

    fun pick(index: Int, item: WidgetItem) = put(index, WidgetSlot(WidgetButton.PlayItem, item))

    override fun remove(place: Int) = change { setup ->
        val last = !setup.showsWords && setup.slots.size == 1
        if (last) setup else setup.copy(slots = setup.slots.filterIndexed { i, _ -> i != place })
    }

    override fun reorder(places: List<Int>) = change { setup ->
        if (places.sorted() != setup.slots.indices.toList()) setup else setup.copy(slots = places.map(setup.slots::get))
    }

    private fun put(index: Int, slot: WidgetSlot) = change { setup ->
        val slots = setup.slots.toMutableList()
        if (index < slots.size) {
            slots[index] = slot
        } else if (slots.size < MAX_BUTTONS) {
            slots += slot
        }
        setup.copy(slots = slots)
    }

    private fun change(block: (WidgetSetup) -> WidgetSetup) = setup.update { it?.let(block) }

    fun done(then: () -> Unit) {
        val chosen = setup.value ?: return then()
        viewModelScope.launch {
            widgets.setUp(widgetId, chosen)
            then()
        }
    }
}
