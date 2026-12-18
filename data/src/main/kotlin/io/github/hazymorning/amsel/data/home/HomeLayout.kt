package io.github.hazymorning.amsel.data.home

import io.github.hazymorning.amsel.api.MaJson
import io.github.hazymorning.amsel.api.RecommendationRow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * A null [title] uses the option's own name, or the [row]'s; a null [titled] leaves the heading to the option
 * ([showsTitle]). [pins]: a Pinned section's own, as uris, newest first; a section of any other option holds none.
 * [row]: a Recommendations section's, as the server named it when chosen; a section of any other option holds none.
 */
@Serializable
data class HomeSection(
    val id: String,
    val option: SectionOption,
    val layout: SectionLayout,
    val title: String? = null,
    val titled: Boolean? = null,
    val pins: List<String> = emptyList(),
    val row: RecommendationRow? = null,
) {
    val showsTitle: Boolean get() = titled ?: (option != SectionOption.Search)

    /** Lists only what is in progress, which an item leaves once finished. */
    val inProgress: Boolean get() = option == SectionOption.ContinueListening || row?.inProgress == true

    /** Lists only books and episodes, whatever it holds, so it can show them as cards. */
    val listsSpokenWord: Boolean
        get() = inProgress || option == SectionOption.NewAudiobooks || option == SectionOption.NewEpisodes
}

/**
 * One server's Home, where a pin is in one section at most. [listeningOffered], [stationsWidened] and [cardsSplit] are
 * false only on a Home stored before Continue listening or all stations were defaults, or before Continue listening's
 * cards were a layout of their own instead of its Big, until it is migrated once.
 */
