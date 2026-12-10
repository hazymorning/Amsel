package io.github.hazymorning.amsel.widget

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SystemTokensTest {
    @Test fun thePhonesColoursReadAsCss() {
        val tokens = SystemTokens.of(ApplicationProvider.getApplicationContext())
        for (scheme in listOf(tokens.day, tokens.night)) {
            assertEquals(ROLES + 1, scheme.size)
            for ((name, value) in scheme) {
                assertTrue(name, name.startsWith(SystemTokens.PREFIX) && isCustomName(name))
                if (name != RADIUS) assertNotNull("$name: $value", cssColor(value))
            }
            assertNotNull(cssLength(scheme.getValue(RADIUS)))
        }
        assertNotEquals(tokens.day["--sys-surface"], tokens.night["--sys-surface"])
    }

    private companion object {
        /** Material's colour roles but the fixed ones, which Amsel's own scheme does not set. */
        const val ROLES = 36
        const val RADIUS = "--sys-widget-radius"
    }
}
