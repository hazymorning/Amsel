package io.github.hazymorning.amsel.ui.screens.downloads

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.data.downloads.AbsAccount
import io.github.hazymorning.amsel.data.downloads.AbsException
import io.github.hazymorning.amsel.data.lastAbsAccount
import io.github.hazymorning.amsel.graph
import io.github.hazymorning.amsel.ui.LocalAppActions
import io.github.hazymorning.amsel.ui.components.AlignedText
import io.github.hazymorning.amsel.ui.components.FieldNote
import io.github.hazymorning.amsel.ui.components.LabelledField
import io.github.hazymorning.amsel.ui.components.SheetColumn
import io.github.hazymorning.amsel.ui.components.SheetQuestion
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.rememberLocalNetworkGate
import io.github.hazymorning.amsel.ui.screens.setup.PasswordField
import io.github.hazymorning.amsel.ui.screens.setup.SetupButton
import io.github.hazymorning.amsel.ui.screens.setup.UsernameField
import io.github.hazymorning.amsel.ui.screens.setup.addressKeyboard
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Space
import kotlinx.coroutines.launch

@Composable
internal fun AbsIntro(text: String = stringResource(R.string.abs_intro)) {
    AlignedText(text, Modifier.fillMaxWidth().padding(horizontal = Keyline.Margin), MaterialTheme.typography.bodyLarge)
}

typealias AbsSignInAction = suspend (address: String, username: String, password: String) -> AbsException.Reason?

@Composable
internal fun AbsSignInForm(button: String, signIn: AbsSignInAction, onSignedIn: () -> Unit, last: AbsAccount?) {
    val scope = rememberCoroutineScope()
    var address by rememberSaveable { mutableStateOf(last?.url.orEmpty()) }
    var username by rememberSaveable { mutableStateOf(last?.username.orEmpty()) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<AbsException.Reason?>(null) }
    val ready = address.isNotBlank() && username.isNotBlank() && password.isNotEmpty()
    val fill = MaterialTheme.colorScheme.surfaceContainerHigh
    val send = rememberLocalNetworkGate {
        if (!busy) {
            busy = true
            error = null
            scope.launch {
                val failed = signIn(address, username, password)
                busy = false
                if (failed == null) onSignedIn() else error = failed
            }
        }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = Keyline.Margin)) {
        LabelledField(
            value = address,
            onValueChange = {
                address = it
                error = null
            },
            label = stringResource(R.string.abs_address),
            helper = stringResource(R.string.abs_address_example),
            error = error?.addressError?.let { stringResource(it) },
            keyboardOptions = addressKeyboard(ImeAction.Next),
            fill = fill,
        )
        Spacer(Modifier.height(Space.Group))
        UsernameField(
            username,
            {
                username = it
                error = null
            },
            fill = fill,
        )
        Spacer(Modifier.height(Space.Group))
        PasswordField(
            password,
            {
                password = it
                error = null
            },
            error = stringResource(R.string.abs_error_login).takeIf { error == AbsException.Reason.WrongLogin },
            onDone = { if (ready) send() },
            fill = fill,
        )
        val other = error?.takeIf { it.addressError == null && it != AbsException.Reason.WrongLogin }
        if (other != null) FieldNote(stringResource(R.string.abs_error_server), error = true)
        Spacer(Modifier.height(Space.Group))
        SetupButton(button, send, enabled = ready, busy = busy, busyLabel = stringResource(R.string.setup_signing_in))
    }
}

private val AbsException.Reason.addressError: Int?
    get() = when (this) {
        AbsException.Reason.BadAddress -> R.string.abs_error_address
        AbsException.Reason.Unreachable -> R.string.abs_error_unreachable
        AbsException.Reason.Certificate -> R.string.error_certificate
        AbsException.Reason.HttpsFailed -> R.string.abs_error_https
        AbsException.Reason.AwayFromHome -> R.string.abs_error_away
        else -> null
    }

@Composable
fun AbsSignInRoute(then: MediaUi, onDone: () -> Unit) {
    val graph = LocalContext.current.graph
    val actions = LocalAppActions.current
    val prefs by graph.data.prefs.prefs.collectAsStateWithLifecycle()
    SheetColumn(stringResource(R.string.download), end = Space.SheetEdge, gap = Space.HeaderToContent) {
        AbsIntro()
        Spacer(Modifier.height(Space.Group))
        AbsSignInForm(
            stringResource(R.string.abs_sign_in_download),
            graph.downloading::signIn,
            onSignedIn = {
                actions.download(then)
                onDone()
            },
            last = prefs?.lastAbsAccount(),
        )
    }
}

@Composable
fun RemoveDownloadRoute(item: MediaUi, onClose: () -> Unit) {
    val graph = LocalContext.current.graph
    SheetQuestion(
        title = stringResource(R.string.download_remove),
        question = stringResource(R.string.download_remove_question, item.title),
        primary = stringResource(R.string.remove),
        onPrimary = {
            graph.downloading.remove(item.key)
            onClose()
        },
        secondary = stringResource(R.string.player_confirm_cancel),
        onSecondary = onClose,
    )
}
