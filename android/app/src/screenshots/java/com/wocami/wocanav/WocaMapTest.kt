package com.wocami.wocanav

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wocami.wocanav.nav.*
import com.wocami.wocanav.ui.theme.*
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalTime
import kotlin.math.*

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w394dp-h853dp-mdpi")
class WocaMapTest {
    @get:Rule val compose = createComposeRule()
    private val out = File("../design/screenshots/wocamap").apply { mkdirs() }
    private val routes by lazy {
        Valhalla.parse(javaClass.getResourceAsStream("/valhalla-hcm.json")!!.bufferedReader().use { it.readText() })
    }
    private val place = Destination("Công trường Công xã Paris", "Bến Nghé, TP. Hồ Chí Minh", Point(10.7798, 106.699))
    private val measured = mutableListOf<Pair<Int, Int>>()

    private fun render(content: @Composable () -> Unit) {
        compose.setContent {
            CompositionLocalProvider(LocalFitObserver provides { h, max -> measured.add(h to max) },
                LocalMapFixture provides { scene -> LocalTiles(scene) }) {
                WocaTheme { content() }
            }
        }
    }

    private fun capture(name: String, dialog: Boolean = false) {
        compose.waitForIdle()
        val root = if (dialog) compose.onNode(isDialog()) else compose.onRoot()
        val size = root.fetchSemanticsNode().size
        assertEquals(394, size.width)
        assertEquals(853, size.height)
        val vertical = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        compose.onAllNodes(vertical, useUnmergedTree = true).fetchSemanticsNodes().forEach {
            assertEquals(0f, it.config[SemanticsProperties.VerticalScrollAxisRange].maxValue(), 0f)
        }
        assertTrue(measured.isNotEmpty() && measured.all { it.first <= it.second })
        if (!dialog) assertTrue(measured.takeLast(2).sumOf { it.first } <= 797)
        root.captureRoboImage(File(out, "$name.png").absolutePath)
    }

    @Test fun confirmation() {
        render {
            PhonePreview(Screen.HOME)
            DestinationSheet(ShareRequest(place), routes.first().points.first(), false, null, {},
                TripPreview(place, routes), woca = true, navigate = {}) {}
        }
        compose.onNodeWithText("Dẫn đường bằng Woca Maps").assertIsDisplayed()
        compose.onNodeWithText("Mở bằng Maps").assertIsDisplayed()
        capture("confirmation", true)
    }

    @Test fun navigation() {
        val state = mutableStateOf("light")
        render {
            val name = state.value
            val theme = if (name == "dark") MapStyle.DARK else MapStyle.LIGHT
            val route = routes.first()
            val last = name == "arrival"
            val rerouting = name == "rerouting"
            val onRoad = route.sample(if (last) route.length else route.offsets[56] - 120, 0)
            val fix = if (rerouting) onRoad.copy(point = onRoad.point.copy(lng = onRoad.point.lng + .0007)) else onRoad
            val nav = Navigator(route)
            val now = LocalTime.of(14, 38)
            nav.update(onRoad, now)
            val progress = nav.update(fix, now)
            val status = NavStatus(running = true, fix = fix, drive = DriveState(progress.guidance, fix.speed, Limit(50)),
                battery = BandBattery(82, false, 0),
                trip = ActiveTrip(routes, 0, place.name, progress, rerouting))
            Box(Modifier.fillMaxSize().background(if (theme == MapStyle.DARK) Ink else Bg)
                .padding(top = 32.dp, bottom = 24.dp)) {
                WocaDirections(status, DisplaySettings(), theme) {}
            }
        }
        for (name in listOf("light", "dark", "arrival", "rerouting")) {
            compose.runOnIdle { state.value = name }
            compose.onNodeWithText("Kết thúc").assertIsDisplayed()
            compose.onNodeWithText("82%").assertIsDisplayed()
            if (name == "arrival") compose.onNodeWithText(ARRIVED).assertIsDisplayed()
            if (name == "rerouting") compose.onNodeWithText(REROUTING).assertIsDisplayed()
            capture(name)
        }
    }
}

// Road, park, water and building outlines from OpenFreeMap 20261214_190122_pt,
// z14 tiles 13047–13048 / 7698, © OpenStreetMap contributors (ODbL).
private data class Feature(val layer: String, val label: String, val points: List<Offset>)

