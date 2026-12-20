package com.wocami.wocanav

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.wocami.wocanav.data.CameraStatus
import com.wocami.wocanav.nav.*
import com.wocami.wocanav.ui.theme.*

private val qualities = listOf("Tiết kiệm", "Cân bằng", "Sắc nét")
private val levels = listOf("Rộng", "Chuẩn", "Gần")
private val positions = listOf("Mũi tên", "Chấm tròn", "Xe máy", "Ô tô")
private val colors = listOf("Xanh dương", "Xanh lá", "Tím", "Cam", "Đỏ")
private enum class Choice(val title: String, val labels: List<String>) {
    SIZE("Cỡ & vị trí", listOf("Mặc định", "Lớn", "Nhỏ")),
    INFO("Thông tin", listOf("Giờ", "Giờ đến", "Quãng đường")),
    LIGHT("Độ sáng", listOf("Theo đồng hồ", "Thấp", "Trung bình", "Cao")),
    HAND("Tay đeo", listOf("Thường", "Đảo chiều")),
    TURN("Mũi tên ở cua", listOf("Trắng", "Vàng", "Đen"))
}

@Composable
internal fun Customize(s: DisplaySettings, mirror: Mirror, save: (DisplaySettings) -> Unit,
                       go: (Screen) -> Unit, toast: (String) -> Unit) {
    var sheet by rememberSaveable { mutableStateOf<Choice?>(null) }
    Page {
        Header("Tùy chỉnh giao diện") { go(Screen.HOME) }
        BoxWithConstraints {
            val narrow = maxWidth < 345.dp
            val bandWidth = minOf(116.dp, maxWidth * .31f)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                BandPreview(mirror, bandWidth)
                Column(Modifier.weight(1f), Arrangement.spacedBy(9.dp)) {
                    @Composable fun category(icon: String, color: Color, title: String, sub: String, click: () -> Unit) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 59.dp).tap(onClick = click).face()
                            .padding(horizontal = if (narrow) 8.dp else 12.dp, vertical = 6.dp),
                            Arrangement.spacedBy(if (narrow) 6.dp else 9.dp), Alignment.CenterVertically) {
                            Tile(icon, color, if (narrow) 32 else 36)
                            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                                Text(title, style = heading(14))
                                Text(sub, style = body(13), color = Muted)
                            }
                            Glyph("chev", Muted, 15)
                        }
                    }
                    category("map", Accent, "Bản đồ", "${qualities[s.quality]} · ${levels[s.zoom]}") { go(Screen.MAP) }
                    category("size", Amber, Choice.SIZE.title, Choice.SIZE.labels[s.size]) { sheet = Choice.SIZE }
                    category("info", Color(0xff43776a), Choice.INFO.title, Choice.INFO.labels[s.info]) { sheet = Choice.INFO }
                    category("speed", Color(0xff873e4c), "Tốc độ", listOfNotNull("Tốc độ".takeIf { s.speed || s.limit },
                        "Camera".takeIf { s.camera }).joinToString(" · ").ifEmpty { "Đã tắt" }) { go(Screen.SPEED) }
                    category("sun", Color(0xff91693e), Choice.LIGHT.title, Choice.LIGHT.labels[s.light]) { sheet = Choice.LIGHT }
                    val first = s.patterns.turns.indexOfFirst { it > 0 }
                    category("vibrate", Color(0xff74658a), "Rung",
                        if (first < 0) "Đã tắt khi rẽ" else "Rẽ ${listOf(200,100,50)[first]} m") { go(Screen.VIBRATION) }
                    category("wrist", Color(0xff566997), Choice.HAND.title, Choice.HAND.labels[s.hand]) { sheet = Choice.HAND }
                }
            }
        }
        Action("Khôi phục mặc định", "reset", danger = true, outlined = true,
            modifier = Modifier.align(Alignment.CenterHorizontally)) {
            save(DisplaySettings())
            toast("Đã khôi phục mặc định")
        }
        Paper(padding = 8.dp) {
            LineRow("Loại xe & giọng nói", icon = "bike", onClick = { go(Screen.RIDE) })
            HorizontalDivider()
            LineRow("Thông báo & cuộc gọi", icon = "phone", onClick = { go(Screen.ALERTS) })
        }
    }
    sheet?.let { choice ->
        Options(choice.title, choice.labels, when (choice) {
            Choice.SIZE -> s.size
            Choice.INFO -> s.info
            Choice.LIGHT -> s.light
            Choice.HAND -> s.hand
            Choice.TURN -> s.turn
        }, { sheet = null }) {
            save(when (choice) {
                Choice.SIZE -> s.copy(size = it)
                Choice.INFO -> s.copy(info = it)
                Choice.LIGHT -> s.copy(light = it)
                Choice.HAND -> s.copy(hand = it)
                Choice.TURN -> s.copy(turn = it)
            })
        }
    }
}

