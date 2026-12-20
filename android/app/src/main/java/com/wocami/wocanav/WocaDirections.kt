package com.wocami.wocanav

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wocami.wocanav.nav.*
import com.wocami.wocanav.ui.theme.*

@Composable
internal fun WocaDirections(status: NavStatus, settings: DisplaySettings, theme: MapStyle, stop: () -> Unit) {
    val trip = status.trip ?: return
    val drive = status.drive
    val progress = trip.progress
    val g = progress?.guidance
    val arrived = progress?.arrived == true
    val dark = theme == MapStyle.DARK
    val text = if (dark) Raised else Ink
    val muted = if (dark) Line else Muted
    val accent = if (dark) Color(0xff93ceff) else Primary
    val card = if (dark) Modifier.background(Color(0xff202d36), CardShape)
        .border(1.dp, Color(0xff43535e), CardShape) else Modifier.face()
    var center by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().background(if (dark) Ink else Line)) {
        RouteMap(trip.routes, trip.selected, settings, theme, status.fix, true, center) {
            NavRuntime.selectRoute?.invoke(trip.routes[it])
        }
        Column(Modifier.naturalHeight().padding(12.dp), Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().then(card).padding(14.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Box(Modifier.size(64.dp).background(if (arrived) Green else Primary, CardShape),
                    contentAlignment = Alignment.Center) {
                    Glyph(if (trip.rerouting) "refresh" else g?.arrow ?: "arrow", Panel, 39)
                }
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    val title = when {
                        arrived -> ARRIVED
                        trip.rerouting -> REROUTING
                        trip.retry -> "Đang chờ thử lại"
                        status.fix == null || g == null -> "Đang chờ GPS"
                        else -> "${g.dist} ${g.unit}"
                    }
                    Text(title, style = heading(if (title.length > 10) 21 else 32), color = text)
                    Text(when {
                        trip.rerouting || trip.retry -> "Bạn đã đi lệch tuyến"
                        arrived || g == null -> trip.name
                        else -> g.street
                    }, style = body(17, FontWeight.Bold), color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            drive.hazard?.let { HazardChip(it) }
            if (progress?.next != null && !trip.rerouting && !trip.retry) {
                Row(Modifier.then(card).padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(7.dp),
                    Alignment.CenterVertically) {
                    Text("Sau đó", color = muted, style = body(14))
                    Glyph(progress.next.arrow, accent, 19)
                    Text(progress.next.street, color = text, style = body(14, FontWeight.Bold), maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
            }
            if (settings.camera) drive.camera?.let {
                Row(Modifier.background(Cream, CircleShape).padding(horizontal = 12.dp, vertical = 7.dp),
                    Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    Glyph("camera", Amber, 18)
                    Text("Camera ${it.metres} m", color = Amber, style = heading(14))
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).naturalHeight().padding(12.dp), Arrangement.spacedBy(12.dp)) {
            Row(Modifier.align(Alignment.End), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                BatteryPill(status.battery)
                RoundRecenter(Modifier) { center++ }
            }
            Column(Modifier.fillMaxWidth().then(card).padding(14.dp), Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (arrived) "Đã đến lúc ${g?.eta}" else durationText(progress?.seconds ?: trip.route.seconds.toInt()),
                            style = heading(23), color = accent)
                        val (d, u) = HanoiDrive.formatDistance(trip.route.metres)
                        Text(if (arrived) trip.name else "${g?.remain ?: "$d $u"}  ·  Đến lúc ${g?.eta ?: "—"}",
                            style = body(15, FontWeight.Bold), color = text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (settings.limit) {
                        Box(Modifier.size(48.dp).background(Panel, CircleShape).border(4.dp, Sign, CircleShape),
                            contentAlignment = Alignment.Center) {
                            Text(drive.limit?.let { (if (it.estimated) "~" else "") + it.value } ?: "—",
                                style = heading(18), color = Ink)
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    if (settings.speed) Column(Modifier.size(50.dp).background(if (drive.over) Sign else Primary, ButtonShape),
                        Arrangement.Center, Alignment.CenterHorizontally) {
                        Text(drive.speed?.toString() ?: "—", style = heading(21), color = Panel)
                        Text("km/h", style = body(12, FontWeight.Bold), color = Panel)
                    }
                }
                val warning = when {
                    arrived -> "Sẽ tự kết thúc sau 10 giây"
                    drive.motorway -> MOTORWAY_ALERT
                    drive.over -> "Bạn đang vượt tốc độ"
                    status.simulation -> "Mô phỏng · ${trip.name}"
                    else -> trip.name
                }
                Text(warning, color = if (drive.over || drive.motorway) if (dark) Color(0xffffabab) else Red else muted,
                    style = body(14), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Action("Kết thúc", "stop", danger = true, primary = true, wide = true, click = stop)
            }
        }
    }
}

@Composable
private fun RoundRecenter(modifier: Modifier, click: () -> Unit) {
    Box(modifier) { RoundAction("arrow", "Về vị trí của tôi", Primary, 48, click) }
}
