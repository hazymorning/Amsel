package io.github.hazymorning.amsel.ui.model

import androidx.compose.runtime.Immutable

/** A song keeps its [TrackUi], so its ⋮ still offers its album and artist. */
@Immutable
sealed interface FoundItem {
    val key: String

    data class Song(val track: TrackUi) : FoundItem {
        override val key: String get() = track.key
    }

    data class Other(val item: MediaUi) : FoundItem {
        override val key: String get() = item.key
    }
}
