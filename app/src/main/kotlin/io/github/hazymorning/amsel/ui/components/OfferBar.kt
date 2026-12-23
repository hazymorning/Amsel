package io.github.hazymorning.amsel.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.app.Offer
import io.github.hazymorning.amsel.ui.model.SpeakerUi
import io.github.hazymorning.amsel.ui.model.glyph
import io.github.hazymorning.amsel.ui.theme.LocalReducedMotion
import io.github.hazymorning.amsel.ui.theme.Motion
import io.github.hazymorning.amsel.ui.theme.Sizes
import io.github.hazymorning.amsel.ui.theme.Space
import io.github.hazymorning.amsel.ui.theme.pressable
import kotlinx.coroutines.delay

private const val OFFER_MS = 8_000L

@Composable
fun OfferHost(
    offer: Offer?,
    speaker: SpeakerUi,
    onTake: (Offer) -> Unit,
    onDismiss: (Offer) -> Unit,
    onSpeaker: () -> Unit,
    modifier: Modifier,
) {
    val accessibility = LocalAccessibilityManager.current
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(offer) {
        val shown = offer ?: return@LaunchedEffect
        delay(accessibility.shownFor(OFFER_MS, controls = true))
        onDismiss(shown)
    }
    var last by remember { mutableStateOf(offer) }
    if (offer != null) last = offer
    val still = LocalReducedMotion.current
    AnimatedVisibility(
        visible = offer != null,
        modifier = modifier,
        enter = if (still) {
            fadeIn(Motion.effects())
        } else {
            slideInVertically(Motion.spatialFast()) { it / 2 } + fadeIn(Motion.effects())
        },
        exit = if (still) {
            fadeOut(Motion.effectsFast())
        } else {
            slideOutVertically(Motion.spatialFast()) { it / 2 } + fadeOut(Motion.effectsFast())
        },
        label = "offer",
    ) {
        Crossfade(last, animationSpec = Motion.effects(), label = "offer content") { shown ->
            if (shown == null) return@Crossfade
            OfferBar(
                shown,
                speaker,
                onTake = {
                    haptics.click()
                    onTake(shown)
                },
                onSpeaker,
                Modifier.swipeAway { onDismiss(shown) }.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

@Composable
private fun OfferBar(offer: Offer, speaker: SpeakerUi, onTake: () -> Unit, onSpeaker: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val line = offer.line?.let { stringResource(it, offer.lineArg.orEmpty()) }
    val pickSpeaker = Modifier.pressable(
        shape = null,
        onClickLabel = stringResource(R.string.offer_pick_speaker),
        onClick = onSpeaker,
    )
    FloatingBar(modifier) {
        Row(Modifier.padding(OfferInset), verticalAlignment = Alignment.CenterVertically) {
            Artwork(
                offer.art,
                Modifier.size(Sizes.DockArt),
                offer.kind,
                name = offer.title.takeIf { offer.glyph == null },
                glyph = offer.glyph,
            )
            Spacer(Modifier.width(Space.S3))
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = Sizes.TouchTarget)
                    .then(if (line == null) pickSpeaker else Modifier),
                verticalArrangement = Arrangement.Center,
            ) {
                Words(
                    offer.title,
                    type.titleSmall,
                    color = colors.onSurface,
                    modifier = Modifier.trimStartBearing(offer.title, type.titleSmall),
                )
                if (line == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AlignedGlyph(speaker.glyph, tint = colors.onSurfaceVariant, size = Sizes.IconSmall)
                        Spacer(Modifier.width(Space.S1))
                        SpeakerName(speaker, type.bodyMedium, colors.onSurfaceVariant)
                    }
                } else {
                    Words(
                        line,
                        type.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 2,
                        modifier = Modifier.trimStartBearing(line, type.bodyMedium),
                    )
                }
            }
            Spacer(Modifier.width(Space.S3))
            PrimaryButton(
                offer.buttonArg?.let { stringResource(offer.button, it) } ?: stringResource(offer.button),
                onTake,
            )
        }
    }
}

private val OfferInset = Space.S3
