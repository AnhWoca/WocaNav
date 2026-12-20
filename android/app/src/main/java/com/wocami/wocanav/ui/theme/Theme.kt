package com.wocami.wocanav.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import com.wocami.wocanav.R

// studio.css light theme, including the mobile workspace override.
internal val CanvasBg = Color(0xffe1e5e2)
internal val Bg = Color(0xffebeeeb)
internal val Panel = Color.White
internal val Raised = Color(0xfff5f7f4)
internal val Line = Color(0xffccd3ce)
internal val Strong = Color(0xffbbc6bf)
internal val Ink = Color(0xff232b28)
internal val Muted = Color(0xff52605a)
internal val Accent = Color(0xff38586b)
internal val Primary = Color(0xff00679f)
internal val Soft = Color(0xffdde8ed)
internal val Green = Color(0xff325b43)
internal val Mint = Color(0xffdce9df)
internal val Amber = Color(0xff79552e)
internal val Cream = Color(0xffefe6d8)
internal val Red = Color(0xff873e4c)
internal val Rose = Color(0xffefdee0)
internal val Blue = Color(0xff2f80ed)
internal val Sign = Color(0xffeb3038)
internal val CameraGold = Color(0xfff5a524)
internal val CardRadius = 14.dp
internal val Control = 10.dp
internal val ControlHeight = 34.dp
internal val CardShape = RoundedCornerShape(CardRadius)
internal val ButtonShape = RoundedCornerShape(Control)
internal object Space {
    val xs = 4.dp
    val sm = 8.dp
    val gap = 10.dp
    val pad = 13.dp
    val lg = 24.dp
}
private val heading = FontFamily(Font(R.font.be_vietnam_bold, FontWeight.Bold))
@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private val nunito = FontFamily(
    Font(R.font.nunito, weight = FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.nunito, weight = FontWeight.SemiBold, variationSettings = FontVariation.Settings(FontVariation.weight(600))),
    Font(R.font.nunito, weight = FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700)))
)
internal fun body(size: Int = 13, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = nunito, fontWeight = weight, fontSize = size.sp, lineHeight = (size * 1.42f).sp,
        letterSpacing = (-size * .014f).sp, platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false))
internal fun heading(size: Int = 15) = body(size, FontWeight.Bold).copy(
    fontFamily = heading, lineHeight = (size * if (size >= 17) 1.26f else 1.34f).sp, letterSpacing = (-size * .028f).sp)
private val typography = Typography(
    headlineMedium = heading(25), headlineSmall = heading(21), titleLarge = heading(18),
    titleMedium = heading(16), titleSmall = heading(14), bodyLarge = body(16),
    bodyMedium = body(), bodySmall = body(13), labelLarge = body(15, FontWeight.Bold),
    labelMedium = body(13, FontWeight.Bold), labelSmall = body(13, FontWeight.Bold)
)
private val palette = lightColorScheme(primary = Accent, onPrimary = Panel, background = Bg,
    surface = Panel, onSurface = Ink, onBackground = Ink, onSurfaceVariant = Muted,
    primaryContainer = Soft, secondaryContainer = Soft, surfaceVariant = Raised,
    outline = Strong, outlineVariant = Line, error = Red, secondary = Accent)

@Composable
internal fun WocaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = palette, typography = typography, shapes = Shapes(
        small = ButtonShape, medium = CardShape, large = CardShape, extraLarge = CardShape)) {
        androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides Ink) {
            ProvideTextStyle(body(), content)
        }
    }
}
