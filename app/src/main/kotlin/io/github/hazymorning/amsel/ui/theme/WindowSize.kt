package io.github.hazymorning.amsel.ui.theme

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse

val RailFrom = 600.dp

val ShortBelow = 480.dp

@Composable
fun hasRail(): Boolean = LocalWindowInfo.current.containerDpSize.width >= RailFrom

@Composable
fun isShortWindow(): Boolean = LocalWindowInfo.current.containerDpSize.height < ShortBelow

@Composable
fun isSideBySide(): Boolean {
    val size = LocalWindowInfo.current.containerDpSize
    return size.width >= RailFrom && size.width > size.height
}

val ReadingColumn = 640.dp

fun Modifier.readingColumn(): Modifier = wrapContentWidth().widthIn(max = ReadingColumn)

val LocalPageWidth = staticCompositionLocalOf { Dp.Unspecified }

@Composable
fun pageWidth(): Dp = LocalPageWidth.current.takeOrElse { LocalWindowInfo.current.containerDpSize.width }
