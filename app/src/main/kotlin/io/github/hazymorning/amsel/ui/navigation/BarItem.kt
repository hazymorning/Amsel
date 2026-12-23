package io.github.hazymorning.amsel.ui.navigation

import io.github.hazymorning.amsel.R

/**
 * [Speaker] has no tab: it opens Play on. Home always shows, as back navigation ends there; without [Settings] in the
 * bar, Home ends with them.
 */
enum class BarItem(override val id: String, val tab: Tab?) : Arrangeable {
    Home("home", Tab.Home),
    Speaker("speaker", null),
    Search("search", Tab.Search),
    Library("library", Tab.Library),
    Playlists("playlists", Tab.Playlists),
    Albums("albums", Tab.Albums),
    Artists("artists", Tab.Artists),
    Radio("radio", Tab.Radio),
    Audiobooks("audiobooks", Tab.Audiobooks),
    Podcasts("podcasts", Tab.Podcasts),
    Settings("settings", Tab.Settings),
    ;

    override val label: Int get() = tab?.label ?: R.string.speaker

    override val icon: Int get() = tab?.icon ?: R.drawable.ic_speaker

    companion object {
        /** More than five makes each item too narrow to recognise by its icon. */
        const val MAX = 5

        val Default: List<BarItem> = listOf(Home, Speaker, Search, Library, Settings)

        fun arrangement(tokens: List<String>?): OrderedToggles<BarItem> {
            val defaults = OrderedToggles(Default + (entries - Default.toSet()), Default.toSet())
            val stored = OrderedToggles.of(tokens, entries, defaults)
            val known = tokens?.map { it.removePrefix(OrderedToggles.HIDDEN) }
            val order = if (known == null || Home.id in known) stored.order else listOf(Home) + (stored.order - Home)
            val shown = stored.shown + Home
            // Bars stored before Settings could be in the bar get it at the end, if fewer than MAX are shown.
            val settingsNew = known != null && Settings.id !in known && shown.size < MAX
            return OrderedToggles(order, if (settingsNew) shown + Settings else shown)
        }

        fun of(tokens: List<String>?): List<BarItem> = arrangement(tokens).visible
    }
}
