package io.github.hazymorning.amsel.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SleepTimerStateTest {
    private val now = 1_000_000L

    @Test fun aTimerGoesOnElsewhereWithTheTimeItHadLeft() {
        val half = SleepTimerState(SleepMode.Minutes(30), endsAtMs = now + 900_000)
        assertEquals(SleepMode.Minutes(30) to 900, half.remaining(now))
        val chapter = SleepTimerState(SleepMode.EndOfItem, endsAtMs = now + 61_000)
        assertEquals(SleepMode.EndOfItem to 61, chapter.remaining(now))
    }

    @Test fun oneSetElsewhereGoesOnForItsMinutesLeft() {
        assertEquals(SleepMode.Minutes(2) to 61, SleepTimerState(null, endsAtMs = now + 61_000).remaining(now))
    }

    @Test fun theEndOfAChapterStillWaitsAndOneRunOutStaysBehind() {
        assertEquals(SleepMode.EndOfItem to null, SleepTimerState(SleepMode.EndOfItem, endsAtMs = null).remaining(now))
        assertNull(SleepTimerState(SleepMode.Minutes(10), endsAtMs = now).remaining(now))
        assertNull(SleepTimerState(null, endsAtMs = null).remaining(now))
    }
}
