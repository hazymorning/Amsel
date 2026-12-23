package io.github.hazymorning.amsel.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.hazymorning.amsel.ui.theme.Keyline
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space

@Composable
fun SheetQuestion(
    title: String,
    question: String,
    primary: String,
    onPrimary: () -> Unit,
    secondary: String,
    onSecondary: () -> Unit,
) {
    SheetColumn(title, end = Space.SheetEdge, gap = Space.Group) {
        Column(Modifier.padding(horizontal = Keyline.Margin)) {
            AlignedText(
                question,
                Modifier.widthIn(max = Sizes.Measure),
                MaterialTheme.typography.bodyLarge,
                MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(Space.Group))
            PrimaryButton(primary, onClick = onPrimary, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(Space.Sibling))
            SecondaryButton(secondary, onClick = onSecondary, modifier = Modifier.fillMaxWidth())
        }
    }
}
