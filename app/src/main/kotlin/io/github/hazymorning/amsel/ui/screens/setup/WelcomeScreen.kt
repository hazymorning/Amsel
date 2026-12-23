package io.github.hazymorning.amsel.ui.screens.setup

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.AlignedText
import io.github.hazymorning.amsel.ui.theme.Keyline

@Composable
fun WelcomeScreen(onFindServer: () -> Unit) {
    SetupPage(action = { SetupButton(stringResource(R.string.setup_find_server), onFindServer) }) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(horizontal = Keyline.Margin),
            ) {
                Spacer(Modifier.height(Keyline.Margin))
                Spacer(Modifier.weight(ABOVE))
                AlignedText(
                    stringResource(R.string.setup_welcome),
                    Modifier.fillMaxWidth().semantics { heading() },
                    MaterialTheme.typography.displaySmall,
                    MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.weight(BELOW))
            }
        }
    }
}

private const val ABOVE = 0.42f
private const val BELOW = 0.58f
