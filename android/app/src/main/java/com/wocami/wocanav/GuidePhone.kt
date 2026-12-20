package com.wocami.wocanav

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.wocami.wocanav.ui.theme.*
import kotlin.math.sin

// All five screens and their tap targets share a 244 × 432 vector viewport.
@Composable
internal fun GuidePhone(step: ConnectionStep, playing: Boolean, modifier: Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.aspectRatio(244f / 432f).softShadow(27.dp, Depth.Card)) {
            Canvas(Modifier.matchParentSize().graphicsLayer()) {
                scale(size.width / 244f, pivot = Offset.Zero) {
                    PhoneArt(drawContext.canvas.nativeCanvas).screen(step)
                }
            }
            TapCursor(step, playing, Modifier.matchParentSize())
        }
    }
}

private val orange = Color(0xffff652f)
private val teal = Color(0xff19b69b)
private val mist = Color(0xffeff3f4)
private val barColor = Color(0xffdbe2e4)
private val slate = Color(0xff87969c)
private val selection = Color(0xffe6f1ff)

private class PhoneArt(private val canvas: Canvas) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private fun brush(tint: Color, stroke: Float = 0f) = paint.apply {
        color = tint.toArgb()
        style = if (stroke == 0f) Paint.Style.FILL else Paint.Style.STROKE
        strokeWidth = stroke
    }

    private fun rect(x: Int, y: Int, w: Int, h: Int, r: Int, color: Color, stroke: Float = 0f) {
        canvas.drawRoundRect(x.toFloat(), y.toFloat(), (x+w).toFloat(), (y+h).toFloat(),
            r.toFloat(), r.toFloat(), brush(color, stroke))
    }

    private fun dot(x: Int, y: Int, r: Float, color: Color, stroke: Float = 0f) =
        canvas.drawCircle(x.toFloat(), y.toFloat(), r, brush(color, stroke))

    private fun line(x: Int, y: Int, toX: Int, toY: Int, color: Color, stroke: Float = 1.6f) =
        canvas.drawLine(x.toFloat(), y.toFloat(), toX.toFloat(), toY.toFloat(), brush(color, stroke))

    private fun text(value: String, x: Int, baseline: Int, size: Float, color: Color = Ink,
                     bold: Boolean = false, centered: Boolean = false) {
        val p = brush(color)
        p.textSize = size
        p.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        p.textAlign = if (centered) Paint.Align.CENTER else Paint.Align.LEFT
        canvas.drawText(value, x.toFloat(), baseline.toFloat(), p)
    }

    private fun bar(x: Int, y: Int, width: Int, height: Int = 6, color: Color = barColor) =
        rect(x, y, width, height, height / 2, color)

    private fun highlight(x: Int, y: Int, w: Int, h: Int, r: Int = 10, fill: Color = selection) {
        rect(x, y, w, h, r, fill)
        rect(x, y, w, h, r, Blue, 2.3f)
    }

    fun screen(step: ConnectionStep) {
        rect(1, 1, 242, 430, 26, Panel)
        rect(2, 2, 240, 428, 25, Color(0xffc6d0d1), 2f)
        rect(4, 4, 236, 424, 23, if (step <= ConnectionStep.PROFILE) mist else Panel)
        text("12:12", 24, 23, 10.5f, bold = true)
        repeat(4) { i -> rect(184 + i * 3, 20 - 2*i, 2, 3 + 2*i, 1, Ink) }
        rect(201, 14, 17, 9, 3, Ink, 1f)
        rect(203, 16, 12, 5, 1, Ink)
        rect(219, 17, 2, 3, 1, Ink)
        when (step) {
            ConnectionStep.HOME -> home()
            ConnectionStep.PROFILE -> profile()
            ConnectionStep.ABOUT -> about(true)
            ConnectionStep.EXPORT -> { about(false); dialog() }
            ConnectionStep.FILES -> files()
        }
        bar(88, 418, 68, 4, Ink.copy(alpha = .65f))
    }

    private fun tabs(profile: Boolean) {
        rect(6, 353, 232, 62, 15, Panel)
        if (!profile) highlight(175, 359, 56, 45)
        listOf(35, 90, 144).forEachIndexed { i, x ->
            val color = if (!profile && i == 0) orange else Strong
            if (i == 0) dot(x, 373, 6f, color, 4f)
            else rect(x-7, 366, 14, 14, if (i == 1) 5 else 3, color)
            bar(x-11, 390, 22, 5)
        }
        val tint = if (profile) orange else Primary
        dot(203, 370, 4.3f, tint, 1.7f)
        canvas.drawArc(195f, 376f, 211f, 391f, 185f, 170f, false, brush(tint, 1.7f))
        text("Hồ sơ", 203, 397, 10.5f, tint, true, true)
    }

    private fun home() {
        text("Mi Fitness", 18, 58, 19f, bold = true)
        repeat(3) { dot(205 + it*6, 51, 1.6f, Muted) }
        rect(13, 73, 218, 157, 17, Panel)
        val rings = listOf(orange, Color(0xffffb72e), teal)
        rings.forEachIndexed { i, tint ->
            val r = 55f - i * 14f
            dot(122, 151, r, tint.copy(alpha = .14f), 10.5f)
            canvas.drawArc(122-r, 151-r, 122+r, 151+r, -90f, 306f - i*40f, false, brush(tint, 10.5f))
        }
        // Small activity cards keep the bottom navigation visually distinct.
        repeat(2) { i ->
            val x = 13 + 113*i
            rect(x, 240, 105, 99, 15, Panel)
            val tint = if (i == 0) Color(0xfff27670) else Color(0xff8592e4)
            dot(x+17, 258, 5f, tint)
            bar(x+29, 255, 45)
            bar(x+12, 272, 36, 7, Line)
            listOf(9, 16, 13, 22, 30, 17, 26, 20, 13, 18).forEachIndexed { n, height ->
                val h = if (i == 0) height else 37-height
                rect(x+13+8*n, 325-h, 5, h, 3, tint.copy(alpha = .7f))
            }
        }
        tabs(false)
    }

    private fun profile() {
        dot(40, 66, 22f, Color(0xffdae3e7))
        dot(40, 60, 7f, Panel)
        canvas.drawArc(27f, 69f, 53f, 91f, 180f, 180f, false, brush(Panel))
        bar(74, 54, 80, 9, Strong)
        bar(74, 71, 111)
        rect(13, 104, 218, 231, 16, Panel)
        val dots = listOf(Blue, Color(0xff9984e9), teal, Color(0xff7dc962), CameraGold, Color(0xffef8373))
        val widths = listOf(85, 106, 70, 84, 58, 96)
        dots.forEachIndexed { i, tint ->
            val y = 124 + i*29
            dot(34, y, 7f, tint)
            bar(51, y-3, widths[i])
            line(209, y-3, 212, y, Strong)
            line(212, y, 209, y+3, Strong)
        }
        highlight(18, 288, 208, 39)
        dot(34, 307, 8f, Blue)
        text("i", 34, 311, 12f, Panel, true, true)
        text("Giới thiệu ứng dụng này", 50, 312, 12.2f, bold = true)
        tabs(true)
    }

    private fun about(selected: Boolean) {
        line(21, 51, 36, 51, Ink)
        line(21, 51, 27, 45, Ink)
        line(21, 51, 27, 57, Ink)
        text("Giới thiệu ứng dụng này", 18, 83, 16f, bold = true)
        if (selected) highlight(86, 108, 72, 72, 20, Panel)
        else rect(86, 108, 72, 72, 20, barColor, 1.4f)
        dot(122, 144, 18f, orange, 11f)
        if (selected) {
            rect(149, 99, 36, 25, 13, Blue)
            text("×6", 167, 116, 14f, Panel, true, true)
        }
        text("Mi Fitness", 122, 206, 14f, bold = true, centered = true)
        bar(87, 216, 70)
        listOf(91, 118, 76, 136, 99).forEachIndexed { i, width ->
            val y = 258 + 29*i
            bar(22, y, width, 7)
            line(214, y, 217, y+3, Strong)
            line(217, y+3, 214, y+6, Strong)
        }
    }

    private fun dialog() {
        rect(4, 4, 236, 424, 23, Ink.copy(alpha = .38f))
        rect(11, 248, 222, 158, 20, Panel)
        text("Tệp nhật ký được chuyển đến", 24, 278, 13.5f, bold = true)
        text("/storage/emulated/0/Download/", 24, 301, 12.3f, Muted)
        text("wearablelog", 24, 318, 12.3f, Muted)
        rect(23, 342, 93, 40, 13, mist)
        text("Hủy", 69, 367, 13f, Ink, true, true)
        highlight(123, 339, 101, 46, 16, Panel)
        rect(126, 342, 95, 40, 13, orange)
        text("OK", 174, 367, 13.5f, Panel, true, true)
    }

    private fun files() {
        repeat(3) { bar(19, 46+it*5, 15, 2, Accent) }
        text("wearablelog", 48, 58, 18f, bold = true)
        dot(207, 50, 6f, Accent, 1.8f)
        line(212, 55, 217, 60, Accent, 1.8f)
        repeat(3) { bar(16 + it*71, 77, 62, 15, mist) }
        val times = listOf("07:25", "10:48", "21:36", "16:05")
        times.forEachIndexed { i, time ->
            val x = 15 + (i % 2)*111
            val y = 109 + (i / 2)*138
            val selected = i == 2
            if (selected) highlight(x, y, 103, 126, 13)
            else rect(x, y, 103, 126, 13, barColor, 1.2f)
            val tint = if (selected) Blue else slate
            rect(x+34, y+14, 35, 40, 7, tint)
            repeat(5) { rect(x+49+it%2*3, y+14+it*3, 3, 3, 0, Panel) }
            text("ZIP", x+52, y+47, 10f, Panel, true, true)
            text("log_${time.replace(":", "")}.zip", x+52, y+73, 11.8f, Ink, true, true)
            text("05 thg 01", x+52, y+91, 10.4f, Muted, centered = true)
            text(time, x+52, y+111, 13f, if (selected) Primary else Muted, selected, true)
        }
    }
}

