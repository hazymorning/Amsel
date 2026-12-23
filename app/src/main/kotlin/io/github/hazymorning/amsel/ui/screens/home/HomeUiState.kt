package io.github.hazymorning.amsel.ui.screens.home

import androidx.compose.runtime.Immutable
import io.github.hazymorning.amsel.api.MediaType
import io.github.hazymorning.amsel.api.RecommendationRow
import io.github.hazymorning.amsel.data.home.HomeItem
import io.github.hazymorning.amsel.data.home.HomeLayout
import io.github.hazymorning.amsel.data.home.HomeSection
import io.github.hazymorning.amsel.data.home.SectionItems
import io.github.hazymorning.amsel.data.home.SectionLayout
import io.github.hazymorning.amsel.data.home.SectionOption
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.model.SpokenWord
import io.github.hazymorning.amsel.ui.model.spoken

internal data class HomeInputs(
    val layout: HomeLayout?,
    val items: Map<SectionOption, SectionItems>?,
    val offline: Boolean,
    val firstSyncs: Set<MediaType>,
    val speakers: HomeSpeakers = HomeSpeakers(),
)

// Pinned lists every section's pins: each section takes its own, so an unpin or a move shows before the pins reload.
// Recommendations holds every section's row.
internal fun homeState(inputs: HomeInputs, editing: Boolean, media: (HomeItem) -> MediaUi): HomeUiState {
    val layout = inputs.layout ?: HomeLayout()
    val sections = layout.sections.map { section ->
        val option = section.option
        val cached = inputs.items?.get(option)
        val row = section.row?.let { cached?.rows?.get(it.key) }
        val list = when {
            row != null -> row
            option == SectionOption.Pinned -> cached?.items.orEmpty().pinnedIn(section)
            else -> cached?.items.orEmpty()
        }
        val noPins = option == SectionOption.Pinned && section.pins.isEmpty()
        val waitingForIndex = list.isEmpty() && option.indexed in inputs.firstSyncs
        val waitingForRow = section.row != null && row == null
        val loading = !inputs.offline && option != SectionOption.Search && !noPins &&
            (cached == null || waitingForIndex || waitingForRow)
        val everyPin = editing && option == SectionOption.Pinned
        val shown = if (everyPin) list.size else section.layout.shown(list.size, option)
        val items = list.take(shown).map(media)
        SectionUi(
            id = section.id,
            option = option,
            layout = section.layout,
            items = items,
            more = list.size > shown,
            loading = loading,
            fallback = cached?.fallback == true,
            title = section.title,
            titled = section.showsTitle,
            heardOn = cached?.speaker?.let(inputs.speakers::named),
            row = section.row,
            inProgress = section.inProgress,
            offersCards = offersCards(section, items),
        )
    }
    return HomeUiState(
        sections = sections,
        editing = editing,
        offline = inputs.offline,
    )
}

// A section of books or episodes; cards once chosen stay listed.
private fun offersCards(section: HomeSection, items: List<MediaUi>): Boolean =
    section.layout == SectionLayout.Cards || section.listsSpokenWord ||
        (items.isNotEmpty() && items.all { it.kind.spoken })

private fun List<HomeItem>.pinnedIn(section: HomeSection): List<HomeItem> {
    val order = section.pins.withIndex().associate { it.value to it.index }
    return filter { it.uri in order }.sortedBy { order[it.uri] }
}

@Immutable
data class SectionUi(
    val id: String,
    val option: SectionOption,
    val layout: SectionLayout,
    val items: List<MediaUi> = emptyList(),
    val more: Boolean = false,
    val loading: Boolean = false,
    val fallback: Boolean = false,
    val title: String? = null,
    val titled: Boolean = option != SectionOption.Search,
    val heardOn: SpeakerUi? = null,
    val row: RecommendationRow? = null,
    val inProgress: Boolean = option == SectionOption.ContinueListening,
    val offersCards: Boolean = layout == SectionLayout.Cards,
) {
    val isEmpty: Boolean get() = option != SectionOption.Search && !loading && items.isEmpty()
}

@Immutable
data class HomeUiState(
    val sections: List<SectionUi> = emptyList(),
    val editing: Boolean = false,
    val offline: Boolean = false,
    val libraryEmpty: Boolean? = null,
    val spoken: SpokenWord = SpokenWord(),
    val rows: List<RecommendationRow> = emptyList(),
    val refreshing: Boolean = false,
) {
    val visible: List<SectionUi> = if (editing) sections else sections.filterNot { it.isEmpty }

    val showsNothing: Boolean = !editing && visible.isEmpty() && !offline && sections.isNotEmpty()

    val hasContent: Boolean = sections.any { it.items.isNotEmpty() }

    // TalkBack hears "Loading" once for all sections; never while editing, where the chips must stay reachable.
    val loading: Boolean = !editing && visible.isNotEmpty() && visible.all { it.loading }
}
