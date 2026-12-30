package io.github.hazymorning.amsel.ui.screens.player

import androidx.compose.runtime.Composable
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.ActionTarget
import io.github.hazymorning.amsel.app.MemberVolume
import io.github.hazymorning.amsel.app.SleepMode
import io.github.hazymorning.amsel.app.SleepTimerState
import io.github.hazymorning.amsel.data.ServerExtras
import io.github.hazymorning.amsel.sample.PlayerSample
import io.github.hazymorning.amsel.testing.ScreenshotTest
import io.github.hazymorning.amsel.testing.ShotVariant.Dark
import io.github.hazymorning.amsel.testing.ShotVariant.LargeFont
import io.github.hazymorning.amsel.testing.ShotVariant.Light
import io.github.hazymorning.amsel.ui.components.label
import io.github.hazymorning.amsel.ui.model.PlayOnUiState
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.model.mediaActions
import io.github.hazymorning.amsel.ui.model.trackActions
import io.github.hazymorning.amsel.ui.theme.AmselSheet
import org.junit.Test

class PlayerShots : ScreenshotTest() {
    @Test fun nowPlaying() = snap("now_playing", listOf(Light, Dark)) { TestNowPlaying(PlayerSample.nowPlaying) }

    @Test fun nowPlayingBook() = snap("now_playing_book", listOf(Light, LargeFont)) {
        TestNowPlaying(PlayerSample.book)
    }

    @Test fun nowPlayingTurned() = snap("now_playing_turned", qualifiers = "w891dp-h411dp") {
        TestNowPlaying(PlayerSample.nowPlaying)
    }

    @Test fun upNext() = snap("up_next") { TestUpNext(UpNextUiState(PlayerSample.upNext, firstEditable = 2)) }

    @Test fun playOn() = snapScreen("play_on") {
        OverNowPlaying { TestPlayOn(PlayOnUiState(PlayerSample.speakers, "kitchen", kitchen, alongside)) }
    }

    @Test fun playOnAwayFromHome() = snapScreen("play_on_away", listOf(Light, Dark)) {
        OverNowPlaying { TestPlayOn(PlayOnUiState(listOf(phone), "phone", away = true)) }
    }

    @Test fun volumeOfAGroup() = snapScreen("volume_group") {
        OverNowPlaying {
            VolumeSheetContent(
                "Kitchen +2",
                level = 40,
                members = listOf(
                    MemberVolume("kitchen", "Kitchen", 40),
                    MemberVolume("bedroom", "Bedroom", 25),
                    MemberVolume("living", "Living room", 70),
                ),
                limit = 0,
                onLevel = {},
                onMember = { _, _ -> },
            )
        }
    }

    @Test fun playOnAsks() = snapScreen("play_on_question", listOf(Light, LargeFont)) {
        val speakers = PlayerSample.speakers
        val question = PlayOnQuestion(speakers.first { it.isPlaying }, "Moby-Dick", speakers.first { it.isPhone })
        OverNowPlaying { TestPlayOn(PlayOnUiState(speakers, currentId = "phone"), question) }
    }

    // With a DJ on the server: the DJ is the third of the speaker's rows, before the song's own.
    @Test fun itemActionsNowPlaying() = snapScreen("item_actions_now_playing") {
        val target = PlayerSample.nowPlaying.moreTarget(yours = true) as ActionTarget.Track
        OverNowPlaying {
            ItemActionsSheetContent(trackActions(target.track, target.context, extras, dj = true), onAction = {})
        }
    }

    @Test fun itemActionsBookTurned() = snapScreen("item_actions_book_turned", qualifiers = "w891dp-h411dp") {
        val book = PlayerSample.book.copy(downloadable = true)
        val target = book.moreTarget(yours = true) as ActionTarget.Media
        TestNowPlaying(book)
        AmselSheet(onDismiss = {}) {
            ItemActionsSheetContent(mediaActions(target.item, context = target.context), onAction = {})
        }
    }

    @Test fun sleepTimerInGerman() = snapScreen("sleep_timer_german", qualifiers = "de") {
        TestNowPlaying(PlayerSample.book.copy(speaker = phone))
        AmselSheet(onDismiss = {}) {
            SleepSheetContent(
                phone.label(),
                SleepTimerState(SleepMode.EndOfItem, endsAtMs = null),
                R.string.sleep_end_of_chapter,
                onSet = {},
                onOff = {},
            )
        }
    }
}

private val extras = ServerExtras(mix = true, similarSongs = true)

private val phone = PlayerSample.speakers.first { it.isPhone }

private val kitchen = PlayerSample.speakers.first { it.id == "kitchen" }

private val alongside =
    listOf(SpeakerUi("bedroom", "Bedroom"), SpeakerUi("living", "Living room"), SpeakerUi("phone", "", isPhone = true))

@Composable
private fun OverNowPlaying(content: @Composable () -> Unit) {
    TestNowPlaying(PlayerSample.nowPlaying)
    AmselSheet(onDismiss = {}) { content() }
}
