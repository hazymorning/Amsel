package io.github.hazymorning.amsel.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
public data class ServerInfo(
    @SerialName("server_id") val serverId: String,
    @SerialName("server_version") val serverVersion: String,
    @SerialName("schema_version") val schemaVersion: Int,
    val name: String? = null,
)

/**
 * Supports 2.10 (schema 65) and 2.11 (99). Gate each feature on its exact number: older servers
 * silently drop arguments they do not know.
 */
public object Schema {
    public const val MIN_SUPPORTED: Int = 65

    public const val FAVORITES_PER_USER: Int = 78

    public const val TYPED_SORT: Int = 86

    /** `album_tracks` takes `limit` and `offset`, and without a limit answers at most 500 items. */
    public const val ALBUM_TRACK_PAGING: Int = 89

    /** `artist_albums`, `artist_tracks` and `top_tracks` page as `album_tracks` does from [ALBUM_TRACK_PAGING]. */
    public const val LISTING_PAGING: Int = 92

    /** `playlist_tracks` and `podcast_episodes` answer one page; before, they stream everything. */
    public const val LONG_LISTING_PAGING: Int = 93

    /** 2.10 answers the `latest_episodes` row with nothing. */
    public const val LATEST_EPISODES: Int = 99

    /**
     * Each queue item counts for the user who added it; before, a queue counted every play for whoever last played or
     * added anything on it.
     */
    public const val ITEM_OWNER: Int = 127

    public fun isSupported(schema: Int): Boolean = schema >= MIN_SUPPORTED
}
