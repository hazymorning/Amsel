package io.github.hazymorning.amsel.ui.screens.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.HintKind
import io.github.hazymorning.amsel.app.UpdateState
import io.github.hazymorning.amsel.data.Prefs
import io.github.hazymorning.amsel.ui.components.AlignedGlyph
import io.github.hazymorning.amsel.ui.components.ListRow
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.TextAction
import io.github.hazymorning.amsel.ui.components.textGlyphWidth
import io.github.hazymorning.amsel.ui.components.toggle
import io.github.hazymorning.amsel.ui.model.DOT_SEPARATOR
import io.github.hazymorning.amsel.ui.model.ServerStatus
import io.github.hazymorning.amsel.ui.theme.DISABLED_ALPHA
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.ReadingColumn
import io.github.hazymorning.amsel.ui.theme.Shapes
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.firm
import io.github.hazymorning.amsel.ui.theme.pageWidth

@Composable
internal fun SettingRow(
    title: String,
    shape: Shape?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    role: Role = Role.Button,
    onClick: (() -> Unit)? = null,
    @DrawableRes glyph: Int? = null,
    mark: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val inset = if (shape != null) RowInset else Space.BandText
    ListRow(
        title = title,
        modifier = modifier,
        subtitle = subtitle,
        lead = if (glyph != null) RowLead.Glyph else RowLead.None,
        band = if (shape != null) MaterialTheme.colorScheme.surfaceContainerLow else null,
        bandShape = shape ?: Shapes.Band,
        inset = inset,
        edge = if (shape != null) BlockEdge else Keyline.Margin - inset,
        titleLines = WHOLE,
        subtitleLines = WHOLE,
        role = role,
        onClick = onClick,
        leading = glyph?.let { { AlignedGlyph(it, tint = MaterialTheme.colorScheme.onSurfaceVariant) } },
        trailing = trailing,
        mark = mark,
    )
}

@Composable
internal fun buttonFitsBeside(name: String, button: String): Boolean {
    val words = MaterialTheme.typography.bodyLarge
    val row = min(pageWidth(), ReadingColumn) - (BlockEdge + RowInset) * 2 - Sizes.Lead - Space.Sibling
    val room = row - Space.Sibling - textGlyphWidth(button, words.firm())
    return name.split(' ').all { textGlyphWidth(it, words) <= room }
}

internal fun SettingsRows.accountRows(
    signedIn: String,
    server: List<String>,
    signOut: String,
    signOutBeside: Boolean,
    onSignOut: () -> Unit,
) {
    val where = server.filter { it.isNotBlank() }.dotted()
    row { shape ->
        SettingRow(
            signedIn,
            shape,
            subtitle = where,
            glyph = R.drawable.ic_artist,
            trailing = if (signOutBeside) ({ TextAction(signOut, onSignOut) }) else null,
        )
    }
    if (!signOutBeside) row { shape -> SettingRow(signOut, shape, onClick = onSignOut, glyph = R.drawable.ic_sign_out) }
}

@Composable
internal fun ValueRow(
    title: String,
    value: String,
    shape: Shape,
    @DrawableRes glyph: Int? = null,
    onClick: () -> Unit,
) {
    SettingRow(title, shape, subtitle = value, role = Role.DropdownList, onClick = onClick, glyph = glyph)
}

/** [held] says why the switch cannot be turned now. */
@Composable
internal fun ToggleRow(
    title: String,
    checked: Boolean,
    shape: Shape?,
    modifier: Modifier = Modifier,
    detail: String? = null,
    held: String? = null,
    @DrawableRes glyph: Int? = null,
    handle: (@Composable () -> Unit)? = null,
    onChange: (Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    SettingRow(
        title,
        shape,
        modifier = modifier.semantics {
            toggleableState = ToggleableState(checked)
            if (held != null) stateDescription = held
        },
        subtitle = detail,
        role = Role.Switch,
        onClick = {
            if (held != null) {
                haptics.performHapticFeedback(HapticFeedbackType.Reject)
            } else {
                haptics.toggle(!checked)
                onChange(!checked)
            }
        },
        glyph = glyph,
        trailing = {
            SettingSwitch(checked, if (held != null) DISABLED_ALPHA else 1f)
            handle?.invoke()
        },
    )
}

/** In Settings, and where away from home the speakers would be. */
@Composable
internal fun FromAwayRow(on: Boolean, shape: Shape?, onChange: (Boolean) -> Unit) = ToggleRow(
    stringResource(R.string.settings_from_away),
    on,
    shape,
    detail = stringResource(R.string.settings_from_away_detail),
    glyph = R.drawable.ic_home,
    onChange = onChange,
)

@Composable
private fun SettingSwitch(checked: Boolean, alpha: Float) {
    val colors = MaterialTheme.colorScheme
    Switch(
        checked = checked,
        onCheckedChange = null,
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.surface,
            checkedTrackColor = colors.onSurface,
            checkedBorderColor = colors.onSurface,
            uncheckedThumbColor = colors.outline,
            uncheckedTrackColor = colors.surfaceContainerHigh,
            uncheckedBorderColor = colors.surfaceContainerHigh,
        ),
        modifier = Modifier.alpha(alpha).clearAndSetSemantics {},
    )
}

@Composable
internal fun ExternalGlyph() {
    AlignedGlyph(R.drawable.ic_open_external, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

private const val WHOLE = Int.MAX_VALUE

@Composable
internal fun connectionLine(connection: ServerStatus): String = stringResource(
    when (connection) {
        ServerStatus.Connected -> R.string.settings_connected
        ServerStatus.Connecting -> R.string.settings_connecting
        ServerStatus.Offline -> R.string.settings_unreachable
    },
)

@Composable
internal fun sleepLine(prefs: Prefs): String = listOfNotNull(
    if (prefs.sleepFadeSec > 0) {
        stringResource(
            R.string.settings_sleep_fade_value,
            stringResource(R.string.settings_sleep_seconds, prefs.sleepFadeSec),
        )
    } else {
        stringResource(R.string.settings_sleep_no_fade)
    },
    stringResource(R.string.settings_sleep_shake).takeIf { prefs.sleepShake },
    stringResource(R.string.settings_sleep_on_play).takeIf { prefs.sleepOnPlay },
).dotted()

@Composable
internal fun hintsLine(prefs: Prefs): String {
    val kinds = HintKind.all(prefs.speakersFromAway)
    return when (val on = kinds.count { it.isOn(prefs.hintsOff) }) {
        kinds.size -> stringResource(R.string.on)
        0 -> stringResource(R.string.off)
        else -> stringResource(R.string.hints_on_some, on, kinds.size)
    }
}

@Composable
internal fun updateLine(update: UpdateState, version: String): String = when (update) {
    is UpdateState.Available -> stringResource(R.string.update_out, update.version)
    is UpdateState.Downloading -> stringResource(R.string.update_downloading, update.update.version)
    UpdateState.Newest -> stringResource(R.string.settings_version_newest, version)
    else -> stringResource(R.string.settings_version, version)
}

internal fun List<String>.dotted(): String = joinToString("\u00A0" + DOT_SEPARATOR.trimStart())

@Composable
internal fun MossDot() {
    Box(Modifier.size(MossDotSize).clip(CircleShape).background(MaterialTheme.colorScheme.tertiary))
}

private val MossDotSize = 8.dp
