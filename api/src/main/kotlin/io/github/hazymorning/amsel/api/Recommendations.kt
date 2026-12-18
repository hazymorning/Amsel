package io.github.hazymorning.amsel.api

import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.put

/** A row a music service offers, such as a Tidal mix; [provider] is the service's instance id. */
@Serializable
public data class RecommendationRow(
    val provider: String,
    @SerialName("item_id") val itemId: String,
    val name: String,
) {
    val key: String get() = "$provider/$itemId"

    /**
     * What the user has started and not finished: Audiobookshelf's Continue listening, which the server names In
     * progress. See docs/API-NOTES.md, "Music services' rows".
     */
    val inProgress: Boolean
        get() = itemId == ABS_IN_PROGRESS && provider.substringBefore(INSTANCE_SEPARATOR) == AUDIOBOOKSHELF
}

/**
 * The music services' rows, interleaved by the server, without items; one that errs or takes longer than 5 s is left
 * out by the server. The library's rows and the smart playlist plugin's are left out too: Home has options for them.
 */
public suspend fun MaApi.recommendationRows(): List<RecommendationRow> =
    list("music/recommendations", RecommendationRow.serializer())
        .filter { it.provider != LIBRARY_ROWS && it.provider != SMART_PLAYLIST_PROVIDER }

/** `[]` when the service errs or takes longer than the server's 30 s. Folders and genres are left out. */
public suspend fun MaApi.recommendationItems(provider: String, itemId: String): List<MediaItem> =
    list("music/recommendations/items", MediaItem.serializer(), ROW_TIMEOUT) {
        put("provider", provider)
        put("item_id", itemId)
    }.filter { item -> MediaType.entries.any { it.api == item.mediaType } }

/** Refreshed by the server every six hours, so empty for a while after its first start; 2.10 answers `[]`. */
public suspend fun MaApi.latestEpisodes(): List<MediaItem> = recommendationItems(LIBRARY_ROWS, "latest_episodes")

private const val LIBRARY_ROWS = "recommendations"

// Audiobookshelf's own id for its shelf, which the server keeps as the row's.
private const val ABS_IN_PROGRESS = "continue-listening"

// An instance id is its music service's domain, with "--" and eight letters after it where a service can be set up
// more than once.
private const val INSTANCE_SEPARATOR = "--"

// The server's own limit, plus the way there and back.
private val ROW_TIMEOUT = 40.seconds
