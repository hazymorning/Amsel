package io.github.hazymorning.amsel.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.navigation.Navigator

@Immutable
data class FollowSpeaker(val id: String, val name: String)

@Composable
fun FollowScreen(
    on: Boolean,
    speakers: List<FollowSpeaker>,
    skipped: Set<String>,
    onFollowChange: (Boolean) -> Unit,
    onSkippedChange: (Set<String>) -> Unit,
    onBack: () -> Unit,
) {
    val title = stringResource(R.string.settings_follow)
    val detail = stringResource(R.string.settings_follow_detail)
    val stays = stringResource(R.string.follow_last_stays)
    val followed = speakers.count { it.id !in skipped }
    SettingsPage(title, onBack, stringResource(R.string.follow_intro)) {
        SettingsBlock { row { shape -> ToggleRow(title, on, shape, detail = detail, onChange = onFollowChange) } }
        if (on && speakers.isNotEmpty()) {
            SettingsGroup(stringResource(R.string.speakers), above = BetweenGroups) {
                speakers.forEach { speaker ->
                    val follows = speaker.id !in skipped
                    row { shape ->
                        ToggleRow(speaker.name, follows, shape, held = stays.takeIf { follows && followed == 1 }) {
                            onSkippedChange(if (it) skipped - speaker.id else skipped + speaker.id)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun followLine(on: Boolean, speakers: List<FollowSpeaker>, skipped: Set<String>): String {
    val followed = speakers.filter { it.id !in skipped }
    return when {
        !on -> stringResource(R.string.off)

        // No speaker known yet, or the followed ones have gone and only skipped ones remain: still on.
        followed.isEmpty() -> stringResource(R.string.on)

        followed.size == speakers.size -> stringResource(R.string.follow_all)

        else -> followed.joinToString(", ") { it.name }
    }
}

/** Grouped speakers are listed too: following may pick a speaker that plays along in a group. */
@Composable
internal fun rememberFollowSpeakers(): List<FollowSpeaker> {
    val graph = LocalContext.current.graph
    val players by graph.data.speakers.players.collectAsStateWithLifecycle()
    val phoneId by graph.playbackGraph.phone.playerId.collectAsStateWithLifecycle()
    return remember(players, phoneId) {
        players.values
            .filter { it.playerId != phoneId && it.copy(syncedTo = null, activeGroup = null).isShownSpeaker(phoneId) }
            .sortedBy { it.shownName.lowercase() }
            .map { FollowSpeaker(it.playerId, it.shownName) }
    }
}

@Composable
fun FollowRoute(navigator: Navigator) {
    val graph = LocalContext.current.graph
    val prefs by graph.data.prefs.prefs.collectAsStateWithLifecycle()
    FollowScreen(
        on = prefs?.followPlaying ?: false,
        speakers = rememberFollowSpeakers(),
        skipped = prefs?.followSkipped.orEmpty(),
        onFollowChange = { graph.saveSetting { setFollowPlaying(it) } },
        onSkippedChange = { graph.saveSetting { setFollowSkipped(it) } },
        onBack = navigator::back,
    )
}
