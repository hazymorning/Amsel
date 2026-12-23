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
 * [fallback]: nothing has been played yet, so the library's albums show. [speaker]: whose plays show; null for the
 * whole history. [rows]: Recommendations' items by [RecommendationRow.key].
 */
@Serializable
data class SectionItems(
    val items: List<HomeItem> = emptyList(),
    val fallback: Boolean = false,
    val speaker: String? = null,
    val rows: Map<String, List<HomeItem>> = emptyMap(),
)

interface SectionLoader {
    /** [pinned]: each section's pins, cut to what it shows. [rows]: what Recommendations loads. */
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

fun LibraryItemEntity.toHomeItem() = HomeItem(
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
    covers = albumCovers.orEmpty(),
)

fun MediaItem.toHomeItem() = HomeItem(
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
 * Once finished, an item leaves what lists only what is in progress: Continue listening, and each row whose key is in
 * [inProgressRows].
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

/** A finished item leaves a list of what is in progress. */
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
