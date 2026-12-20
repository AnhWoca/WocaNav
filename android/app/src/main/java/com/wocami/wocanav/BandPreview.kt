package com.wocami.wocanav

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.wocami.wocanav.ui.theme.*
import com.wocami.wocanav.nav.*

import android.graphics.*
import com.wocami.wocanav.nav.Camera
import com.wocami.wocanav.nav.Point
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.imageResource
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

internal val sampleDrive = DriveState(Guidance("left", "120", "m", "Lê Thánh Tôn", "14:52", "3,2 km"),
    34, Limit(50), Warning(Camera(Point(0.0, 0.0), null, "", "", "", ""), 350))

internal data class Mirror(val payload: BandPayload, val bitmap: Bitmap? = null, val sample: Boolean = false,
                           val time: String = "14:38", val bearing: Float = 0f)

@Composable
internal fun rememberMirror(status: NavStatus, settings: DisplaySettings, fixture: Boolean = false): Mirror {
    val time by produceState(LocalTime.now(), fixture) {
        if (!fixture) while (true) {
            value = LocalTime.now()
            delay((60 - value.second) * 1000L)
        }
    }
    val sample = fixture || !status.running
    val theme = if (fixture) MapStyle.LIGHT else (MapSettings.debugOverride ?: settings.theme).resolve(time.hour)
    return Mirror(settings.payload(if (sample) sampleDrive else status.drive, theme), status.bandMap, sample,
        if (fixture) "14:38" else time.format(DateTimeFormatter.ofPattern("HH:mm")), status.fix?.bearing?.toFloat() ?: 0f)
}

/** All screen coordinates below use the band's 212 × 520 design grid. */
@Composable
internal fun BandPreview(mirror: Mirror, width: Dp, shortStrap: Boolean = false) {
    val p = mirror.payload
    val sample = if (mirror.sample && p.showMap)
        androidx.compose.ui.graphics.ImageBitmap.imageResource(
            if (p.theme == MapStyle.DARK) R.drawable.sample_night else R.drawable.sample_map)
    else null
    val length = if (shortStrap) 650f else 740f
    val label = p.visibleGuidance?.let { "${it.dist} ${it.unit} · ${it.street}" }.orEmpty()
    Canvas(Modifier.size(width, width * (length / 248f)).semantics { contentDescription = "Trên vòng · $label" }) {
        val scale = size.width / 248f
        scale(scale, scale, Offset.Zero) {
            val c = drawContext.canvas.nativeCanvas
            val pen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            fun finish(left: Float, top: Float, w: Float, h: Float, r: Float, vararg stops: Long) {
                pen.shader = LinearGradient(left, top, left + w, top + 5, stops.map { it.toInt() }.toIntArray(), null, Shader.TileMode.CLAMP)
                c.drawRoundRect(left, top, left + w, top + h, r, r, pen)
                pen.shader = null
            }
            val top = (length - 556f) / 2
            pen.setShadowLayer(15f, 0f, 10f, 0x45101a23)
            finish(30f, 0f, 188f, length, 32f, 0xff141518,0xff36373a,0xff242529,0xff17181c,0xff26272a,0xff0b0c0f)
            pen.clearShadowLayer()
            c.save()
            c.clipRound(30f, 0f, 218f, length, 32f)
            pen.color = 0x12ffffff
            for (x in -100..240 step 5) c.drawLine(x.toFloat(), 0f, x+120f, length, pen)
            c.restore()
            pen.setShadowLayer(11f, 0f, 6f, 0xaa000000.toInt())
            finish(0f,top,248f,556f,124f,0xff101115,0xff898c91,0xff292b2f,0xff585b63,0xff16171b,0xff727780,0xff202225)
            pen.clearShadowLayer()
            pen.color = 0xff040507.toInt()
            c.drawRoundRect(6f,top+6,242f,top+550,118f,118f,pen)
            translate(18f,top+18) {
                c.save()
                c.clipRound(0f,0f,212f,520f,106f)
                if (p.hand == 1) c.rotate(180f, 106f, 260f)
                c.drawColor(if (p.theme == MapStyle.DARK || !p.showMap) 0xff1c2230.toInt() else 0xffe9edf2.toInt())
                if (sample != null) {
                    c.save()
                    val mag = listOf(.82f,1f,1.32f)[p.zoom]
                    c.translate(106f, 328f)
                    c.scale(mag, mag)
                    if (p.north) c.rotate(-22f)
                    c.translate(-106f,-301f)
                    drawImage(sample, dstOffset = IntOffset(-94,-99), dstSize = IntSize(400,800))
                    c.rotate(22f,106f,301f)
                    pen.style = Paint.Style.STROKE
                    pen.strokeCap = Paint.Cap.ROUND
                    pen.strokeWidth = 8f
                    pen.color = p.routeColor
                    c.drawPath(Path().apply {
                        moveTo(106f,560f); lineTo(106f,213f); quadTo(106f,199f,92f,199f); lineTo(-98f,199f)
                    }, pen)
                    pen.strokeWidth = 3f
                    pen.color = p.turnColor
                    c.drawPath(Path().apply {
                        moveTo(80f,194f); lineTo(74f,199f); lineTo(80f,204f)
                        moveTo(74f,199f); lineTo(90f,199f); quadTo(106f,199f,106f,216f); lineTo(106f,224f)
                    }, pen)
                    pen.style = Paint.Style.FILL
                    c.restore()
                } else if (p.showMap && mirror.bitmap != null) {
                    c.drawBitmap(mirror.bitmap, null, RectF(0f,0f,212f,520f), pen)
                }
                drawDisplay(mirror, pen)
                if (p.light in 1..2) c.drawColor(if (p.light == 1) 0x66000000 else 0x30000000)
                c.restore()
            }
        }
    }
}

