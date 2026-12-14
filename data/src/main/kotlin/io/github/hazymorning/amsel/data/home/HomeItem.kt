package io.github.hazymorning.amsel.data.home

import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.MediaItemImage
import io.github.hazymorning.amsel.api.RecommendationRow
import io.github.hazymorning.amsel.data.library.LibraryItemEntity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class HomeItem(
    val uri: String,
    @SerialName("kind") val mediaType: String,
    val name: String,
    val subtitle: String? = null,
    val image: MediaItemImage? = null,
    val favorite: Boolean = false,
    val artistUri: String? = null,
    val durationSec: Int? = null,
    val resumeMs: Long? = null,
    val fullyPlayed: Boolean = false,
    /** An episode's podcast. */
    val parentUri: String? = null,
    /** A smart playlist, whose cover Music Assistant draws as a grid of album covers. */
    val smart: Boolean = false,
    /** A playlist the server fills anew each time it plays. */
    val dynamic: Boolean = false,
    /** For an item without a picture: its fallback covers, from the index or its page. */
    val covers: List<String> = emptyList(),
)

/**
 * [fallback]: nothing has been played yet, so Recently played shows the library's albums ("Your albums").
 * [speaker]: whose plays Played here shows; null when it shows the whole history, as nothing played there.
 * [rows]: Recommendations' items, by [RecommendationRow.key]; it lists nothing in [items].
 */
@Serializable
data class SectionItems(
    val items: List<HomeItem> = emptyList(),
    val fallback: Boolean = false,
    val speaker: String? = null,
    val rows: Map<String, List<HomeItem>> = emptyMap(),
)

interface SectionLoader {
    /**
     * [pinned]: what Pinned loads, each section's pins already cut to what it shows ([HomeLayout.pins]); [rows]: what
     * Recommendations loads ([HomeLayout.rows]).
     */
    suspend fun load(
        option: SectionOption,
        limit: Int,
        pinned: List<String>,
        previous: SectionItems?,
        rows: List<RecommendationRow> = emptyList(),
    ): SectionItems

    /** The rows the music services offer now. */
    suspend fun rows(): List<RecommendationRow>
}

internal fun LibraryItemEntity.toHomeItem() = HomeItem(
    uri = uri,
    mediaType = mediaType,
    name = name,
    subtitle = subtitle,
    image = imageProxyId?.let { MediaItemImage(proxyId = it) },
    favorite = favorite,
    artistUri = artistUri,
    durationSec = durationSec,
    resumeMs = resumeMs,
    fullyPlayed = fullyPlayed == true,
    smart = isSmart,
    dynamic = isDynamic,
    covers = albumCovers?.lines().orEmpty(),
)

internal fun MediaItem.toHomeItem() = HomeItem(
    uri = uri,
    mediaType = mediaType,
    name = name,
    subtitle = subtitle,
    image = cover,
    favorite = favorite == true,
    artistUri = artistUri,
    durationSec = duration?.takeIf { isSpokenWord && it > 0 },
    resumeMs = resumePositionMs,
    fullyPlayed = fullyPlayed == true,
    parentUri = podcast?.uri,
    smart = isSmartPlaylist,
    dynamic = isDynamic,
)

internal data class HomePlace(val uri: String, val positionMs: Long)

internal fun Map<SectionOption, SectionItems>.withPlace(place: HomePlace): Map<SectionOption, SectionItems> {
    val listening = get(SectionOption.ContinueListening) ?: return this
    return this + (SectionOption.ContinueListening to listening.withPlace(place))
}

internal fun SectionItems.withPlace(place: HomePlace): SectionItems {
    if (items.none { it.uri == place.uri && it.resumeMs != place.positionMs }) return this
    return copy(items = items.map { if (it.uri == place.uri) it.copy(resumeMs = place.positionMs) else it })
}
