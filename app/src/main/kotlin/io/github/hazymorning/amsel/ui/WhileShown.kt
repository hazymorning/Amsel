package io.github.hazymorning.amsel.ui

import kotlinx.coroutines.flow.SharingStarted

/** A screen that rotates or comes back within this time finds its state as it was. */
val WhileShown = SharingStarted.WhileSubscribed(5_000)