@Composable
internal fun MapOptions(s: DisplaySettings, mirror: Mirror, save: (DisplaySettings) -> Unit, back: () -> Unit) {
    var turn by rememberSaveable { mutableStateOf(false) }
    Page(gap = 8.dp) {
        Header("Bản đồ", back)
        Box(Modifier.align(Alignment.CenterHorizontally)) { BandPreview(mirror, 40.dp, shortStrap = true) }
        @Composable fun setting(title: String, options: List<String>, index: Int, change: (Int) -> Unit) {
            Paper(padding = 7.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.width(96.dp).padding(start = 5.dp), style = heading(14))
                    Seg(options, index, change = change)
                }
            }
        }
        setting("Chất lượng", qualities, s.quality) { save(s.copy(quality = it)) }
        setting("Mức zoom", levels, s.zoom) { save(s.copy(zoom = it)) }
        Section("Trên bản đồ")
        Paper(padding = 9.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Đường đi", style = heading(14))
                Text(" · ${colors[s.color]}", color = Muted)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), Arrangement.SpaceBetween) {
                routeColors.forEachIndexed { i, value ->
                    val tint = Color(value)
                    Box(Modifier.size(40.dp).semantics { contentDescription = colors[i]; selected = s.color == i }
                        .tap(radius = 20.dp) { save(s.copy(color = i)) }
                        .drawBehind { if (i == s.color) {
                            drawCircle(tint, size.width / 2 + 5.dp.toPx())
                            drawCircle(Panel, size.width / 2 + 3.dp.toPx())
                        } }.background(tint, CircleShape),
                        contentAlignment = Alignment.Center) { if (s.color == i) Glyph("check", Panel) }
                }
            }
            LineRow("Mũi tên ở cua  ·  ${Choice.TURN.labels[s.turn]}", onClick = { turn = true }) {
                Spacer(Modifier.size(22.dp).background(Color(turnColors[s.turn]), CircleShape).border(1.dp, Strong, CircleShape))
                Glyph("chev", Muted, 17)
            }
            HorizontalDivider()
            Text("Kiểu bản đồ", Modifier.padding(vertical = 6.dp), style = heading(14))
            Seg(listOf("Sáng", "Tối", "Tự động theo giờ"), s.theme.ordinal, 1.95f) {
                save(s.copy(theme = MapTheme.entries[it]))
            }
        }
        Section("Biểu tượng vị trí")
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            puckKeys.forEachIndexed { i, key ->
                val active = s.position == i
                Box(Modifier.weight(1f).height(42.dp).tap { save(s.copy(position = i)) }
                    .face(Control, if (active) Depth.Inset else Depth.Button)
                    .border(if (active) 2.dp else 1.dp, if (active) Accent else Line, ButtonShape)
                    .semantics { contentDescription = positions[i]; selected = active }, contentAlignment = Alignment.Center) {
                    Glyph(key, if (active) Accent else Muted, 26)
                }
            }
        }
        Paper(padding = 8.dp, gap = 4.dp) {
            Toggle("Hiện bản đồ trên vòng", s.map, icon = "map") { save(s.copy(map = it)) }
            Seg(listOf("Theo hướng đi", "Bắc ở trên"), if (s.north) 1 else 0) { save(s.copy(north = it == 1)) }
            if (s.theme == MapTheme.AUTO) Text("Bản đồ tối từ 18:00 đến 06:00.", color = Muted, style = body(13))
            Text("OpenFreeMap · © OpenMapTiles · © OpenStreetMap contributors", color = Muted, style = body(13))
        }
    }
    if (turn) Options(Choice.TURN.title, Choice.TURN.labels, s.turn, { turn = false }) { save(s.copy(turn = it)) }
}

