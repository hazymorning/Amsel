package io.github.hazymorning.amsel.data.home

import io.github.hazymorning.amsel.api.MediaItem
import io.github.hazymorning.amsel.api.MediaItemImage
import io.github.hazymorning.amsel.api.RecommendationRow
import io.github.hazymorning.amsel.data.library.LibraryItemEntity
import io.github.hazymorning.amsel.data.library.ProgressUpdate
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

/**
 * [update] wherever its item is listed. Once finished, the item leaves what lists only what is in progress: Continue
 * listening, and each row whose key is in [inProgressRows].
 */
internal fun Map<SectionOption, SectionItems>.withProgress(
    update: ProgressUpdate,
    inProgressRows: Set<String>,
): Map<SectionOption, SectionItems> {
    val next = mapValues { (option, held) ->
        held.withProgress(update, option == SectionOption.ContinueListening, inProgressRows)
    }
    return if (next.all { (option, held) -> held === getValue(option) }) this else next
}

/** [inProgress]: [SectionItems.items] holds only what is in progress, as Continue listening does. */
internal fun SectionItems.withProgress(
    update: ProgressUpdate,
    inProgress: Boolean,
    inProgressRows: Set<String>,
): SectionItems {
    val shown = items.withProgress(update, inProgress)
    val listed = rows.mapValues { (key, row) -> row.withProgress(update, key in inProgressRows) }
    if (shown === items && listed.all { (key, row) -> row === rows.getValue(key) }) return this
    return copy(items = shown, rows = listed)
}

/** [update] on its item, which leaves once finished where [inProgress]: the list holds only what is in progress. */
fun List<HomeItem>.withProgress(update: ProgressUpdate, inProgress: Boolean): List<HomeItem> {
    val changes = any {
        it.uri == update.uri && (it.resumeMs != update.positionMs || it.fullyPlayed != update.fullyPlayed)
    }
    return when {
        !changes -> this

        update.fullyPlayed && inProgress -> filterNot { it.uri == update.uri }

        else -> map {
            if (it.uri == update.uri) it.copy(resumeMs = update.positionMs, fullyPlayed = update.fullyPlayed) else it
        }
    }
}
