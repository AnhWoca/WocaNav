package com.wocami.wocanav

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.wocami.wocanav.nav.*
import com.wocami.wocanav.protocol.BandSession
import com.wocami.wocanav.ui.theme.*

internal data class DeviceUi(
    val status: NavStatus, val mirror: Mirror, val checks: Map<PhoneItem, Boolean>,
    val keySaved: Boolean, val app: AppState,
    val signal: String? = null, val firmware: String? = null
) {
    val connected get() = status.connection == BandSession.State.Authenticated
    val installed get() = status.apps?.find { it.id == BAND_APP_ID }
}

@Composable
private fun StatusCard(d: DeviceUi, extended: Boolean, onLink: () -> Unit, open: () -> Unit) {
    val active = d.status.serviceActive && d.status.connection != BandSession.State.Failed
    val tint = if (d.connected) Green else if (active) Amber else Muted
    Paper(padding = 8.dp) {
        Row(Modifier.fillMaxWidth().tap(onClick = open), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Box(Modifier.width(60.dp), contentAlignment = Alignment.Center) {
                BandPreview(d.mirror, if (extended) 39.dp else 32.dp, shortStrap = true)
            }
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Text("Xiaomi Smart Band 10", style = heading(15))
                Crossfade(Triple(d.connected, tint, d.status.hint.ifEmpty { stateLabel(d.status.connection) }),
                    label = "connection") { (connected, color, hint) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Spacer(Modifier.size(8.dp).background(color, CircleShape))
                        Text(if (connected) "Đã kết nối" else hint, color = color, style = body(13, FontWeight.Bold),
                            maxLines = if (extended) 2 else 1, overflow = TextOverflow.Ellipsis)
                        if (connected) BatteryPill(d.status.battery)
                    }
                }
                if (extended && (d.signal != null || d.firmware != null)) {
                    Text(listOfNotNull(d.signal, d.firmware?.let { "Phiên bản $it" }).joinToString(" · "), color = Muted)
                }
                Action(if (active) "Ngắt kết nối" else "Kết nối", enabled = d.status.install?.active != true,
                    outlined = active, click = onLink)
            }
            if (!extended) Glyph("chev", Muted, 18)
        }
    }
}

@Composable
private fun PhoneChecks(d: DeviceUi, enable: (PhoneItem) -> Unit) {
    Section("Quyền & chạy nền (HyperOS)")
    Paper(padding = 0.dp) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            val items = listOf(PhoneItem.LOCATION to "Truy cập vị trí", PhoneItem.NEARBY to "Thiết bị ở gần",
                PhoneItem.AUTOSTART to "Tự khởi chạy", PhoneItem.UNRESTRICTED to "Chạy nền không giới hạn")
            items.forEachIndexed { i, (item, title) ->
                if (i != 0) HorizontalDivider()
                val ok = d.checks[item] == true
                LineRow(title, icon = if (ok) "tick" else "warn", color = if (ok) Green else Amber, minHeight = 40,
                    onClick = { enable(item) }) {
                    Text(if (ok) "Đã bật" else "Cần bật", color = if (ok) Muted else Amber, style = body(14))
                }
            }
        }
    }
}

