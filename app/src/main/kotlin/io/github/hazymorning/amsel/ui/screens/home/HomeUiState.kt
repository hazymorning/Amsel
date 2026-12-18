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
import io.github.hazymorning.amsel.data.home.indexKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.model.SpokenWord
import io.github.hazymorning.amsel.ui.model.spoken

internal data class HomeInputs(
    val layout: HomeLayout?,
    val items: Map<SectionOption, SectionItems>?,
    val offline: Boolean,
    /** The kinds the index is syncing for the first time. */
    val firstSyncs: Set<MediaType>,
    val speakers: HomeSpeakers = HomeSpeakers(),
)

// Pinned lists every section's pins: each section takes its own, in its order, so an unpin or a move shows before
// the pins reload. Recommendations holds every section's row, and each section shows its own.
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
        val waitingForIndex = list.isEmpty() && option.indexKind in inputs.firstSyncs
        val waitingForRow = section.row != null && row == null
        // Search is a field and never loads.
        val loading = !inputs.offline && option != SectionOption.Search && !noPins &&
            (cached == null || waitingForIndex || waitingForRow)
        // Edit mode shows every pin, so each can be arranged.
        val shown = if (editing &&
            option == SectionOption.Pinned
        ) {
            list.size
        } else {
            section.layout.shown(list.size, option)
        }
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

// A section of books or episodes, known by its option or by holding nothing else; cards once chosen stay listed.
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
    /** Already cut to what the layout shows. */
    val items: List<MediaUi> = emptyList(),
    /** The option has more than the layout shows: See all. */
    val more: Boolean = false,
    val loading: Boolean = false,
    /** Recently played found nothing, so it shows the library's albums ("Your albums"). */
    val fallback: Boolean = false,
    /** The user's own name for the section; null for the option's. */
    val title: String? = null,
    /** Its heading shows outside edit mode. */
    val titled: Boolean = option != SectionOption.Search,
    /** Played here's speaker, named after the title. */
    val heardOn: SpeakerUi? = null,
    /** The music service's row a Recommendations section shows, whose name is its heading. */
    val row: RecommendationRow? = null,
    /** Lists only what is in progress: a tap on a card resumes, and a shelf or a list adds what is left. */
    val inProgress: Boolean = option == SectionOption.ContinueListening,
    /** Its items are books or episodes, so the How sheet offers cards. */
    val offersCards: Boolean = layout == SectionLayout.Cards,
) {
    val isEmpty: Boolean get() = option != SectionOption.Search && !loading && items.isEmpty()
}

@Immutable
data class HomeUiState(
    /** Empty sections included; see [visible]. */
    val sections: List<SectionUi> = emptyList(),
    val editing: Boolean = false,
    /** Changes the screen only when nothing is cached. */
    val offline: Boolean = false,
    /** Null until the index answers, which is asked only while [showsNothing]. */
    val libraryEmpty: Boolean? = null,
    val spoken: SpokenWord = SpokenWord(),
    /** The rows the music services offer, for the What sheet. */
    val rows: List<RecommendationRow> = emptyList(),
    /** A pull at Home's top is loading every section anew. */
    val refreshing: Boolean = false,
) {
    val visible: List<SectionUi> = if (editing) sections else sections.filterNot { it.isEmpty }

    val showsNothing: Boolean = !editing && visible.isEmpty() && !offline && sections.isNotEmpty()

    val hasContent: Boolean = sections.any { it.items.isNotEmpty() }

    // TalkBack hears "Loading" once for all sections; never while editing, where each section's
    // chips and Add section must stay reachable.
    val loading: Boolean = !editing && visible.isNotEmpty() && visible.all { it.loading }
}
