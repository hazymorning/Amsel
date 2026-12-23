package io.github.hazymorning.amsel.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.hazymorning.amsel.R

private val W440 = FontWeight(440)
private val W500 = FontWeight(500)
private val W400 = FontWeight(400)
private val W520 = FontWeight(520)
private val W560 = FontWeight(560)
private val W600 = FontWeight(600)
private val W650 = FontWeight(650)
private val W700 = FontWeight(700)

private val TitleFamily =
    FontFamily(Font(R.font.commissioner_title_650, W650), Font(R.font.commissioner_title_700, W700))

private val TextFamily = FontFamily(
    Font(R.font.commissioner_400, W400),
    Font(R.font.commissioner_440, W440),
    Font(R.font.commissioner_500, W500),
    Font(R.font.commissioner_520, W520),
    Font(R.font.commissioner_560, W560),
    Font(R.font.commissioner_600, W600),
    Font(R.font.commissioner_700, W700),
)

private const val CAP_HEIGHT = 0.713f

fun Density.lineHeight(style: TextStyle): Dp = style.fontSize.toDp() * (style.lineHeight.value / style.fontSize.value)

fun Density.secondLine(style: TextStyle): Dp = lineHeight(style) + Space.Line

fun Density.capHeight(style: TextStyle): Dp = style.fontSize.toDp() * CAP_HEIGHT

private val Centred = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

private fun style(family: FontFamily, weight: FontWeight, size: Float, line: Int, tracking: Float = 0f) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = (tracking / size).em,
    fontSynthesis = FontSynthesis.None,
    lineHeightStyle = Centred,
    lineBreak = LineBreak.Heading,
)

private val Display = style(TitleFamily, W650, 30f, 36, -0.45f)
private val Caption = style(TextFamily, W600, 14f, 20, -0.2f)
private val Body = style(TextFamily, W440, 16f, 22)
private val Meta = style(TextFamily, W400, 12f, 16, 0.25f)

internal val AmselTypography = Typography(
    displayLarge = Display,
    displayMedium = Display,
    displaySmall = Display,
    headlineLarge = Display,
    headlineMedium = Display,
    headlineSmall = style(TitleFamily, W700, 26f, 32, -0.26f),
    titleLarge = style(TitleFamily, W700, 20.5f, 28, -0.3f),
    titleMedium = Body.copy(fontWeight = W560),
    titleSmall = Caption,
    bodyLarge = Body,
    bodyMedium = Meta,
    bodySmall = Meta,
    labelLarge = Caption,
    labelMedium = style(TextFamily, W500, 12f, 16).tabular(),
    labelSmall = style(TextFamily, W560, 12f, 14),
)

val Typography.dockLine: TextStyle get() = bodyLarge.copy(fontSize = 14.sp, lineHeight = 20.sp)

fun TextStyle.firm(): TextStyle = copy(fontWeight = W520)

fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = "tnum", letterSpacing = 0.sp)

fun Density.glyphFigures(times: TextStyle, glyph: Dp): TextStyle {
    val size = (GLYPH_FIGURES.dp * (glyph / 24.dp)).toSp()
    return times.copy(fontWeight = W560, fontSize = size, lineHeight = size).tabular()
}

private const val GLYPH_FIGURES = 9f
