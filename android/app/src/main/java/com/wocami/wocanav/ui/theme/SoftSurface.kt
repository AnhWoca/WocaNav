package com.wocami.wocanav.ui.theme

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import kotlin.math.ceil

// CSS x, y, blur and spread in dp. The first layer in CSS is painted last.
private data class Layer(val x: Int, val y: Int, val blur: Int, val spread: Int, val color: Long)
private const val SHADE = 0x49405a48L
private const val LIGHT = 0xe0ffffff
internal enum class Depth { Card, Frame, Button, Hover, Inset, Overlay }
private val layers = mapOf(
    Depth.Frame to listOf(Layer(11,13,24,-7,SHADE), Layer(-9,-9,20,-6,LIGHT)),
    Depth.Card to listOf(Layer(6,8,13,-5,SHADE), Layer(-4,-4,11,-5,LIGHT)),
    Depth.Button to listOf(Layer(3,4,6,-2,SHADE), Layer(-2,-2,5,-1,LIGHT)),
    Depth.Hover to listOf(Layer(4,6,8,-2,SHADE), Layer(-2,-2,6,-1,LIGHT)),
    Depth.Overlay to listOf(Layer(12,20,40,-12,0x541c2c26))
)

internal fun Modifier.softShadow(radius: Dp = CardRadius, depth: Depth = Depth.Card) = drawWithCache {
    val inset = depth == Depth.Inset
    val specs = layers.getValue(if (inset) Depth.Button else depth)
    // Hardware canvases can ignore BlurMaskFilter. Cache only the blurred mask on a
    // software canvas, then composite it with the full resolution vector surface.
    val scale = minOf(density, 1.5f)
    val w = size.width * scale / density
    val h = size.height * scale / density
    val r = minOf(radius.value * scale, w / 2, h / 2)
    val pad = if (inset) 0f else ceil(specs.maxOf { it.blur * 1.5f + maxOf(kotlin.math.abs(it.x), kotlin.math.abs(it.y)) } * scale)
    val mask = Bitmap.createBitmap(ceil(w + pad * 2).toInt().coerceAtLeast(1),
        ceil(h + pad * 2).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = Canvas(mask)
    canvas.translate(pad, pad)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    if (inset) canvas.clipPath(Path().apply { addRoundRect(0f, 0f, w, h, r, r, Path.Direction.CW) })
    for (spec in specs.asReversed()) {
        val spread = spec.spread * scale * if (inset) -1 else 1
        val rect = RectF(-spread, -spread, w + spread, h + spread)
        rect.offset(spec.x * scale, spec.y * scale)
        val corner = (r + spread).coerceAtLeast(0f)
        paint.color = spec.color.toInt()
        // CSS uses sigma = blur / 2. Skia converts mask radius to sigma via r / sqrt(3) + .5.
        paint.maskFilter = BlurMaskFilter((spec.blur * scale / 2 - .5f) * 1.73205f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawPath(Path().apply {
            if (inset) addRect(-100f, -100f, w + 100, h + 100, Path.Direction.CCW)
            addRoundRect(rect, corner, corner, Path.Direction.CW)
        }, paint)
    }
    val p = pad * density / scale
    val dest = RectF(-p, -p, size.width + p, size.height + p)
    val filter = Paint(Paint.FILTER_BITMAP_FLAG)
    onDrawBehind { drawContext.canvas.nativeCanvas.drawBitmap(mask, null, dest, filter) }
}

internal fun Modifier.face(radius: Dp = CardRadius, depth: Depth = Depth.Card, tile: Color? = null) = this
    .then(if (depth == Depth.Inset) Modifier else Modifier.softShadow(radius, depth))
    .drawWithCache {
        val well = depth == Depth.Inset
        val edge = Color(0xfffcfdfb)
        val rim = Color(0xffdee4df)
        val shade = Color(0xffbfcac2)
        val center = Offset(size.width / 2, size.height / 2)
        // CSS "to bottom right" is perpendicular to the other diagonal, even on a wide card.
        val normal = Offset(size.height, size.width)
        val edgeAxis = normal * ((size.width * size.height) / normal.getDistanceSquared().coerceAtLeast(1f))
        val border = if (well) Brush.linearGradient(.06f to shade, .46f to rim, .88f to edge,
            start = center - edgeAxis, end = center + edgeAxis)
            else Brush.linearGradient(.12f to edge, .54f to rim, .94f to shade,
                start = center - edgeAxis, end = center + edgeAxis)
        val axis = if (tile == null) Offset(.52992f, .84805f) else Offset(.57358f, .81915f) // 148° / 145°
        val delta = axis * (center.x * axis.x + center.y * axis.y)
        val fill = Brush.linearGradient(
            when {
                tile != null -> listOf(tile, lerp(tile, Bg, .35f))
                well -> listOf(Color(0xffdae1dc), Color(0xffedf1ed))
                else -> listOf(Raised, Color(0xffe5e9e5))
            },
            center - delta, center + delta)
        val r = radius.toPx()
        val px = 1.dp.toPx()
        val bevel = Brush.linearGradient(listOf(Color(0xffcdd6cf), shade))
        onDrawBehind {
            if (depth == Depth.Frame) drawRoundRect(bevel, Offset(0f, px), size, CornerRadius(r))
            drawRoundRect(border, cornerRadius = CornerRadius(r))
            drawRoundRect(fill, Offset(px, px), androidx.compose.ui.geometry.Size(
                (size.width - 2*px).coerceAtLeast(0f), (size.height - 2*px).coerceAtLeast(0f)), CornerRadius(r - px))
        }
    }.then(if (depth == Depth.Inset) Modifier.softShadow(radius, depth) else Modifier)