@Serializable
data class HomeLayout(
    val sections: List<HomeSection> = DEFAULT_SECTIONS,
    val listeningOffered: Boolean = true,
    val stationsWidened: Boolean = true,
    val cardsSplit: Boolean = true,
) {
    fun isPinned(uri: String): Boolean = sections.any { uri in it.pins }

    /** What Pinned loads: [section]'s first [limit] pins, or every section's when null; none shows more. */
    fun pins(limit: Int, section: String? = null): List<String> =
        sections.filter { section == null || it.id == section }.flatMap { it.pins.take(limit) }

    /** What Recommendations loads: [section]'s row, or every section's when null. */
    fun rows(section: String? = null): List<RecommendationRow> =
        sections.filter { section == null || it.id == section }.mapNotNull { it.row }.distinctBy { it.key }

    fun add(): HomeLayout {
        val used = sections.map { it.option }.toSet()
        val option = SUGGESTED.firstOrNull { it !in used } ?: SUGGESTED.first()
        return copy(sections = sections + HomeSection(nextId(), option, SectionLayout.Row))
    }

    fun remove(id: String): HomeLayout = copy(sections = sections.filterNot { it.id == id })

    /** Puts [section] back at [index] as it was, in place of one with its id; a pin put elsewhere since stays there. */
    fun restore(section: HomeSection, index: Int): HomeLayout {
        val others = sections.filterNot { it.id == section.id }
        val back = section.copy(pins = section.pins.filterNot { uri -> others.any { uri in it.pins } })
        return copy(sections = others.toMutableList().apply { add(index.coerceIn(0, size), back) })
    }

    /** The default sections again; those holding pins stay, in place of the default's, as each pin was chosen. */
    fun reset(): HomeLayout {
        val kept = sections.filter { it.pins.isNotEmpty() }
        val taken = kept.map { it.id }.toSet()
        val free = generateSequence(1) { it + 1 }.map { "s$it" }
            .filter { id -> id !in taken && DEFAULT_SECTIONS.none { it.id == id } }
            .iterator()
        val defaults = DEFAULT_SECTIONS.flatMap {
            when {
                it.option == SectionOption.Pinned && kept.isNotEmpty() -> kept
                it.id in taken -> listOf(it.copy(id = free.next()))
                else -> listOf(it)
            }
        }
        return copy(sections = defaults, listeningOffered = true)
    }

    fun move(id: String, index: Int): HomeLayout {
        val from = sections.indexOfFirst { it.id == id }
        if (from < 0) return this
        val to = index.coerceIn(0, sections.lastIndex)
        if (from == to) return this
        val moved = sections.toMutableList().apply { add(to, removeAt(from)) }
        return copy(sections = moved)
    }

    fun moveUp(id: String): HomeLayout = move(id, sections.indexOfFirst { it.id == id } - 1)

    fun moveDown(id: String): HomeLayout = move(id, sections.indexOfFirst { it.id == id } + 1)

    // A new option resets the title and heading, as a name given to the old one would no longer fit, lets go of the
    // pins, and turns cards it may not fill into big covers; the same option again changes nothing.
    fun setOption(id: String, option: SectionOption): HomeLayout = update(id) {
        if (it.option == option) it else it.chosen(option, row = null)
    }

    /** Shows [row] in section [id], as a new option would be. */
    fun setRow(id: String, row: RecommendationRow): HomeLayout = update(id) {
        if (it.row?.key == row.key) it else it.chosen(SectionOption.Recommendations, row)
    }

    fun setTitled(id: String, titled: Boolean): HomeLayout = update(id) { it.copy(titled = titled) }

    fun setTitle(id: String, title: String?): HomeLayout = update(id) { it.copy(title = named(title)) }

    fun setLayout(id: String, layout: SectionLayout): HomeLayout = update(id) { it.copy(layout = layout) }

    /** Pins [uri] first in section [id], out of any other. */
    fun pin(uri: String, id: String): HomeLayout {
        if (sections.none { it.id == id && it.option == SectionOption.Pinned }) return this
        return unpin(uri).update(id) { it.copy(pins = listOf(uri) + it.pins) }
    }

    // A grid after the last section of pins, or at the top without one, so the new pin shows at once.
    fun pinToNew(uri: String, name: String): HomeLayout {
        val section = HomeSection(nextId(), SectionOption.Pinned, SectionLayout.Grid, named(name), pins = listOf(uri))
        val rest = unpin(uri).sections
        val after = rest.indexOfLast { it.option == SectionOption.Pinned } + 1
        return copy(sections = rest.toMutableList().apply { add(after, section) })
    }

    fun unpin(uri: String): HomeLayout = copy(sections = sections.map { it.without(uri) })

    /** Reorders section [id]'s pins in [order] among the places they hold; its other pins keep theirs. */
    fun arrangePins(id: String, order: List<String>): HomeLayout = update(id) { section ->
        val moving = order.distinct().filter { it in section.pins }
        val next = moving.iterator()
        section.copy(pins = section.pins.map { if (it in moving) next.next() else it })
    }

    /** Adds Continue listening at the top of a Home stored before it existed, once; removed, it stays removed. */
    fun offerListening(): HomeLayout {
        if (listeningOffered) return this
        if (sections.any { it.option == SectionOption.ContinueListening }) return copy(listeningOffered = true)
        val section = HomeSection(nextId(), SectionOption.ContinueListening, SectionLayout.Cards)
        return copy(sections = listOf(section) + sections, listeningOffered = true)
    }

    fun encode(): String = MaJson.encodeToString(serializer(), this)

    private fun update(id: String, change: (HomeSection) -> HomeSection) =
        copy(sections = sections.map { if (it.id == id) change(it) else it })

    private fun HomeSection.without(uri: String) = if (uri in pins) copy(pins = pins - uri) else this

    private fun HomeSection.chosen(option: SectionOption, row: RecommendationRow?): HomeSection {
        val next = copy(option = option, row = row, title = null, titled = null, pins = emptyList())
        val fits = layout != SectionLayout.Cards || next.listsSpokenWord
        return if (fits) next else next.copy(layout = SectionLayout.Big)
    }

    private fun nextId(): String {
        val taken = sections.map { it.id }.toSet()
        return generateSequence(1) { it + 1 }.map { "s$it" }.first { it !in taken }
    }

    companion object {
        // Long enough for any heading, short enough to remain one.
        const val MAX_TITLE = 60

        // Sections from older defaults keep their ids, so a Home never changed keeps its snapshots.
        val DEFAULT_SECTIONS = listOf(
            HomeSection("s5", SectionOption.Search, SectionLayout.Row),
            HomeSection("s0", SectionOption.ContinueListening, SectionLayout.Cards, titled = false),
            HomeSection("s1", SectionOption.Pinned, SectionLayout.Grid),
            HomeSection("s2", SectionOption.Everything, SectionLayout.Row),
            HomeSection("s8", SectionOption.YourPlaylists, SectionLayout.List),
            HomeSection("s4", SectionOption.NewAlbums, SectionLayout.Row),
            HomeSection("s6", SectionOption.TopArtists, SectionLayout.Small),
            HomeSection("s3", SectionOption.SmartPlaylists, SectionLayout.Row),
            HomeSection("s7", SectionOption.AllStations, SectionLayout.Small),
        )

        // An earlier default's section, which showed nothing for a library without favourite stations. Left as it
        // came, it is read as all stations.
        private val FAVOURITE_STATIONS_AS_THEY_CAME =
            HomeSection("s7", SectionOption.FavoriteStations, SectionLayout.Small)

        private val SUGGESTED = listOf(
            SectionOption.Everything,
            SectionOption.YourPlaylists,
            SectionOption.FavoriteAlbums,
            SectionOption.TopArtists,
            SectionOption.SmartPlaylists,
            SectionOption.NewAlbums,
            SectionOption.AllStations,
        )

        /**
         * The defaults when nothing is stored or it cannot be read. A section this version does not know (a newer
         * app wrote it, or an older one showed the speakers there) is dropped, not the whole Home.
         */
        fun decode(json: String?): HomeLayout {
            // Text that is not JSON, or JSON of another shape, throws IllegalArgumentException.
            val root = try {
                json?.let { MaJson.parseToJsonElement(it) } as? JsonObject
            } catch (e: IllegalArgumentException) {
                null
            } ?: return HomeLayout()
            val sections = (root["sections"] as? JsonArray)?.mapNotNull { element ->
                try {
                    MaJson.decodeFromJsonElement(HomeSection.serializer(), element)
                } catch (e: IllegalArgumentException) {
                    null
                }
            } ?: return HomeLayout()
            // Before sections held their own pins, every section of pins showed one list: the first now holds it.
            val pinned = (root["pinned"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
            val first = sections.indexOfFirst { it.option == SectionOption.Pinned }
            val held = sections.mapIndexed { i, it -> if (i == first) it.copy(pins = pinned + it.pins) else it }
            val offered = (root["listeningOffered"] as? JsonPrimitive)?.booleanOrNull ?: false
            val widened = (root["stationsWidened"] as? JsonPrimitive)?.booleanOrNull ?: false
            val split = (root["cardsSplit"] as? JsonPrimitive)?.booleanOrNull ?: false
            return HomeLayout(held, offered, widened, split).sanitized()
        }

        private fun named(title: String?) = title?.trim()?.takeIf(String::isNotEmpty)?.take(MAX_TITLE)
    }

    // Favourite stations chosen since the widening stay: the Home that chose them was stored widened, as big covers
    // chosen for Continue listening since the split were. A pin stays in the first section that holds it.
    private fun sanitized(): HomeLayout {
        val seen = HashSet<String>()
        val rowless = { it: HomeSection -> it.option == SectionOption.Recommendations && it.row == null }
        return HomeLayout(
            sections = sections.distinctBy { it.id }.filterNot(rowless).map {
                val earlier = !stationsWidened && it == FAVOURITE_STATIONS_AS_THEY_CAME
                val cards = !cardsSplit && it.option == SectionOption.ContinueListening &&
                    it.layout == SectionLayout.Big
                val pins = if (it.option == SectionOption.Pinned) it.pins.filter(seen::add) else emptyList()
                (if (earlier) it.copy(option = SectionOption.AllStations) else it)
                    .copy(layout = if (cards) SectionLayout.Cards else it.layout, pins = pins)
            },
            listeningOffered = listeningOffered,
        )
    }
}
