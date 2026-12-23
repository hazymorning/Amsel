package io.github.hazymorning.amsel.ui.screens.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.UpdateState
import io.github.hazymorning.amsel.ui.components.AlignedText
import io.github.hazymorning.amsel.ui.components.PrimaryButton
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.SheetColumn
import io.github.hazymorning.amsel.ui.components.sheetEnd
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Space

@Composable
internal fun UpdatesSheetContent(
    state: UpdateState,
    version: String,
    checkAtStart: Boolean,
    onCheckAtStartChange: (Boolean) -> Unit,
    onCheck: () -> Unit,
    onInstall: (UpdateState.Available) -> Unit,
) {
    val end = sheetEnd(RowLead.None, twoLines = true)
    SheetColumn(stringResource(R.string.settings_updates), end, gap = Space.HeaderToContent) {
        AlignedText(
            when (state) {
                UpdateState.Unknown -> stringResource(R.string.updates_current, version)
                UpdateState.Checking -> stringResource(R.string.updates_looking)
                UpdateState.Newest -> stringResource(R.string.updates_newest, version)
                is UpdateState.Available -> stringResource(R.string.updates_available, state.version)
                is UpdateState.Downloading -> stringResource(R.string.updates_downloading, state.update.version)
                UpdateState.Failed -> stringResource(R.string.updates_failed)
            },
            Modifier
                .fillMaxWidth()
                .padding(horizontal = Keyline.Margin)
                .semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(Space.Group))
        PrimaryButton(
            when (state) {
                is UpdateState.Available -> stringResource(R.string.updates_install)
                is UpdateState.Downloading -> stringResource(R.string.downloading_percent, (state.share * 100).toInt())
                else -> stringResource(R.string.updates_look)
            },
            onClick = { if (state is UpdateState.Available) onInstall(state) else onCheck() },
            enabled = state != UpdateState.Checking && state !is UpdateState.Downloading,
            modifier = Modifier.padding(horizontal = Keyline.Margin).fillMaxWidth(),
        )
        Spacer(Modifier.height(Space.Group))
        ToggleRow(
            stringResource(R.string.updates_at_start),
            checkAtStart,
            shape = null,
            detail = stringResource(R.string.updates_at_start_detail),
            onChange = onCheckAtStartChange,
        )
    }
}
