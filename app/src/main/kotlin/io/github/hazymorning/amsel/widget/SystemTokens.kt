package io.github.hazymorning.amsel.widget

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.toArgb
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.theme.DarkColors
import io.github.hazymorning.amsel.ui.theme.LightColors

/**
 * The phone's colours and widget corners as custom properties a style sheet reads with var(), by day and at night:
 * Material's colour roles (--sys-primary, --sys-on-surface, --sys-surface-container-low, …) and --sys-widget-radius.
 * From Android 12 the colours are the ones the phone takes from its wallpaper; before, they are Amsel's.
 */
internal data class SystemTokens(val day: Map<String, String>, val night: Map<String, String>) {
    companion object {
        const val PREFIX = "--sys-"

        val None = SystemTokens(emptyMap(), emptyMap())

        fun of(context: Context): SystemTokens {
            val light = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                dynamicLightColorScheme(context)
            } else {
                LightColors
            }
            val dark = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                dynamicDarkColorScheme(context)
            } else {
                DarkColors
            }
            val resources = context.resources
            val radius = resources.getDimension(R.dimen.widget_radius) / resources.displayMetrics.density
            val corners = "${PREFIX}widget-radius" to "${radius}px"
            return SystemTokens(colors(light) + corners, colors(dark) + corners)
        }

        private fun colors(scheme: ColorScheme): Map<String, String> = mapOf(
            "primary" to scheme.primary,
            "on-primary" to scheme.onPrimary,
            "primary-container" to scheme.primaryContainer,
            "on-primary-container" to scheme.onPrimaryContainer,
            "inverse-primary" to scheme.inversePrimary,
            "secondary" to scheme.secondary,
            "on-secondary" to scheme.onSecondary,
            "secondary-container" to scheme.secondaryContainer,
            "on-secondary-container" to scheme.onSecondaryContainer,
            "tertiary" to scheme.tertiary,
            "on-tertiary" to scheme.onTertiary,
            "tertiary-container" to scheme.tertiaryContainer,
            "on-tertiary-container" to scheme.onTertiaryContainer,
            "background" to scheme.background,
            "on-background" to scheme.onBackground,
            "surface" to scheme.surface,
            "on-surface" to scheme.onSurface,
            "surface-variant" to scheme.surfaceVariant,
            "on-surface-variant" to scheme.onSurfaceVariant,
            "surface-tint" to scheme.surfaceTint,
            "inverse-surface" to scheme.inverseSurface,
            "inverse-on-surface" to scheme.inverseOnSurface,
            "error" to scheme.error,
            "on-error" to scheme.onError,
            "error-container" to scheme.errorContainer,
            "on-error-container" to scheme.onErrorContainer,
            "outline" to scheme.outline,
            "outline-variant" to scheme.outlineVariant,
            "scrim" to scheme.scrim,
            "surface-bright" to scheme.surfaceBright,
            "surface-dim" to scheme.surfaceDim,
            "surface-container-lowest" to scheme.surfaceContainerLowest,
            "surface-container-low" to scheme.surfaceContainerLow,
            "surface-container" to scheme.surfaceContainer,
            "surface-container-high" to scheme.surfaceContainerHigh,
            "surface-container-highest" to scheme.surfaceContainerHighest,
        ).entries.associate { (role, color) -> PREFIX + role to cssHex(color.toArgb()) }
    }
}
