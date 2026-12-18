package io.github.hazymorning.amsel.testing

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt

/** Robolectric's window has no status bar; this gives it one [height] tall, over content drawn under it. */
fun AndroidComposeTestRule<*, out ComponentActivity>.statusBar(height: Dp) {
    runOnUiThread {
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        val px = (height.value * activity.resources.displayMetrics.density).roundToInt()
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px, 0, 0))
            .build()
        ViewCompat.dispatchApplyWindowInsets(activity.findViewById<ViewGroup>(android.R.id.content), insets)
    }
    waitForIdle()
}

/**
 * Whether the status strip, [bar] pixels tall over [paper], shows: it draws a hairline at its foot while content is
 * under it, and no content reaches that row while nothing is.
 */
fun PixelMap.stripShown(bar: Int, paper: Color): Boolean = this[width / 2, bar - 1].differs(paper)