@Composable
internal fun Home(d: DeviceUi, missing: GuideStep?, go: (Screen) -> Unit, onLink: () -> Unit,
                  start: (String) -> Unit, enable: (PhoneItem) -> Unit, guide: (GuideStep) -> Unit,
                  places: PlaceBook = PlaceBook(), choose: (Destination) -> Unit = {},
                  pin: (Destination, Boolean) -> Unit = { _, _ -> }, notice: (String) -> Unit = {},
                  woca: Boolean = true, source: (Boolean) -> Unit = {}) {
    var destination by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    fun search() {
        focus.clearFocus()
        if (destination.isNotBlank()) start(destination.trim())
    }
    fun shortcut(place: Destination?, label: String) {
        if (place != null) choose(place)
        else notice("Nhấn giữ một địa điểm gần đây để đặt làm $label.")
    }
    var details by rememberSaveable { mutableStateOf(false) }
    val input = remember { MutableInteractionSource() }
    Page(8.dp) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(0.dp)) {
                Text("Xin chào!", style = heading(17))
                Text("Hôm nay bạn đi đâu?", color = Muted)
            }
            RoundAction("gear", "Cài đặt", Accent) { go(Screen.SETTINGS) }
        }
        StatusCard(d, false, onLink) { go(Screen.CONNECT) }
        if (missing != null) Row(Modifier.fillMaxWidth().tap(radius = CardRadius) { guide(missing) }.background(Cream, CardShape)
            .heightIn(min = 40.dp).padding(horizontal = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Glyph("warn", Amber)
            Text("Bước ${missing.ordinal + 1} · ${missing.title}", Modifier.weight(1f), style = body(13, FontWeight.Bold))
            Glyph("chev", Amber, 17)
        }
        Section("Nguồn dẫn đường")
        Seg(listOf("Maps", "Woca Maps"), if (woca) 1 else 0) { source(it == 1) }
        Row(Modifier.fillMaxWidth().feedback(input, 18.dp).face(18.dp, Depth.Inset)
            .heightIn(min = 40.dp).padding(start = 13.dp), Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
            Glyph("search", Accent, 17)
            BasicTextField(destination, { destination = it }, Modifier.weight(1f).heightIn(min = 40.dp).semantics { contentDescription = "Điểm đến" },
                interactionSource = input, textStyle = body(14).copy(color = Ink), singleLine = true, cursorBrush = SolidColor(Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
                decorationBox = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (destination.isBlank()) Text("Bạn muốn đi đâu?", style = body(14), color = Muted)
                        field()
                    }
                })
            Box(Modifier.size(40.dp).semantics { contentDescription = "Tìm kiếm" }.tap { search() }, contentAlignment = Alignment.Center) { Glyph("pin", Accent, 18) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Action("Nhà ở", "home", outlined = true, chip = true, fill = true, modifier = Modifier.weight(1f)) { shortcut(places.home, "Nhà") }
            Action("Công ty", "work", outlined = true, chip = true, fill = true, modifier = Modifier.weight(1f)) { shortcut(places.work, "Công ty") }
            Action("Trạm xăng", "petrol", outlined = true, chip = true, fill = true, modifier = Modifier.weight(1f)) { start("cây xăng") }
        }
        RecentPlaces(places, choose, pin)
        Action(if (d.status.running) "Đang dẫn đường" else "Bắt đầu dẫn đường", "arrow", primary = true, wide = true) {
            start(destination)
        }
        val drive = d.status.drive
        Section(if (d.status.simulation) if (d.status.trip == null) "Mô phỏng · Hà Nội" else "Mô phỏng" else "Hành trình")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val stats = listOf(
                Triple("speed","Tốc độ",drive.speed?.let { "$it km/h" } ?: "—"),
                Triple("limit",if (drive.limit?.estimated == true) "Giới hạn ước tính" else "Giới hạn",drive.limit?.let { "${it.value} km/h" } ?: "—"),
                Triple("camera","Camera",drive.camera?.let { "${it.metres} m" } ?: "—"),
                Triple("band","Vòng",if (d.connected) "Đã kết nối" else "Chưa kết nối"))
            stats.chunked(2).forEach { pair ->
                Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(Space.gap)) {
                    pair.forEach { (icon,title,value) ->
                        val tint = when (icon) { "speed" -> if (drive.over) Red else Accent; "limit" -> Red; "camera" -> Amber; else -> if (d.connected) Green else Muted }
                        Paper(Modifier.weight(1f).fillMaxHeight(), padding = 5.dp) {
                            Row(Modifier.heightIn(min = 30.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
                                Tile(icon, tint, 26)
                                Column(Modifier.weight(1f)) {
                                    Text(title, style = body(13, FontWeight.SemiBold))
                                    Text(value, style = body(13, FontWeight.Bold), color = tint)
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Action("Chi tiết", "info") { details = true }
            Action("Hướng dẫn", "flag") { guide(GuideStep.KEY) }
        }
    }
    if (details) SoftSheet("Hành trình", { details = false }) {
        DriveWarnings(d.status)
        if (d.status.running) d.status.drive.guidance?.let {
            Text("${it.dist} ${it.unit} · ${it.street}", style = body(14, FontWeight.Bold), maxLines = 3)
        }
        if (woca) Text("Tuyến xe máy · Valhalla · © OpenStreetMap", color = Muted)
        else Text(MAPS_MODE_HINT, color = Muted)
        PhoneChecks(d,enable)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentPlaces(book: PlaceBook, choose: (Destination) -> Unit, pin: (Destination, Boolean) -> Unit) {
    var selected by remember { mutableStateOf<Destination?>(null) }
    var all by rememberSaveable { mutableStateOf(false) }
    @Composable fun entry(place: Destination) {
        val source = remember { MutableInteractionSource() }
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).feedback(source).combinedClickable(
            interactionSource = source, indication = null, onClick = { all = false; choose(place) },
            onLongClickLabel = "Đặt làm Nhà hoặc Công ty", onLongClick = { selected = place }),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Glyph("history", Accent, 18)
            Column(Modifier.weight(1f)) {
                Text(place.name, style = body(13, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = place.address.ifBlank { place.coordinates.orEmpty() }
                if (sub.isNotBlank() && sub != place.name) Text(sub, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Glyph("chev", side = 16)
        }
    }
    Section("Địa điểm gần đây")
    Paper(padding = 0.dp) {
        Row(Modifier.padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            if (book.recent.isEmpty()) LineRow("Chưa có địa điểm", "Chia sẻ từ Maps hoặc tìm kiếm ở trên.", "history", end = {})
            else Box(Modifier.weight(1f)) { entry(book.recent.first().destination) }
            if (book.recent.size > 1) LinkButton({ all = true }) { Text("Tất cả (${book.recent.size})") }
        }
    }
    if (all) SoftSheet("Địa điểm gần đây", { all = false }) {
        Column { book.recent.forEach { entry(it.destination) } }
    }
    selected?.let { place ->
        Options(place.name, listOf("Đặt làm Nhà", "Đặt làm Công ty"), -1,
            dismiss = { selected = null }) { pin(place, it == 0) }
    }
}

@Composable
internal fun DriveWarnings(status: NavStatus) {
    val drive = status.drive
    if (drive.motorway) Text(MOTORWAY_ALERT, color = Red, style = body(15, FontWeight.Bold))
    if (drive.over) Text("Vượt ngưỡng cảnh báo (+${drive.threshold} km/h)", color = Red)
    if (status.running && status.fix == null) Text("Đang chờ vị trí GPS", color = Muted)
    else if (status.running && status.fix?.bearing == null) Text("Chưa có hướng đi để kiểm tra camera", color = Muted)
}

@Composable
internal fun Connection(d: DeviceUi, go: (Screen) -> Unit, onLink: () -> Unit, guide: (GuideStep) -> Unit,
                        enable: (PhoneItem) -> Unit, install: () -> Unit, launch: () -> Unit, remove: () -> Unit,
                        explainKey: () -> Unit = { guide(GuideStep.KEY) }, devices: @Composable () -> Unit = {}) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    var paired by rememberSaveable { mutableStateOf(false) }
    Page(8.dp) {
        Header("Kết nối") { go(Screen.HOME) }
        StatusCard(d, true, onLink) { guide(GuideStep.BAND) }
        val busy = d.status.install?.active == true
        Paper(padding = 8.dp, gap = 4.dp) {
            val app = d.installed
            Text(when {
                app != null -> "Chỉ đường${app.versionCode?.let { " v$it" }.orEmpty()} trên vòng"
                d.app == AppState.MISSING -> "Chưa cài Chỉ đường trên vòng"
                d.app == AppState.NO_BUNDLE -> "Không có bản cài đi kèm"
                else -> "Chỉ đường trên vòng"
            }, Modifier.align(Alignment.CenterHorizontally), style = heading(16))
            d.status.install?.let {
                if (it.active) SoftProgress(it.percent / 100f)
                Text(it.result ?: "Đang gửi · ${it.percent}%", color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            val idle = d.status.install == null
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Action(if (app == null) "Cài đặt" else "Cập nhật", "refresh".takeIf { idle },
                    fill = true, modifier = Modifier.weight(1f),
                    enabled = d.connected && !busy && d.app !in listOf(AppState.WAITING, AppState.NO_BUNDLE), click = install)
                Action("Khởi chạy", "play".takeIf { idle }, fill = true, modifier = Modifier.weight(1f),
                    enabled = d.connected && app != null && !busy, click = launch)
                Action("Gỡ bỏ", "trash".takeIf { idle }, danger = true, outlined = true,
                    fill = true, modifier = Modifier.weight(1f),
                    enabled = d.connected && app != null && app.canRemove != false && !busy) { confirm = true }
            }
        }
        PhoneChecks(d, enable)
        Paper(padding = 0.dp) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                LineRow("Khóa xác thực", if (d.keySaved) "Đã lưu, mã hóa" else "Chưa có khóa", "key", Accent) {
                    if (d.keySaved) Action("Đổi khóa") { guide(GuideStep.KEY) }
                    else Action("Xem hướng dẫn", primary = true, click = explainKey)
                }
            }
        }
        Paper(padding = 6.dp) {
            LineRow("Thiết bị đã ghép đôi", icon = "link", onClick = { paired = true })
            HorizontalDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) { LineRow("Hướng dẫn", icon = "info", onClick = { guide(GuideStep.KEY) }) }
                Box(Modifier.weight(1f)) { LineRow("Kỹ thuật", icon = "gear", onClick = { go(Screen.DEBUG) }) }
            }
        }
    }
    if (paired) SoftSheet("Kết nối Bluetooth", { paired = false }, fromRight = true) { devices() }
    if (confirm) SoftSheet("Gỡ Chỉ đường khỏi vòng?", { confirm = false }) { close ->
        Actions {
            Action("Hủy", outlined = true, click = close)
            Action("Gỡ khỏi vòng", danger = true) { close(); remove() }
        }
    }
}
