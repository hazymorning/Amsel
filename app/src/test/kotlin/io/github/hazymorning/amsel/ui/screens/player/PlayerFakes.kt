package io.github.hazymorning.amsel.ui.screens.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import io.github.hazymorning.amsel.ui.AppSheet
import io.github.hazymorning.amsel.ui.model.NowPlayingUi
import io.github.hazymorning.amsel.ui.model.PlayOnUiState
import io.github.hazymorning.amsel.ui.model.PlayerControl
import io.github.hazymorning.amsel.ui.model.QueueItemUi
import io.github.hazymorning.amsel.ui.model.SpeakerUi

@Composable
fun TestNowPlaying(
    state: NowPlayingUi,
    sleepLeft: String? = null,
    onControl: (PlayerControl) -> Unit = {},
    onClose: () -> Unit = {},
    onUpNext: () -> Unit = {},
    openSheet: (AppSheet) -> Unit = {},
) = NowPlayingScreen(
    state,
    sleepLeft,
    onControl,
    onClose,
    onMore = {},
    onArtist = {},
    onLike = {},
    onBookmark = {},
    onUpNext,
    openSheet,
)

@Composable
internal fun TestUpNext(
    state: UpNextUiState,
    onPlay: (String) -> Unit = {},
    onMove: (String, Int) -> Unit = { _, _ -> },
    onRemove: (String) -> Unit = {},
    onMore: (QueueItemUi) -> Unit = {},
) = UpNextScreen(
    state,
    onClose = {},
    onPlay,
    onMove,
    onRemove,
    onMore,
    onRetry = {},
    onLoadEarlier = {},
    onLoadLater = {},
    listScroll = object : NestedScrollConnection {},
)

@Composable
internal fun TestPlayOn(
    state: PlayOnUiState,
    question: PlayOnQuestion? = null,
    startGrouping: Boolean = false,
    onSelect: (SpeakerUi) -> Unit = {},
    onGroup: (String, List<String>, List<String>) -> Unit = { _, _, _ -> },
    onUngroup: () -> Unit = {},
    onFromAway: (Boolean) -> Unit = {},
) = PlayOnSheetContent(
    state,
    question,
    startGrouping,
    onSelect,
    onGroup,
    onUngroup,
    onMove = {},
    onSwitch = {},
    onFromAway,
    onBack = {},
)
