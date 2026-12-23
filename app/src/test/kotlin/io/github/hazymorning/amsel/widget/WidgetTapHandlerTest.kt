package io.github.hazymorning.amsel.widget

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.hazymorning.amsel.playback.R as PlaybackR
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WidgetTapHandlerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private object NotOffered : WidgetTransport {
        override fun wake() = Unit

        override suspend fun play() = Unit

        override suspend fun pause() = throw CommandNotOfferedException()

        override suspend fun next() = throw CommandNotOfferedException()

        override suspend fun previous() = throw CommandNotOfferedException()

        override suspend fun play(item: WidgetItem) = throw CommandNotOfferedException()
    }

    private suspend fun said(connected: Boolean): List<String> {
        val said = mutableListOf<String>()
        val source = FakeWidgetSource().also { it.connected = connected }
        val handler = WidgetTapHandler(context, StateButtonHandler(NoWidgetActions) { 0L }, source)
        handler.tap(WidgetSlot(WidgetButton.Next), NotOffered, shownPlaying = true, shown = { null }) { said += it }
        return said
    }

    @Test fun aTapThatNeverReachedTheServerSaysSo() = runTest {
        assertEquals(listOf(context.getString(PlaybackR.string.error_not_connected)), said(connected = false))
    }

    @Test fun aCommandTheSpeakerTakesNotNowSaysNothing() = runTest {
        assertEquals(emptyList<String>(), said(connected = true))
    }
}