@Composable
internal fun SpeedOptions(s: DisplaySettings, cameras: CameraStatus, lastUpdate: String,
                          busy: Boolean, save: (DisplaySettings) -> Unit,
                          update: () -> Unit, back: () -> Unit, openHazards: () -> Unit = {},
                          extra: @Composable () -> Unit = {}) {
    var details by rememberSaveable { mutableStateOf(false) }
    Page(gap = 8.dp) {
        Header("Tốc độ & Camera", back)
        Paper {
            Toggle("Hiện giới hạn tốc độ", s.limit, icon = "limit") { save(s.copy(limit = it)) }
            HorizontalDivider()
            Toggle("Hiện tốc độ hiện tại", s.speed, icon = "speed") { save(s.copy(speed = it)) }
            HorizontalDivider()
            Toggle("Cảnh báo camera", s.camera, icon = "camera") { save(s.copy(camera = it)) }
        }
        Paper(gap = 5.dp) {
            LineRow("Báo quá tốc độ\nkhi vượt") {
                val thresholds = RideSettings.thresholds
                Stepper("+${s.threshold} km/h", thresholds.indexOf(s.threshold), thresholds.lastIndex) {
                    save(s.copy(threshold = thresholds[it]))
                }
            }
            HorizontalDivider()
            Text("Báo camera trước", style = body(14, FontWeight.Bold))
            val distances = listOf(300,500,800)
            Seg(distances.map { "$it m" }, distances.indexOf(s.warning)) { save(s.copy(warning = distances[it])) }
            if (s.warning == 600) Text("Đang dùng mốc 600 m đã lưu.", style = body(13), color = Muted)
        }
        Section("Nguồn dữ liệu camera")
        Paper {
            val names = mapOf("overpass" to "OpenStreetMap", "navbridge" to "NavBridge")
            names.forEach { (id, title) ->
                val count = "%,d".format(java.util.Locale.forLanguageTag("vi-VN"), cameras.counts[id] ?: 0)
                Toggle(title, id in s.origins, "$count điểm") {
                    save(s.copy(origins = if (it) s.origins + id else s.origins - id))
                }
                HorizontalDivider()
            }
            Text("Tự cập nhật hằng tuần qua Wi-Fi khi pin không yếu.", Modifier.padding(top = 6.dp),
                style = body(13), color = Muted)
            Text("Cập nhật lần cuối: $lastUpdate", Modifier.padding(vertical = 8.dp).align(Alignment.CenterHorizontally),
                style = body(14), color = Muted)
            Action(if (busy) "Đang cập nhật…" else "Cập nhật ngay", "refresh", enabled = !busy && s.origins.isNotEmpty(),
                modifier = Modifier.align(Alignment.CenterHorizontally), click = update)
            val failed = cameras.failed.intersect(s.origins)
            if (failed.isNotEmpty() && !busy) {
                Text("Chưa cập nhật được ${failed.joinToString { names.getValue(it) }}. Dữ liệu đã lưu được giữ nguyên.",
                    Modifier.padding(top = 8.dp), color = Muted, style = body(13))
            }
        }
        Paper(padding = 8.dp) {
            LineRow("Cảnh báo đường", icon = "light", onClick = openHazards)
            HorizontalDivider()
            LineRow("Chi tiết nguồn & giới hạn tốc độ", icon = "gear", onClick = { details = true })
        }
    }
    if (details) SoftSheet("Dữ liệu & cảnh báo", { details = false }) {
        if ("navbridge" in s.origins) SectionCard("Nguồn trong NavBridge") {
            Text("Vietmap và Waze chỉ dùng cá nhân. Sau khi bật thêm nguồn, chọn Cập nhật ngay để tải dữ liệu.",
                style = body(13), color = Muted)
            val sources = cameras.navSources.keys + personalSources + s.excludedNavSources
            PageItems(sources.sorted(), 5) { source ->
                val title = when (source) {
                    "vietmap" -> "Vietmap"
                    "waze" -> "Waze"
                    "osm" -> "OpenStreetMap"
                    else -> source
                }
                Toggle(title, source !in s.excludedNavSources, "${cameras.navSources[source] ?: 0} điểm") {
                    save(s.copy(excludedNavSources = if (it) s.excludedNavSources - source else s.excludedNavSources + source))
                }
            }
        }
        Paper {
            Toggle("Báo camera trước 600 m", s.warning == 600, "Mốc bổ sung") { save(s.copy(warning = if (it) 600 else 500)) }
        }
        extra()
    }
}

