package io.github.hazymorning.amsel.ui.screens.settings

import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import io.github.hazymorning.amsel.data.Prefs
import io.github.hazymorning.amsel.data.PrefsStore
import io.github.hazymorning.amsel.ui.theme.AmselTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsRowsTest {
    @get:Rule val compose = createComposeRule()

    private var signedOut = 0

    private fun show(user: String, save: SaveSetting = {}) = compose.setContent {
        AmselTheme {
            TestSettings(
                SettingsUiState(userName = user, serverName = "Home", serverAddress = "192.168.1.20", appVersion = "1"),
                save = save,
                onSignOut = { signedOut++ },
            )
        }
    }

    private fun bounds(text: String): DpRect = compose.onNodeWithText(text, useUnmergedTree = true).getBoundsInRoot()

    private fun signOutAsksFirst() {
        compose.onNodeWithText("Sign out").performClick()
        assertEquals(0, signedOut)
        compose.onNodeWithText("Sign out?").assertExists()
        compose.onAllNodesWithText("Sign out").onLast().performClick()
        compose.waitForIdle()
        assertEquals(1, signedOut)
    }

    @Test fun aTapOnTheSwitchStopsHomeAskingBeforePlaying() = tapped("Ask before playing") { before, after ->
        assertTrue(before.askBeforePlaying && !after.askBeforePlaying)
    }

    @Test fun theSpeakersObeyFromAwayOnlyOnceTheSwitchIsOn() = tapped("Control speakers when away") { before, after ->
        assertTrue(!before.speakersFromAway && after.speakersFromAway)
    }

    private fun tapped(switch: String, check: (before: Prefs, after: Prefs) -> Unit) = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = PrefsStore(RuntimeEnvironment.getApplication(), scope)
        show("Anna", save = { write -> runBlocking { store.write() } })
        val before = withTimeout(5_000) { store.prefs.filterNotNull().first() }
        compose.onNodeWithText(switch).performClick()
        check(before, withTimeout(5_000) { store.prefs.filterNotNull().first { it != before } })
        scope.cancel()
    }

    @Test fun signOutStandsBesideAnAccountWhoseWordsFit() {
        show("Anna")
        val name = bounds("Signed in as Anna")
        val button = bounds("Sign out")
        assertTrue("beside", button.left > name.right && button.top < name.bottom)
        signOutAsksFirst()
    }

    @Test fun signOutTakesARowOfItsOwnRatherThanBreakAWordOfTheAccount() {
        val account = "maximilian.mustermann@musterstadt.example"
        show(account)
        val name = bounds("Signed in as $account")
        val button = bounds("Sign out")
        assertTrue("under", button.top > name.bottom)
        assertEquals("from the row's start", name.left.value, button.left.value, 1f)
        signOutAsksFirst()
    }
}
