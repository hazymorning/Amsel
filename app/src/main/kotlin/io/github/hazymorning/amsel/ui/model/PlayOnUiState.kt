package io.github.hazymorning.amsel.ui.model

import androidx.compose.runtime.Immutable

/**
 * [choices] can play in step with [leader], its [members] first; [grouped] is whether any speaker leads a group.
 * [known] is false until the server has listed its speakers. [away] from home there is This phone alone.
 */
@Immutable
data class PlayOnUiState(
    val speakers: List<SpeakerUi> = emptyList(),
    val currentId: String? = null,
    val leader: SpeakerUi? = null,
    val choices: List<SpeakerUi> = emptyList(),
    val members: Set<String> = emptySet(),
    val grouped: Boolean = false,
    val known: Boolean = true,
    val away: Boolean = false,
)
