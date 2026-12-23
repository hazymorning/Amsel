package io.github.hazymorning.amsel.app

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import io.github.hazymorning.amsel.data.Prefs
import io.github.hazymorning.amsel.ui.model.ArtRef
import io.github.hazymorning.amsel.ui.model.MediaKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch

class Offer(
    val title: String,
    @StringRes val button: Int,
    val art: ArtRef? = null,
    val kind: MediaKind = MediaKind.Track,
    @DrawableRes val glyph: Int? = null,
    @StringRes val line: Int? = null,
    val lineArg: String? = null,
    val buttonArg: Int? = null,
    /** Set only on unasked offers: a kind passed up three times in a row is not offered again. */
    val hint: HintKind? = null,
    /** The key of the item whose tap asked for this: a second tap on it takes the offer. */
    val tapped: String? = null,
    val take: () -> Unit,
)

class OfferController(
    private val prefs: StateFlow<Prefs?>,
    private val inFront: StateFlow<Boolean>,
    private val setPasses: (HintKind, Int) -> Unit,
    scope: CoroutineScope,
) {
    private val _shown = MutableStateFlow<Offer?>(null)
    val shown: StateFlow<Offer?> = _shown.asStateFlow()

    init {
        scope.launch { inFront.filter { !it }.collect { _shown.value = null } }
    }

    fun offer(offer: Offer): Boolean {
        val showing = _shown.value
        return when {
            showing != null && takes(offer) -> {
                take(showing)
                true
            }

            !inFront.value -> false

            offer.hint?.isWanted() == false -> false

            else -> {
                _shown.value = offer
                true
            }
        }
    }

    fun takes(offer: Offer): Boolean = offer.tapped != null && _shown.value?.tapped == offer.tapped

    fun take(offer: Offer) {
        if (!_shown.compareAndSet(offer, null)) return
        offer.hint?.let { setPasses(it, 0) }
        offer.take()
    }

    fun dismiss(offer: Offer) {
        if (!_shown.compareAndSet(offer, null)) return
        offer.hint?.let { setPasses(it, it.passes() + 1) }
    }

    private fun HintKind.isWanted(): Boolean = isOn(prefs.value?.hintsOff.orEmpty()) && passes() < GIVE_UP

    private fun HintKind.passes(): Int = prefs.value?.hintPasses?.get(key) ?: 0

    private companion object {
        const val GIVE_UP = 3
    }
}
