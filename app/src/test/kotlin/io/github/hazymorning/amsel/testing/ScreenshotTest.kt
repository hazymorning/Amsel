package io.github.hazymorning.amsel.testing

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runComposeUiTest
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.hazymorning.amsel.ui.theme.AmselTheme
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

enum class ShotVariant(val mode: ThemeMode, val fontScale: Float) {
    Light(ThemeMode.Light, 1f),
    Dark(ThemeMode.Dark, 1f),
    LargeFont(ThemeMode.Light, 2f),
}

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
abstract class ScreenshotTest {
    fun snap(
        name: String,
        variants: List<ShotVariant> = listOf(ShotVariant.Light),
        qualifiers: String = "",
        before: SemanticsNodeInteractionsProvider.() -> Unit = {},
        content: @Composable () -> Unit,
    ) = record(name, variants, qualifiers, content) {
        before()
        waitForIdle()
        onRoot().captureRoboImage(it, roborazziOptions = options)
    }

    @OptIn(ExperimentalRoborazziApi::class)
    fun snapScreen(
        name: String,
        variants: List<ShotVariant> = listOf(ShotVariant.Light),
        qualifiers: String = "",
        before: SemanticsNodeInteractionsProvider.() -> Unit = {},
        content: @Composable () -> Unit,
    ) = record(name, variants, qualifiers, content) {
        before()
        waitForIdle()
        captureScreenRoboImage(it, roborazziOptions = options)
    }

    private fun record(
        name: String,
        variants: List<ShotVariant>,
        qualifiers: String,
        content: @Composable () -> Unit,
        capture: ComposeUiTest.(path: String) -> Unit,
    ) {
        val group = javaClass.simpleName.removeSuffix("Shots")
        val folder = if (look.isEmpty()) "src/test/screenshots" else "build/look/$look"
        for (variant in if (look.isEmpty()) variants else ShotVariant.entries) {
            RuntimeEnvironment.setQualifiers(if (variant.mode == ThemeMode.Dark) "+night" else "+notnight")
            for (qualifier in "$qualifiers-$look".split('-')) {
                if (qualifier.isNotEmpty()) RuntimeEnvironment.setQualifiers("+$qualifier")
            }
            RuntimeEnvironment.setFontScale(variant.fontScale)
            runComposeUiTest {
                setContent {
                    AmselTheme(mode = variant.mode) {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { content() }
                    }
                }
                waitForIdle()
                capture("$folder/$group/${name}_${variant.name.lowercase()}.png")
            }
        }
    }

    private val look = System.getProperty(LOOK).orEmpty()

    private val options = RoborazziOptions(
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = if (look.isEmpty()) GOLDEN_SCALE else 1.0),
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.002f),
    )
}

private const val GOLDEN_SCALE = 0.5

private const val LOOK = "amsel.look"
