package io.github.hazymorning.amsel.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.hazymorning.amsel.ui.theme.PILL_ALPHA
import io.github.hazymorning.amsel.ui.theme.Shapes
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.controls
import io.github.hazymorning.amsel.ui.theme.pressable

@Composable
fun QuietPill(@DrawableRes icon: Int, text: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val style = pillWords(FontWeight.SemiBold)
    Row(
        Modifier.pill(text, onClick, Sizes.PillHeight).padding(horizontal = PillPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlignedGlyph(icon, tint = colors.controls, size = wordGlyph(style))
        Spacer(Modifier.width(PillGap))
        Text(
            text,
            style = style,
            color = colors.controls,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {}.capToBaseline(style).trimSideBearings(text, style),
        )
    }
}

@Composable
internal fun Modifier.pill(description: String, onClick: () -> Unit, height: Dp, filled: Boolean = true): Modifier {
    val reach = (Sizes.TouchTarget - height) / 2
    val fill = if (filled) MaterialTheme.colorScheme.onSurface.copy(alpha = PILL_ALPHA) else Color.Transparent
    return overhang(top = reach, bottom = reach)
        .pressable(Shapes.Pill, onClick = onClick)
        .semantics(mergeDescendants = true) { contentDescription = description }
        .padding(vertical = reach)
        .heightIn(min = height)
        .clip(Shapes.Pill)
        .background(fill)
}

@Composable
@ReadOnlyComposable
internal fun pillWords(weight: FontWeight = FontWeight.Bold): TextStyle = MaterialTheme.typography.titleSmall.copy(
    fontSize = 16.sp,
    lineHeight = 22.sp,
    letterSpacing = 0.sp,
    fontWeight = weight,
)

private val PillPadding = 16.dp
private val PillGap = 8.dp
