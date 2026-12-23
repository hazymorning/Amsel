package io.github.hazymorning.amsel.ui.screens.setup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.FieldNote
import io.github.hazymorning.amsel.ui.components.Words
import io.github.hazymorning.amsel.ui.components.capToBaseline
import io.github.hazymorning.amsel.ui.components.trimStartBearing
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.groupAfter
import io.github.hazymorning.amsel.ui.theme.secondLine

@Composable
fun SignInScreen(
    state: SignInUiState,
    onBack: () -> Unit,
    onSignInWithHomeAssistant: () -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onSignIn: () -> Unit,
) {
    val signingIn = stringResource(R.string.setup_signing_in)
    SetupPage(
        title = stringResource(R.string.sign_in),
        onBack = onBack,
        action = {
            SetupButton(
                stringResource(R.string.sign_in),
                onSignIn,
                enabled = state.canSignIn,
                busy = state.busy == SignInMethod.Password,
                busyLabel = signingIn,
            )
        },
    ) {
        val afterLines = with(LocalDensity.current) { groupAfter(MaterialTheme.typography.bodyMedium) }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Keyline.Margin),
        ) {
            ServerName(state.serverName, state.serverAddress)
            Spacer(Modifier.height(afterLines))
            val error = state.error
            val haError = error == SignInError.HomeAssistant && state.offersHomeAssistant
            if (state.offersHomeAssistant) {
                SetupButton(
                    stringResource(R.string.setup_sign_in_home_assistant),
                    onSignInWithHomeAssistant,
                    filled = false,
                    enabled = state.busy == null,
                    busy = state.busy == SignInMethod.HomeAssistant,
                    busyLabel = signingIn,
                )
                if (haError) FieldNote(stringResource(R.string.setup_error_home_assistant), error = true)
                OrLabel(above = if (haError) afterLines else Space.Group)
            }
            UsernameField(state.username, onUsernameChange, readOnly = !state.editable)
            Spacer(Modifier.height(Space.Group))
            PasswordField(
                state.password,
                onPasswordChange,
                error = stringResource(R.string.setup_error_password).takeIf { error == SignInError.WrongPassword },
                onDone = { if (state.canSignIn) onSignIn() else defaultKeyboardAction(ImeAction.Done) },
                readOnly = !state.editable,
            )
            if (error != null && error != SignInError.WrongPassword && !haError) {
                FieldNote(stringResource(error.message), error = true)
            }
        }
    }
}

@Composable
private fun ServerName(name: String, address: String) {
    val type = MaterialTheme.typography
    Column(Modifier.padding(top = Space.Part).semantics(mergeDescendants = true) {}) {
        Words(
            name,
            style = type.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.capToBaseline(type.bodyLarge).trimStartBearing(name, type.bodyLarge),
        )
        Words(
            address,
            style = type.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .paddingFromBaseline(top = with(LocalDensity.current) { secondLine(type.bodyMedium) })
                .capToBaseline(type.bodyMedium, top = false)
                .trimStartBearing(address, type.bodyMedium),
        )
    }
}

private val SignInError.message: Int
    get() = when (this) {
        SignInError.WrongPassword -> R.string.setup_error_password
        SignInError.TooManyAttempts -> R.string.setup_error_too_many_attempts
        SignInError.AccountDisabled -> R.string.setup_error_account_disabled
        SignInError.Unreachable -> R.string.setup_error_sign_in_unreachable
        SignInError.HomeAssistant -> R.string.setup_error_home_assistant
    }

enum class SignInMethod { HomeAssistant, Password }

enum class SignInError {
    WrongPassword,

    TooManyAttempts,

    AccountDisabled,

    Unreachable,

    HomeAssistant,
}

@Immutable
data class SignInUiState(
    val serverName: String,
    val serverAddress: String,
    val offersHomeAssistant: Boolean = false,
    val username: String = "",
    val password: String = "",
    val busy: SignInMethod? = null,
    val error: SignInError? = null,
) {
    val canSignIn: Boolean get() = busy == null && username.isNotBlank() && password.isNotEmpty()

    val editable: Boolean get() = busy == null
}
