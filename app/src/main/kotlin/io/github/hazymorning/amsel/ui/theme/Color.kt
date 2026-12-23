package io.github.hazymorning.amsel.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

const val DIM_ALPHA = 0.32f

const val HAIRLINE_ALPHA = 0.08f

const val PILL_ALPHA = 0.055f

const val DISABLED_ALPHA = 0.38f

internal class Palette(
    val background: Color,
    val surface1: Color,
    val surface2: Color,
    val ink: Color,
    val secondary: Color,
    val faint: Color,
    val moss: Color,
    val error: Color,
)

internal val Night = Palette(
    background = Color(0xFF131412),
    surface1 = Color(0xFF1B1C19),
    surface2 = Color(0xFF252621),
    ink = Color(0xFFE6E5DE),
    secondary = Color(0xFF9A998F),
    faint = Color(0xFF67675F),
    moss = Color(0xFFA3B486),
    error = Color(0xFFD99A8E),
)

internal val Day = Palette(
    background = Color(0xFFF2F1EC),
    surface1 = Color(0xFFE9E8E1),
    surface2 = Color(0xFFDFDED6),
    ink = Color(0xFF191A17),
    secondary = Color(0xFF66665E),
    faint = Color(0xFF87877E),
    moss = Color(0xFF4F6A3B),
    error = Color(0xFF9E3D30),
)

internal val LightColors = Day.scheme(inverse = Night, bright = Day.background, dim = Day.surface1)

internal val DarkColors = Night.scheme(inverse = Day, bright = Night.surface2, dim = Night.background)

private fun Palette.scheme(inverse: Palette, bright: Color, dim: Color) = lightColorScheme(
    primary = ink,
    onPrimary = background,
    primaryContainer = surface2,
    onPrimaryContainer = ink,
    inversePrimary = inverse.ink,
    secondary = secondary,
    onSecondary = background,
    secondaryContainer = surface2,
    onSecondaryContainer = ink,
    tertiary = moss,
    onTertiary = background,
    tertiaryContainer = surface2,
    onTertiaryContainer = ink,
    background = background,
    onBackground = ink,
    surface = background,
    onSurface = ink,
    surfaceVariant = surface1,
    onSurfaceVariant = secondary,
    surfaceTint = Color.Transparent,
    inverseSurface = ink,
    inverseOnSurface = background,
    error = error,
    onError = background,
    errorContainer = surface2,
    onErrorContainer = error,
    outline = faint,
    outlineVariant = ink.copy(alpha = HAIRLINE_ALPHA).compositeOver(background),
    scrim = Color(0xFF0B0C0A),
    surfaceBright = bright,
    surfaceContainer = surface1,
    surfaceContainerHigh = surface2,
    surfaceContainerHighest = surface2,
    surfaceContainerLow = surface1,
    surfaceContainerLowest = background,
    surfaceDim = dim,
)

val ColorScheme.isNight: Boolean get() = surface == Night.background

val ColorScheme.controls: Color get() = if (isNight) onSurface else onSurface.copy(alpha = CONTROL_ALPHA)

private const val CONTROL_ALPHA = 0.87f
