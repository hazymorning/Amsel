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

/** Where Material's medium width class begins: from here the places stand in a rail at the start side. */
val RailFrom = 600.dp

/** Under Material's medium height class (a phone on its side), the dock's player row stands lower. */
val ShortBelow = 480.dp

@Composable
fun hasRail(): Boolean = LocalWindowInfo.current.containerDpSize.width >= RailFrom

@Composable
fun isShortWindow(): Boolean = LocalWindowInfo.current.containerDpSize.height < ShortBelow

/**
 * A window on its side, wide enough for two panes: a page's head stands beside its list, Now Playing's
 * cover beside its controls.
 */
@Composable
fun isSideBySide(): Boolean {
    val size = LocalWindowInfo.current.containerDpSize
    return size.width >= RailFrom && size.width > size.height
}

/** Rows of words and switches keep to this width, a bottom sheet's, centred in a wider window. */
val ReadingColumn = 640.dp

fun Modifier.readingColumn(): Modifier = wrapContentWidth().widthIn(max = ReadingColumn)

/** The width the shell gives its pages, the window's less the rail; outside the shell, the window's. */
val LocalPageWidth = staticCompositionLocalOf { Dp.Unspecified }

@Composable
fun pageWidth(): Dp = LocalPageWidth.current.takeOrElse { LocalWindowInfo.current.containerDpSize.width }
