package io.github.hazymorning.amsel.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import io.github.hazymorning.amsel.ui.components.moved

/** What the user can order and hide. [id] is stored. */
interface Arrangeable {
    val id: String

    @get:StringRes val label: Int

    @get:DrawableRes val icon: Int
}

/**
 * [order] keeps hidden items too, so one hidden and shown again returns to its place. Stored as ids in order, a hidden
 * one prefixed with [HIDDEN]: "home,speaker,-search,library".
 */
@Immutable
data class OrderedToggles<T : Arrangeable>(val order: List<T>, val shown: Set<T>) {
    val visible: List<T> get() = order.filter { it in shown }

    val tokens: List<String> get() = order.map { if (it in shown) it.id else HIDDEN + it.id }

    fun with(item: T, on: Boolean): OrderedToggles<T> = copy(shown = if (on) shown + item else shown - item)

    fun moved(from: Int, to: Int): OrderedToggles<T> = copy(order = order.moved(from, to))

    companion object {
        const val HIDDEN = "-"

        /**
         * Null [tokens] gives [defaults]. Items missing from [tokens] (older versions stored only the shown ones; newer
         * versions add items) join at the end, hidden.
         */
        fun <T : Arrangeable> of(tokens: List<String>?, all: List<T>, defaults: OrderedToggles<T>): OrderedToggles<T> {
            if (tokens == null) return defaults
            val byId = all.associateBy { it.id }
            val stored = tokens.mapNotNull { byId[it.removePrefix(HIDDEN)] }.distinct()
            val shown = tokens.mapNotNull(byId::get).toSet()
            return OrderedToggles(stored + (all - stored.toSet()), shown)
        }
    }
}
