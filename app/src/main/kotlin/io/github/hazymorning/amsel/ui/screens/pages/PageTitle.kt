package io.github.hazymorning.amsel.ui.screens.pages

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.ui.components.SkeletonText
import io.github.hazymorning.amsel.ui.components.TextLink
import io.github.hazymorning.amsel.ui.components.Words
import io.github.hazymorning.amsel.ui.components.capToBaseline
import io.github.hazymorning.amsel.ui.components.centreOnGlyphs
import io.github.hazymorning.amsel.ui.components.plus
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.capHeight
import io.github.hazymorning.amsel.ui.theme.pageWidth
import io.github.hazymorning.amsel.ui.theme.secondLine

/** A null [title] draws a skeleton line, as does a null [meta] while [hasMeta]. */
@Composable
internal fun PageTitle(
    title: String?,
    modifier: Modifier = Modifier,
    line: (@Composable () -> Unit)? = null,
    meta: String? = null,
    hasMeta: Boolean = false,
) {
    val type = MaterialTheme.typography
    val density = LocalDensity.current
    val toLine = with(density) { secondLine(type.bodyLarge) }
    // The gap from the line to the meta, baseline to cap height, matches the one from the title to the line.
    val toMeta = with(density) { toLine - capHeight(type.bodyLarge) + capHeight(type.bodyMedium) }
    val column = Sizes.pageColumn(pageWidth())
    Column(
        modifier
            .fillMaxWidth()
            .wrapContentWidth()
            .width(column)
            .padding(top = Space.S8),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val style = type.displaySmall
        if (title != null) {
            Words(
                title,
                style,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .capToBaseline(style)
                    .semantics { heading() },
            )
        } else {
            val loading = stringResource(R.string.loading)
            SkeletonText(
                style,
                fraction = 0.5f,
                alignment = Alignment.CenterHorizontally,
                trimTop = true,
                trimBottom = true,
                modifier = Modifier.semantics { contentDescription = loading },
            )
        }
        if (line != null) {
            Box(Modifier.paddingFromBaseline(top = toLine)) { line() }
        }
        if (hasMeta) {
            val place = Modifier.paddingFromBaseline(top = if (line != null) toMeta else toLine)
            if (meta != null) {
                Words(
                    meta,
                    type.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    modifier = place.fillMaxWidth().capToBaseline(type.bodyMedium, top = false),
                )
            } else {
                SkeletonText(
                    type.bodyMedium,
                    place,
                    fraction = 0.4f,
                    alignment = Alignment.CenterHorizontally,
                    trimBottom = true,
                )
            }
        }
    }
}

/** [linkLabel] tells TalkBack where the link leads. */
@Composable
internal fun TitleLine(
    text: String?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    @StringRes linkLabel: Int = R.string.player_action_go_to_artist,
) {
    val style = MaterialTheme.typography.bodyLarge
    when {
        text == null -> SkeletonText(
            style,
            modifier,
            width = Sizes.SkeletonLine,
            alignment = Alignment.CenterHorizontally,
            trimTop = true,
            trimBottom = true,
        )

        onClick != null -> TextLink(
            text,
            stringResource(linkLabel),
            onClick,
            modifier,
            centred = true,
        )

        else -> Words(
            text,
            style,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = modifier.capToBaseline(style).centreOnGlyphs(text, style),
        )
    }
}
