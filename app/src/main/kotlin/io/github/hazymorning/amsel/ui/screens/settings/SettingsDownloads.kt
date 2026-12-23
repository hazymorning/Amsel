package io.github.hazymorning.amsel.ui.screens.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.downloads.AbsAccount
import io.github.hazymorning.amsel.ui.components.RowLead
import io.github.hazymorning.amsel.ui.components.SecondaryButton
import io.github.hazymorning.amsel.ui.components.SheetColumn
import io.github.hazymorning.amsel.ui.components.sheetEnd
import io.github.hazymorning.amsel.ui.screens.downloads.AbsIntro
import io.github.hazymorning.amsel.ui.screens.downloads.AbsSignInAction
import io.github.hazymorning.amsel.ui.screens.downloads.AbsSignInForm
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Space

@Immutable
data class DownloadSettings(
    val account: AbsAccount? = null,
    val usedBytes: Long? = null,
    val wifiOnly: Boolean = true,
    val last: AbsAccount? = null,
)

@Composable
internal fun downloadsLine(state: DownloadSettings): String {
    val account = state.account ?: return stringResource(R.string.abs_not_connected)
    return listOfNotNull(account.username, account.host, usedLine(state)).filter { it.isNotBlank() }.dotted()
}

@Composable
private fun usedLine(state: DownloadSettings): String? = state.usedBytes?.takeIf { it > 0 }?.let {
    stringResource(R.string.downloads_used, Formatter.formatShortFileSize(LocalContext.current, it))
}

@Composable
internal fun DownloadsSheetContent(
    state: DownloadSettings,
    onWifiOnlyChange: (Boolean) -> Unit,
    onSignIn: AbsSignInAction,
    onSignOut: () -> Unit,
) {
    val end = sheetEnd(RowLead.None, twoLines = true)
    SheetColumn(stringResource(R.string.downloads), end, gap = Space.HeaderToContent) {
        val account = state.account
        if (account == null) {
            AbsIntro()
            Spacer(Modifier.height(Space.Group))
            AbsSignInForm(stringResource(R.string.sign_in), onSignIn, onSignedIn = {}, last = state.last)
        } else {
            val where = stringResource(R.string.abs_signed_in, account.username, account.host)
            AbsIntro(listOfNotNull(where, usedLine(state)?.let { "$it." }).joinToString(" "))
            Spacer(Modifier.height(Space.Group))
            SecondaryButton(
                stringResource(R.string.settings_sign_out),
                onSignOut,
                Modifier.padding(horizontal = Keyline.Margin).fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(Space.Group))
        ToggleRow(
            stringResource(R.string.downloads_wifi),
            state.wifiOnly,
            shape = null,
            detail = stringResource(R.string.downloads_wifi_detail),
            onChange = onWifiOnlyChange,
        )
    }
}

private val AbsAccount.host: String get() = url.toUri().host ?: url
