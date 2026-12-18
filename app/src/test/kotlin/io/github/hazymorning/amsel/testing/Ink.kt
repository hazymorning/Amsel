package io.github.hazymorning.amsel.testing

import androidx.compose.ui.graphics.Color
import kotlin.math.abs

/** Whether two colours differ by more than rounding. */
fun Color.differs(other: Color): Boolean =
    abs(red - other.red) > TOLERANCE || abs(green - other.green) > TOLERANCE || abs(blue - other.blue) > TOLERANCE

private const val TOLERANCE = 1.5f / 255f
