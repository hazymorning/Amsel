package io.github.hazymorning.amsel.ui.screens.setup

import androidx.compose.foundation.text.KeyboardActionScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.LabelledField
import io.github.hazymorning.amsel.ui.components.TextAction

internal fun addressKeyboard(action: ImeAction) = asTyped(KeyboardType.Uri, action)

@Composable
internal fun UsernameField(
    value: String,
    onValueChange: (String) -> Unit,
    readOnly: Boolean = false,
    fill: Color = MaterialTheme.colorScheme.surfaceContainerLow,
) = LabelledField(
    value,
    onValueChange,
    stringResource(R.string.setup_username),
    readOnly = readOnly,
    fieldModifier = Modifier.semantics { contentType = ContentType.Username },
    keyboardOptions = asTyped(KeyboardType.Text, ImeAction.Next),
    fill = fill,
)

@Composable
internal fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    error: String?,
    onDone: KeyboardActionScope.() -> Unit,
    readOnly: Boolean = false,
    fill: Color = MaterialTheme.colorScheme.surfaceContainerLow,
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    LabelledField(
        value,
        onValueChange,
        stringResource(R.string.setup_password),
        readOnly = readOnly,
        error = error,
        fieldModifier = Modifier.semantics { contentType = ContentType.Password },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = asTyped(KeyboardType.Password, ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = onDone),
        trailing = {
            TextAction(
                stringResource(if (visible) R.string.setup_hide else R.string.setup_show),
                onClick = { visible = !visible },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                contentDescription = stringResource(
                    if (visible) R.string.setup_hide_password else R.string.setup_show_password,
                ),
            )
        },
        fill = fill,
    )
}

private fun asTyped(type: KeyboardType, action: ImeAction) = KeyboardOptions(
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false,
    keyboardType = type,
    imeAction = action,
)
