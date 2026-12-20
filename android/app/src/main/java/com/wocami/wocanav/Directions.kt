package com.wocami.wocanav

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.wocami.wocanav.nav.*
import com.wocami.wocanav.ui.theme.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

private fun Guidance.instruction(): String {
    val turn = when (arrow) {
        "left" -> "Rẽ trái"
        "right" -> "Rẽ phải"
        "slight-left" -> "Chếch trái"
        "slight-right" -> "Chếch phải"
        "u-turn" -> "Quay đầu"
        "arrive" -> "Đã đến nơi"
        "roundabout" -> "Vòng xoay"
        else -> "Đi thẳng"
    }
    return when {
        street.isBlank() -> turn
        MapsParser.keyword(street) != null -> street
        arrow in listOf("left", "right", "slight-left", "slight-right") -> "$turn vào $street"
        else -> "$turn · $street"
    }
}

@Composable
private fun RoadMap(s: DisplaySettings, mirror: Mirror, simulation: Boolean) {
    if (mirror.sample) {
        Image(painterResource(R.drawable.sample_city), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        return
    }
    val context = LocalContext.current.applicationContext
    val style = mirror.payload.theme
    val map by produceState<android.graphics.Bitmap?>(null, style, s, simulation) {
        value = null
        var renderer: BandMapRenderer? = null
        var course = 0.0
        // Finish the current snapshot even if GPS updates faster than tiles arrive.
        NavRuntime.status.map { it.fix }.distinctUntilChanged().conflate().collect { fix ->
            if (fix == null) {
                value = null
                return@collect
            }
            try {
                val camera = MapCamera.from(fix, course)
                course = camera.bearing
                val engine = renderer ?: BandMapRenderer(context, style, HanoiDrive.points.takeIf { simulation },
                    s, 540, 1200).also { renderer = it }
                value = engine.snapshot(s.cameraFor(camera), fix.point)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                NavRuntime.warn("Bản đồ điện thoại: ${e.message}")
                renderer = null
                value = null
                delay(5000)
            }
        }
    }
    map?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
}

@Composable
internal fun Directions(status: NavStatus, s: DisplaySettings, mirror: Mirror, destination: String,
                        stop: () -> Unit) {
    val drive = status.drive
    val guidance = drive.guidance
    val dark = mirror.payload.theme == MapStyle.DARK
    BoxWithConstraints(Modifier.fillMaxSize().background(if (dark) Ink else Line)) {
        RoadMap(s,mirror,status.simulation)
        val small = maxHeight < 640.dp
        Column(Modifier.naturalHeight().padding(16.dp), Arrangement.spacedBy(10.dp)) {
            Paper {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(if (small) 52.dp else 68.dp).background(Blue, CardShape), contentAlignment = Alignment.Center) {
                        Glyph(guidance?.arrow ?: "straight", Panel, if (small) 32 else 42)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(guidance?.let { "${it.dist} ${it.unit}".trim().ifEmpty { "Maps" } } ?: "Maps",
                            style = heading(if (guidance == null || small) 22 else 32))
                        Text(guidance?.instruction() ?: "Đang chờ chỉ đường", style = body(18, FontWeight.Bold),
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            drive.hazard?.let { HazardChip(it) }
        }
        if (status.fix != null || mirror.sample) {
            Box(Modifier.align(Alignment.Center).size(66.dp).background(Blue.copy(.2f), CircleShape).padding(6.dp)
                .softShadow(27.dp).background(Panel, CircleShape), contentAlignment = Alignment.Center) {
                Glyph(mirror.payload.puck, Color(mirror.payload.routeColor), 35,
                    Modifier.rotate(if (s.north) mirror.bearing else if (mirror.sample) 22f else 0f))
            }
        }
        mirror.payload.visibleCamera?.let {
            Row(Modifier.align(Alignment.Center).offset(y = (-61).dp).background(Color(0xf0182131), CircleShape)
                .padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Glyph("camera", CameraGold, 19)
                Text("Camera ${it.metres} m", color = Panel, style = body(15, FontWeight.Bold))
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).naturalHeight()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (small) 8.dp else 24.dp), Arrangement.End, Alignment.Bottom) {
                Column(Modifier.face().padding(10.dp),
                    Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                    BandPreview(mirror, if (small) 34.dp else 60.dp)
                    Text("Trên vòng", style = body(14, FontWeight.Bold))
                    BatteryPill(status.battery)
                }
            }
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .padding(horizontal = 16.dp).padding(top = 8.dp, bottom = if (small) 12.dp else 20.dp),
                Arrangement.spacedBy(if (small) 6.dp else 12.dp)) {
                Spacer(Modifier.align(Alignment.CenterHorizontally).size(48.dp, 5.dp).background(Line, CircleShape))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    listOf(guidance?.eta to "Giờ đến", guidance?.remain to "Còn lại").forEach { (value,label) ->
                        Column(Modifier.weight(1f)) {
                            Text(value?.takeIf(String::isNotBlank) ?: "—", style = heading(if (value.orEmpty().length > 7) 19 else 24))
                            Text(label, color = Muted, style = body(14))
                        }
                    }
                    if (s.limit) Box(Modifier.size(46.dp).border(4.dp, Sign, CircleShape), contentAlignment = Alignment.Center) {
                        Text(drive.limit?.let { (if (it.estimated) "~" else "") + it.value } ?: "—", style = heading(18))
                    }
                    if (s.speed) Column(Modifier.size(46.dp).background(if (drive.over) Sign else Blue, ButtonShape),
                        Arrangement.Center, Alignment.CenterHorizontally) {
                        Text(drive.speed?.toString() ?: "—", style = heading(20), color = Panel)
                        Text("km/h", style = body(13, FontWeight.Bold), color = Panel)
                    }
                }
                DriveWarnings(status)
                Text(when {
                    status.simulation -> "Mô phỏng · Hà Nội"
                    destination.isNotBlank() -> destination
                    else -> guidance?.street?.ifBlank { null } ?: "Maps"
                }, style = body(15), color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Action("Dừng", "stop", danger = true, primary = true, wide = true, click = stop)
            }
        }
    }
}
