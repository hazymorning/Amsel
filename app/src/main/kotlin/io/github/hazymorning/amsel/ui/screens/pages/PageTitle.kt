package io.github.hazymorning.amsel.ui.screens.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.paddingFromBaseline
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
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
import io.github.hazymorning.amsel.ui.components.lengthText
import io.github.hazymorning.amsel.ui.components.plus
import io.github.hazymorning.amsel.ui.model.DOT_SEPARATOR
import io.github.hazymorning.amsel.ui.model.MediaKind
import io.github.hazymorning.amsel.ui.model.MediaUi
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.capHeight
import io.github.hazymorning.amsel.ui.theme.pageWidth
import io.github.hazymorning.amsel.ui.theme.secondLine

/** What it does not know yet ([media] and [meta] null) shows as a placeholder. [line] says who made it. */
@Composable
internal fun PageTitle(
    media: MediaUi?,
    line: String? = media?.subtitle,
    hasLine: Boolean = media == null || line != null,
    onArtist: ((String) -> Unit)? = null,
    meta: String? = null,
    hasMeta: Boolean = false,
) {
    val type = MaterialTheme.typography
    val density = LocalDensity.current
    val toLine = with(density) { secondLine(type.bodyLarge) }
    val toMeta = with(density) { toLine - capHeight(type.bodyLarge) + capHeight(type.bodyMedium) }
    val column = Sizes.pageColumn(pageWidth())
    Column(
        Modifier
            .fillMaxWidth()
            .wrapContentWidth()
            .width(column)
            .padding(top = Space.S8),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val style = type.displaySmall
        if (media != null) {
            Words(
                media.title,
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
        if (hasLine) {
            Box(Modifier.paddingFromBaseline(top = toLine)) { TitleLine(media, line, onArtist) }
        }
        if (hasMeta) {
            val place = Modifier.paddingFromBaseline(top = if (hasLine) toMeta else toLine)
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

@Composable
private fun TitleLine(media: MediaUi?, text: String?, onArtist: ((String) -> Unit)?) {
    val style = MaterialTheme.typography.bodyLarge
    val artist = media?.artistKey
    when {
        text == null -> SkeletonText(
            style,
            width = Sizes.SkeletonLine,
            alignment = Alignment.CenterHorizontally,
            trimTop = true,
            trimBottom = true,
        )

        artist != null && onArtist != null -> {
            val author = media.kind == MediaKind.Audiobook
            val goTo = if (author) R.string.player_action_go_to_author else R.string.player_action_go_to_artist
            TextLink(text, stringResource(goTo), { onArtist(artist) }, centred = true)
        }

        else -> Words(
            text,
            style,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.capToBaseline(style).centreOnGlyphs(text, style),
        )
    }
}

@Composable
internal fun songsAndLength(songs: Int, durationSec: Int, lead: String? = null): String {
    val count = pluralStringResource(R.plurals.pages_songs, songs, songs)
    val length = if (durationSec > 0) lengthText(durationSec) else null
    return listOfNotNull(lead, count, length).joinToString(DOT_SEPARATOR)
}
