package io.github.hazymorning.amsel.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SleepTimerStateTest {
    private val now = 1_000_000L

    @Test fun aTimerGoesOnElsewhereWithTheTimeItHadLeft() {
        val half = SleepTimerState(SleepMode.Minutes(30), endsAtMs = now + 900_000)
        assertEquals(SleepMode.Minutes(30) to 900, half.carried(now))
        val chapter = SleepTimerState(SleepMode.EndOfItem, endsAtMs = now + 61_000)
        assertEquals(SleepMode.EndOfItem to 61, chapter.carried(now))
    }

    @Test fun oneSetElsewhereGoesOnForItsMinutesLeft() {
        assertEquals(SleepMode.Minutes(2) to 61, SleepTimerState(null, endsAtMs = now + 61_000).carried(now))
    }

    @Test fun theEndOfAChapterStillWaitsAndOneRunOutStaysBehind() {
        assertEquals(SleepMode.EndOfItem to null, SleepTimerState(SleepMode.EndOfItem, endsAtMs = null).carried(now))
        assertNull(SleepTimerState(SleepMode.Minutes(10), endsAtMs = now).carried(now))
        assertNull(SleepTimerState(null, endsAtMs = null).carried(now))
    }
}
