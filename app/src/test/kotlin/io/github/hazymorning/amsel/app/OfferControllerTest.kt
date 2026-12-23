package io.github.hazymorning.amsel.app

import io.github.hazymorning.amsel.data.HINTS_ALL
import io.github.hazymorning.amsel.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class OfferControllerTest {
    private val prefs = MutableStateFlow<Prefs?>(Prefs())
    private val inFront = MutableStateFlow(true)
    private val offers = OfferController(prefs, inFront, ::setPasses, CoroutineScope(Dispatchers.Unconfined))
    private val taken = mutableListOf<String>()

    private fun setPasses(kind: HintKind, passes: Int) =
        prefs.update { it?.copy(hintPasses = it.hintPasses + (kind.key to passes)) }

    private fun offer(key: String) = Offer(title = key, button = 0, tapped = key, take = { taken += key })

    @Test fun anOfferShowsUntilTakenAndRunsOnce() {
        val station = offer("radio/1")
        offers.offer(station)
        assertSame(station, offers.shown.value)

        offers.take(station)
        offers.take(station)
        assertNull(offers.shown.value)
        assertEquals(listOf("radio/1"), taken)
    }

    @Test fun aSecondTapOnTheSameThingTakesIt() {
        offers.offer(offer("radio/1"))
        offers.offer(offer("radio/1"))
        assertNull(offers.shown.value)
        assertEquals(listOf("radio/1"), taken)
    }

    @Test fun aHintAskedForAgainShowsAnewAndIsNeverTakenUnasked() {
        val first = Offer(title = "Blue Hour", button = 0, hint = HintKind.Headphones, take = { taken += "first" })
        val again = Offer(title = "Blue Hour", button = 0, hint = HintKind.Headphones, take = { taken += "again" })
        offers.offer(first)
        offers.offer(again)
        assertSame(again, offers.shown.value)
        assertEquals(emptyList<String>(), taken)
    }

    @Test fun aHintPassedUpThreeTimesInARowIsNotOfferedAgainAndOneTakenStartsOver() {
        fun hint() = Offer(title = "Blue Hour", button = 0, hint = HintKind.Headphones, take = { taken += "here" })

        repeat(2) { offers.dismiss(hint().also(offers::offer)) }
        offers.offer(hint())
        offers.take(checkNotNull(offers.shown.value))
        assertEquals(0, prefs.value?.hintPasses?.get("headphones"))

        repeat(3) { offers.dismiss(hint().also(offers::offer)) }
        offers.offer(hint())
        assertNull(offers.shown.value)
        assertEquals(listOf("here"), taken)
    }

    @Test fun aKindTurnedOffInSettingsIsNeverOfferedAndAllOffTurnsEveryOneOff() {
        prefs.value = Prefs(hintsOff = setOf("headphones"))
        fun hint(kind: HintKind) = Offer(title = kind.key, button = 0, hint = kind, take = {})
        assertEquals(false, offers.offer(hint(HintKind.Headphones)))
        assertEquals(true, offers.offer(hint(HintKind.Ended)))
        prefs.value = Prefs(hintsOff = setOf("headphones", HINTS_ALL))
        assertEquals(false, offers.offer(hint(HintKind.Sleep)))
        // An offer that answers a tap has no hint kind and always shows.
        assertEquals(true, offers.offer(offer("radio/1")))
    }

    @Test fun nothingIsOfferedWhileTheAppIsAwayAndWhatShowedGoesWhenItLeaves() {
        inFront.value = false
        offers.offer(offer("radio/1"))
        assertNull(offers.shown.value)

        inFront.value = true
        offers.offer(offer("radio/1"))
        assertEquals("radio/1", offers.shown.value?.tapped)
        inFront.value = false
        assertNull(offers.shown.value)
        assertEquals(emptyList<String>(), taken)
    }

    @Test fun anotherOfferTakesThePlaceOfTheLastAndADismissedOneDoesNothing() {
        val first = offer("radio/1")
        val second = offer("episode/2")
        offers.offer(first)
        offers.offer(second)
        assertSame(second, offers.shown.value)

        offers.dismiss(first)
        assertSame(second, offers.shown.value)
        offers.dismiss(second)
        assertNull(offers.shown.value)
        assertEquals(emptyList<String>(), taken)
    }
}