private fun android.graphics.Canvas.clipRound(l: Float, t: Float, r: Float, b: Float, radius: Float) =
    clipPath(Path().apply { addRoundRect(l,t,r,b,radius,radius,Path.Direction.CW) })

private fun DrawScope.drawDisplay(mirror: Mirror, pen: Paint) {
    val c = drawContext.canvas.nativeCanvas
    val p = mirror.payload
    val g = p.visibleGuidance
    val factor = listOf(1f,1.12f,.85f)[p.size]
    pen.textAlign = Paint.Align.CENTER
    pen.typeface = Typeface.DEFAULT_BOLD
    fun text(value: String, x: Float, y: Float, font: Float, width: Float, color: Color = Panel) {
        pen.color = color.toArgb()
        pen.textSize = font
        val count = pen.breakText(value, true, width, null)
        val line = if (count < value.length) value.take((count-1).coerceAtLeast(0)) + "…" else value
        c.drawText(line, x, y - (pen.ascent() + pen.descent()) * .5f, pen)
    }
    // Band 0.5.8: green digits straight on the map, no pill.
    val clock = when (p.info) { 1 -> g?.eta; 2 -> g?.remain; else -> null }
    val green = if (p.theme == MapStyle.DARK || !p.showMap) Color(0xff3ddc84) else Color(0xff0b8a45)
    text(clock?.takeIf { it.isNotEmpty() } ?: mirror.time,106f,42f,25f,96f, green)
    p.visibleLimit?.let {
        pen.color = Sign.toArgb()
        c.drawCircle(41f,108f,29f,pen)
        pen.color = -1
        c.drawCircle(41f,108f,23f,pen)
        text(if (it.estimated) "~${it.value}" else it.value.toString(),41f,108f,if (it.estimated) 21f else 28f,45f,Ink)
    }
    p.visibleSpeed?.let {
        val big = g == null
        val x = if (big) 106f else 41f
        pen.color = if (p.drive.over) Sign.toArgb() else 0xff1677ec.toInt()
        if (big) c.drawRoundRect(14f,144f,198f,296f,40f,40f,pen)
        else c.drawRoundRect(12f,145f,70f,203f,16f,16f,pen)
        text(it.toString(),x,if (big) 205f else 167f,if (big) 80f else 29f,if (big) 180f else 56f)
        text("km/h",x,if (big) 265f else 190f,if (big) 21f else 13f,58f)
    }
    // Band 0.5.11: camera or hazard as icon + distance in the right column, beside the limit.
    // Same rule as the band: a railway within 300 m first, otherwise the nearer warning.
    val rawCam = p.visibleCamera
    val hz = p.drive.bandHazard
    val railFirst = hz != null && hz.hazard.kind.key == "rail" && hz.metres <= 300
    val cam = rawCam?.takeIf { !railFirst && (hz == null || it.metres <= hz.metres) }
    if (cam != null || hz != null) {
        val metres = cam?.metres ?: hz!!.metres
        val danger = if (cam != null) metres < 150 else hz!!.hazard.kind.key == "rail"
        pen.color = if (danger) 0xffd51d32.toInt() else 0xf0182131.toInt()
        c.drawRoundRect(142f,79f,200f,141f,16f,16f,pen)
        drawGlyph(if (cam != null) "camera" else hz!!.hazard.kind.key, Color.White, 156f, 84f, 30f, 2.1f)
        text(if (metres < 1000) "$metres m" else "%.1f km".format(metres / 1000f).replace('.', ','), 171f, 128f, 13f, 56f)
    }
    if (g != null) {
        // Band 0.5.8 panel: translucent, starts below the puck at y=362.
        pen.color = 0x99141820.toInt()
        c.drawRoundRect(0f,362f,212f,520f,24f,24f,pen)
        val distance = "${g.dist} ${g.unit}".trim()
        pen.textSize = 41f * factor
        val w = pen.measureText(distance).coerceAtMost(142f)
        val left = 106f - (w + 50f) / 2
        if (g.arrow.isNotBlank()) drawGlyph(g.arrow,Panel,left,372f,46f,3.2f)
        text(distance, left + 50f + w/2, 395f, pen.textSize, 144f)
        text(g.street,106f,439f,22f*factor,190f)
        text(listOf(g.remain,g.eta).filter(String::isNotBlank).joinToString(" · "),106f,470f,16f,166f)
    }
    pen.color = 0x422f80ed
    c.drawCircle(106f,328f,31f,pen)
    pen.color = -1
    c.drawCircle(106f,328f,24f,pen)
    rotate(if (p.puck != "arrow" || !p.north) 0f else if (mirror.sample) 22f else mirror.bearing,
        Offset(106f,328f)) { drawGlyph(p.puck,Color(p.routeColor),90f,312f,32f) }
}
