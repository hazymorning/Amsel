package io.github.hazymorning.amsel.data

import kotlin.math.roundToLong

const val SECOND_MS = 1000L

fun Double.inMs(): Long = (this * SECOND_MS).roundToLong()

fun Long.inSeconds(): Double = this / SECOND_MS.toDouble()

fun Long.wholeSeconds(): Int = (coerceAtLeast(0) / SECOND_MS).toInt()