private val ConnectionStep.tapPoint get() = when (this) {
    ConnectionStep.HOME -> Offset(221f, 388f)
    ConnectionStep.PROFILE -> Offset(207f, 312f)
    ConnectionStep.ABOUT -> Offset(139f, 155f)
    ConnectionStep.EXPORT -> Offset(202f, 368f)
    ConnectionStep.FILES -> Offset(100f, 344f)
}

@Composable
private fun TapCursor(step: ConnectionStep, playing: Boolean, modifier: Modifier) {
    val clock = if (playing) rememberInfiniteTransition(label = "Hand").animateFloat(
        0f, 3500f, infiniteRepeatable(tween(3500, easing = LinearEasing)), label = "Tap time"
    ) else null
    val hand = remember {
        Path().apply {
            moveTo(-4f, 18f)
            lineTo(-4f, 4f)
            cubicTo(-4f, -1f, 4f, -1f, 4f, 4f)
            lineTo(4f, 13f)
            cubicTo(5f, 9f, 11f, 10f, 11f, 15f)
            cubicTo(12f, 11f, 18f, 12f, 18f, 17f)
            cubicTo(19f, 14f, 25f, 15f, 25f, 21f)
            cubicTo(25f, 34f, 20f, 39f, 10f, 39f)
            cubicTo(4f, 39f, 1f, 37f, -3f, 33f)
            lineTo(-13f, 22f)
            cubicTo(-17f, 17f, -11f, 13f, -7f, 17f)
            lineTo(-4f, 20f)
            close()
        }
    }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND } }
    Canvas(modifier) {
        val time = clock?.value ?: 0f
        // Ease back to the starting point before the next loop, including on the final page.
        val approach = if (!playing) 1f else FastOutSlowInEasing.transform(
            minOf(time / 600f, (3500f - time) / 480f, 1f)
        )
        val target = step.tapPoint
        val point = target + Offset(if (target.x > 160) -56f else 56f, if (target.y > 300) -48f else 52f) * (1f - approach)
        val rapid = step == ConnectionStep.ABOUT
        val interval = if (rapid) 320f else 1440f
        val elapsed = time - 630f
        val tap = if (elapsed >= 0 && elapsed < interval * (if (rapid) 6 else 2)) elapsed % interval else -1f
        val pressure = sin(Math.PI * (tap / 230f).coerceIn(0f, 1f)).toFloat()
        scale(size.width / 244f, pivot = Offset.Zero) {
            if (tap >= 0) {
                val ripple = (tap / if (rapid) 310f else 560f).coerceAtMost(1f)
                drawCircle(Blue.copy(alpha = .24f * (1-ripple)), 6 + 24*ripple, target)
                drawCircle(Blue.copy(alpha = .8f * (1-ripple)), 6 + 24*ripple, target, style = Stroke(2f))
            }
            translate(point.x, point.y) {
                rotate(-14f, Offset.Zero) {
                    scale(.92f * (1f - .1f * pressure), pivot = Offset.Zero) {
                        val c = drawContext.canvas.nativeCanvas
                        paint.style = Paint.Style.FILL
                        paint.color = Panel.toArgb()
                        c.drawPath(hand, paint)
                        paint.color = Ink.toArgb()
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = 2.2f
                        c.drawPath(hand, paint)
                    }
                }
            }
        }
    }
}
