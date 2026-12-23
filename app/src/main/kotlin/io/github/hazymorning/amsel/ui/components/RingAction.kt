package io.github.hazymorning.amsel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.hazymorning.amsel.ui.theme.Shapes
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.pressable

@Composable
fun RingAction(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    progress: (() -> Float)?,
    tint: Color,
) {
    Box(
        Modifier
            .size(Sizes.TouchTarget)
            .pressable(Shapes.Circle, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Spinner(size = Sizes.Icon, color = tint, progress = progress)
        AlignedGlyph(icon, tint = tint, size = RingGlyph)
    }
}

private val RingGlyph = 12.dp