@Composable
internal fun Vibration(s: DisplaySettings, save: (DisplaySettings) -> Unit, test: (List<Int>) -> Unit, back: () -> Unit) {
    val patterns = s.patterns
    val labels = listOf("Không rung", "1 rung ngắn", "2 rung ngắn", "3 rung nhanh")
    var alert by rememberSaveable { mutableIntStateOf(-1) }
    Page {
        Header("Rung", back)
        Section("Trước khi rẽ")
        Paper {
            Column(Modifier.drawBehind {
                drawLine(Strong, androidx.compose.ui.geometry.Offset(22.dp.toPx(), size.height / 6),
                    androidx.compose.ui.geometry.Offset(22.dp.toPx(), size.height * 5 / 6), 4.dp.toPx())
            }) {
                listOf(200,100,50).forEachIndexed { i, metres ->
                    val count = patterns.turns[i]
                    Row(Modifier.fillMaxWidth().heightIn(min = 78.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).border(2.dp, if (i == 2) Accent else Strong, CircleShape)
                            .padding(3.dp).background(if (i == 2) Accent else Soft, CircleShape), contentAlignment = Alignment.Center) {
                            Glyph(if (i == 2) "turn" else "arrow", if (i == 2) Panel else Accent)
                        }
                        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                            Text("$metres m", style = heading(18))
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                repeat(count) { Spacer(Modifier.size(14.dp,5.dp).background(Accent, CircleShape)) }
                            }
                        }
                        Stepper("$count rung", count, 3) { n ->
                            save(s.copy(patterns = patterns.copy(turns = patterns.turns.toMutableList().apply { set(i,n) })))
                        }
                    }
                }
            }
        }
        Section("Cảnh báo")
        val titles = listOf("Camera", "Quá tốc độ")
        val values = listOf(patterns.camera, patterns.over)
        Paper {
            titles.forEachIndexed { i, title ->
                if (i > 0) HorizontalDivider()
                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Tile(if (i == 0) "camera" else "speed", if (i == 0) Amber else Red)
                    Row(Modifier.weight(1f).tap { alert = i }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Label(title, labels[values[i]], Modifier.weight(1f))
                        Glyph("chev", Muted, 14)
                    }
                    Action("Thử", "vibrate", enabled = values[i] > 0,
                        modifier = Modifier.semantics { contentDescription = "Thử rung · $title" }) { test(listOf(values[i])) }
                }
            }
        }
        Action("Thử rung khi rẽ", "vibrate", enabled = patterns.turns.any { it > 0 }, primary = true,
            modifier = Modifier.align(Alignment.CenterHorizontally)) { test(patterns.turns) }
        if (alert >= 0) Options(titles[alert], labels, values[alert], { alert = -1 }) {
            save(s.copy(patterns = if (alert == 0) patterns.copy(camera = it) else patterns.copy(over = it)))
        }
    }
}