private fun Point.xy() = Offset((((lng + 180) * 16384 / 360 - 13048) * 4096).toFloat(),
    (((1 - asinh(tan(Math.toRadians(lat))) / PI) * 8192 - 7698) * 4096).toFloat())

@Composable
private fun LocalTiles(scene: MapScene) {
    val features = remember {
        val rows = JSONArray(File("src/screenshots/resources/hcm-map.json").readText())
        List(rows.length()) { i ->
            val row = rows.getJSONArray(i)
            val coords = row.getJSONArray(2)
            Feature(row.getString(0), row.getString(1), List(coords.length() / 2) { j ->
                Offset(coords.getInt(2*j).toFloat(), coords.getInt(2*j+1).toFloat())
            })
        }.sortedBy { "bgwsrn".indexOf(it.layer) }
    }
    Canvas(Modifier.fillMaxSize()) {
        val dark = scene.theme == MapStyle.DARK
        fun tone(light: Long, night: Long) = Color(if (dark) night else light)
        drawRect(tone(0xffeef0ef, 0xff172028))
        val points = scene.routes.flatMap { r -> r.points.map { it.xy() } }
        val min = Offset(points.minOf { it.x }, points.minOf { it.y })
        val max = Offset(points.maxOf { it.x }, points.maxOf { it.y })
        val centerPoint = scene.fix?.point?.xy() ?: (min + max) / 2f
        val angle = -Math.toRadians(scene.fix?.bearing ?: 0.0)
        val scale = if (scene.navigating) .707f else min((size.width - 52) / (max.x - min.x), (size.height - 52) / (max.y - min.y))
        fun project(p: Offset): Offset {
            val (x,y) = (p - centerPoint) * scale
            return center + Offset((x*cos(angle) - y*sin(angle)).toFloat(), (x*sin(angle) + y*cos(angle)).toFloat())
        }
        fun path(pts: List<Offset>) = Path().apply {
            pts.forEachIndexed { i, p ->
                val q = project(p)
                if (i == 0) moveTo(q.x, q.y) else lineTo(q.x, q.y)
            }
        }
        val labels = mutableListOf<Offset>()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = if (scene.navigating) 11f else 9f
            color = tone(0xff68737c, 0xff9ba9b8).toArgb()
            textAlign = Paint.Align.CENTER
        }
        for (feature in features) {
            val pts = feature.points
            when (feature.layer) {
                "b" -> if (scene.navigating) drawPath(path(pts), tone(0xffe0e5e5, 0xff202b35))
                "g" -> drawPath(path(pts), tone(0xffcde5ce, 0xff233f39))
                "w" -> drawPath(path(pts), tone(0xffb8dcea, 0xff183c50))
                "s", "r" -> {
                    val w = if (feature.layer == "r") 11f else 6f
                    drawPath(path(pts), tone(0xffffffff, 0xff394854), style = Stroke(if (scene.navigating) w else w / 4))
                }
                "n" -> {
                    val a = project(pts.first())
                    val b = project(pts.last())
                    val mid = (a + b) / 2f
                    if (mid.x !in 15f..size.width-15 || mid.y !in 0f..size.height ||
                        (a-b).getDistance() < paint.measureText(feature.label) || labels.any { (it-mid).getDistance() < 72 }) continue
                    labels += mid
                    val rotation = Math.toDegrees(atan2((b.y-a.y).toDouble(), (b.x-a.x).toDouble()))
                    drawContext.canvas.nativeCanvas.apply {
                        save()
                        rotate(((rotation + 270) % 180 - 90).toFloat(), mid.x, mid.y)
                        drawText(feature.label, mid.x, mid.y + 3f, paint)
                        restore()
                    }
                }
            }
        }
        val color = Color(scene.color)
        val route = scene.routes[scene.selected]
        for (r in scene.routes) if (r !== route) drawPath(path(r.points.map { it.xy() }),
            Color(0xff929ca9), style = Stroke(6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val line = path(route.points.map { it.xy() })
        drawPath(line, Color.White, style = Stroke(10f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(line, color, style = Stroke(6.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        fun dot(at: Offset, tint: Color, radius: Float) {
            drawCircle(Color.White, radius + 3, at)
            drawCircle(tint, radius, at)
        }
        dot(project(route.points.last().xy()), Color(0xffbb3c50), 7f)
        if (scene.navigating) {
            drawCircle(color.copy(alpha = .23f), 23f)
            dot(center, color, 10f)
        } else dot(project(route.points.first().xy()), color, 5f)
    }
}
