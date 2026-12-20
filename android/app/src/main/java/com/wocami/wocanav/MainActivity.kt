package com.wocami.wocanav

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.wocami.wocanav.band.ACTION_SET_CLOCK
import com.wocami.wocanav.nav.HazardKind
import com.wocami.wocanav.nav.MapTheme
import com.wocami.wocanav.nav.Vehicle
import com.wocami.wocanav.protocol.BandSession
import com.wocami.wocanav.ui.theme.*
import java.time.ZonedDateTime

class MainActivity : ComponentActivity() {
    private companion object {
        var launched = false
    }

    private val vm: MainViewModel by viewModels()
    private var skipAutoStart = false

    override fun onStart() {
        super.onStart()
        if (!skipAutoStart) NavService.ensureLink(this)
        skipAutoStart = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        val welcome = !launched && savedInstanceState == null && intent.action == Intent.ACTION_MAIN
        launched = true
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        setContent {
            WocaTheme {
                var showWelcome by remember { mutableStateOf(welcome) }
                Box {
                    NavigationScreen(vm)
                    if (showWelcome) Welcome { showWelcome = false }
                }
            }
        }
        if (savedInstanceState == null) handleIntent(intent)
    }

    override fun onDestroy() {
        VietnameseSpeech.release(this)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        if (BuildConfig.DEBUG && intent.hasExtra("simHazard")) {
            val key = intent.getStringExtra("simHazard")
            HazardKind.entries.find { it.key == key }?.let {
                NavService.hazardRequested = it
                NavRuntime.record("Đặt mô phỏng ${it.label.lowercase()} phía trước 300 m")
            }
        }
        when {
            BuildConfig.DEBUG && intent.getBooleanExtra("simCamera", false) -> {
                if (intent.hasExtra("simSpeed")) NavService.simSpeed = intent.getIntExtra("simSpeed", 30).coerceIn(0, 120)
                NavService.plantRequested = true
                NavRuntime.record("Đặt camera mô phỏng phía trước 400 m")
            }
            BuildConfig.DEBUG && intent.hasExtra("simSpeed") && !intent.hasExtra("routeTo") -> {
                NavService.simSpeed = intent.getIntExtra("simSpeed", 30).coerceIn(0, 120)
                NavRuntime.record("Tốc độ mô phỏng: ${NavService.simSpeed} km/h")
            }
            BuildConfig.DEBUG && intent.hasExtra("routeTo") -> {
                if (intent.hasExtra("simFrom")) NavService.simFrom =
                    MapsShare.coordinates(intent.getStringExtra("simFrom").orEmpty())
                if (intent.hasExtra("simSpeed")) NavService.simSpeed = intent.getIntExtra("simSpeed", 30).coerceIn(0, 120)
                val point = MapsShare.coordinates(intent.getStringExtra("routeTo").orEmpty())
                if (point != null) vm.places.routeTo(point, intent.getBooleanExtra("simulateRoute", false))
                else NavRuntime.record("routeTo cần vĩ độ,kinh độ hợp lệ.")
            }
            BuildConfig.DEBUG && intent.getBooleanExtra("simulateRoute", false) -> {
                val trip = NavRuntime.status.value.trip
                if (trip != null) {
                    val target = Destination(trip.name, point = trip.route.points.last())
                    NavService.navigate(this, TripPreview(target, trip.routes, trip.selected), simulate = true)
                } else NavRuntime.record("Hãy nhập routeTo hoặc mở một tuyến WocaNav trước khi mô phỏng.")
            }
            BuildConfig.DEBUG && intent.hasExtra("shareText") ->
                vm.places.receive(intent.getStringExtra("shareText").orEmpty(), debug = true)
            intent.action == Intent.ACTION_SEND && intent.type == "text/plain" ->
                vm.places.receive(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty(),
                    subject = intent.getStringExtra(Intent.EXTRA_SUBJECT))
            intent.action == Intent.ACTION_VIEW -> vm.places.receive(intent.dataString.orEmpty())
            else -> handleDebugIntent(intent)
        }
    }

    /**
     * Debug builds only: `adb shell am start -n com.wocami.wocanav/.MainActivity --ez connect true`
     * connects without touching the screen (HyperOS blocks adb input injection).
     * `--ez disconnect true` closes the connection.
     * `--ez setClock true` resends the phone time to the authenticated band.
     * `--ez battery true` reads the band battery and logs the reply under WocaNav.
     */
    private fun handleDebugIntent(intent: Intent?) {
        if (intent == null || !BuildConfig.DEBUG) return
        intent.getStringExtra("say")?.let {
            VietnameseSpeech.acquire(this, this)
            VietnameseSpeech.say(it)
        }
        if (intent.getBooleanExtra("updateCameras", false)) vm.updateCameras()
        if (intent.getBooleanExtra("guide", false)) vm.showGuide(GuideStep.KEY)
        intent.getStringExtra("mapTheme")?.let { value ->
            MapTheme.entries.find { it.name.equals(value, ignoreCase = true) }?.let {
                MapSettings.debugOverride = it
            } ?: NavRuntime.record("mapTheme cần là light, dark hoặc auto")
        }
        if (intent.getBooleanExtra("stop", false) || intent.getBooleanExtra("disconnect", false)) {
            skipAutoStart = !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
            vm.disconnect()
            return
        }
        intent.getStringExtra("testNotify")?.let { text ->
            NavRuntime.alerts.message(AlertSettings.ZALO, "Zalo", "Zalo test", text, null,
                ZonedDateTime.now(), SystemClock.elapsedRealtime(), suppressed = false)
        }
        intent.getStringExtra("testNotifyIcon")?.trim()?.takeIf { it.isNotEmpty() }?.let { pkg ->
            val name = AlertSettings(this).label(pkg) ?: pkg
            NavRuntime.alerts.message(pkg, name, "Thử biểu tượng", "Thông báo thử từ $name", null,
                ZonedDateTime.now(), SystemClock.elapsedRealtime(), suppressed = false)
        }
        if (intent.getBooleanExtra("testCall", false))
            NavRuntime.alerts.incoming(BandAlerts.Source.TEST, "Nguyễn Văn A", "")
        if (intent.getBooleanExtra("testCallEnd", false)) {
            if (NavRuntime.alerts.ringing == BandAlerts.Source.TEST) NavRuntime.alerts.end(BandAlerts.Source.TEST)
            else NavRuntime.record("Bỏ qua kết thúc cuộc gọi thử vì vòng không có cuộc gọi thử")
        }
        if (intent.getBooleanExtra("simulate", false) && intent.getBooleanExtra("rideTest", false))
            NavService.start(this, simulate = true, rideTest = true)
        else if (intent.hasExtra("simulate")) vm.start(intent.getBooleanExtra("simulate", false))
        else if (intent.getBooleanExtra("start", false)) vm.start()
        if (intent.getBooleanExtra("connect", false)) {
            vm.refreshDevices()
            vm.connect()
        }
        if (intent.getBooleanExtra("setClock", false)) {
            sendBroadcast(Intent(ACTION_SET_CLOCK).setPackage(packageName))
        }
        if (intent.getBooleanExtra("battery", false) && NavRuntime.requestBattery?.invoke() != true)
            NavRuntime.record("Chưa kết nối với vòng để đọc pin")
        if (intent.getBooleanExtra("listApps", false)) vm.listApps()
        intent.getStringExtra("installRpk")?.let { vm.installRpk(it) }
        intent.getStringExtra("sendJson")?.let { json ->
            val app = intent.getStringExtra("app")
            if (app == null) vm.sendJson(json) else vm.sendJson(json, app)
        }
        intent.getStringExtra("deleteApp")?.let(vm::deleteApp)
    }
}

private fun testJson(vehicle: Vehicle) =
    """{"t":"nav","arrow":"left","dist":"120","unit":"m","street":"Lê Thánh Tôn","eta":"14:52","remain":"3,2 km","limit":${minOf(50, vehicle.maximum)},"speed":34,"vibrate":2}"""

@SuppressLint("MissingPermission")
@Composable
fun BandTestScreen(vm: MainViewModel, back: () -> Unit) {
    val status by NavRuntime.status.collectAsState()

    val pickZip = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importLogZip(uri)
    }
    val pickRpk = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.installRpk(uri)
    }
    LaunchedEffect(Unit) {
        vm.refreshDevices()
    }

    var panel by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val message = status.sent.ifBlank { status.preview.ifBlank { "Chưa có dữ liệu" } }
    Page {
        Header("Kỹ thuật", back)
        SectionCard(if (status.sent.isEmpty()) "Xem trước tin gửi vòng" else "Tin gần nhất đã gửi") {
            Text(message, maxLines = 6, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                fontFamily = FontFamily.Monospace, fontSize = 13.sp)
            LinkButton({ panel = "Tin gửi vòng" }) { Text("Chi tiết") }
        }
        Text("Độ trễ bản đồ · " + (status.mapLatencyMs?.let { "trung vị $it ms" }
            ?: "Chưa có ACK, đang dùng 1.000 ms"), color = Muted)
        Paper {
            LineRow("Máy chủ Valhalla", icon = "map", onClick = { panel = "Máy chủ Valhalla" })
            LineRow("Khóa xác thực", icon = "key", onClick = { panel = "Khóa xác thực" })
            LineRow("Chọn vòng và kết nối", icon = "link", onClick = { panel = "Kết nối" })
            LineRow("App trên vòng", icon = "band", onClick = { panel = "Ứng dụng" })
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            LinkButton({ panel = "Nhật ký" }) { Text("Nhật ký (${vm.log.size})") }
            LinkButton(onClick = vm::clearLog) { Text("Xóa nhật ký") }
        }
        Paper {
            Text(vm.log.takeLast(4).joinToString("\n").ifBlank { "Chưa có nhật ký" },
                fontFamily = FontFamily.Monospace, maxLines = 8, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
    if (panel.isNotBlank()) SoftSheet(panel, { panel = "" }) {
        when (panel) {
            "Máy chủ Valhalla" -> {
                val context = LocalContext.current
                val prefs = remember { RideSettings(context) }
                var url by remember { mutableStateOf(prefs.endpoint) }
                val valid = runCatching { java.net.URI(url.trim()) }.getOrNull()?.let {
                    it.scheme == "https" && it.host != null && it.userInfo == null && it.query == null && it.fragment == null
                } == true
                Text("Địa chỉ HTTPS nhận tọa độ để tính tuyến xe máy.", color = Muted)
                BasicTextField(url, { url = it }, Modifier.fillMaxWidth().face(Control, Depth.Inset).padding(12.dp),
                    textStyle = body(14), singleLine = true)
                if (!valid) Text("Nhập địa chỉ HTTPS hợp lệ, không kèm tham số.", color = Red)
                Actions {
                    Action("Mặc định", outlined = true) { url = com.wocami.wocanav.nav.DEFAULT_ROUTE_URL }
                    Action("Lưu", enabled = valid, primary = true) { prefs.endpoint = url.trim(); panel = "" }
                }
            }
            "Tin gửi vòng" -> PagedText(message)
            "Nhật ký" -> PagedText(vm.log.joinToString("\n"), latest = true)
            "Khóa xác thực" -> SectionCard("1. Khóa xác thực") {
                    Text(
                        vm.maskedKey.value?.let { "Đã lưu: $it (mã hóa trên máy)" } ?: "Chưa có khóa",
                        color = Muted
                    )
                    Actions() {
                        CompactButton(onClick = { pickZip.launch(arrayOf("application/zip", "application/octet-stream")) }) {
                            Text("Chọn file log Mi Fitness")
                        }
                        if (vm.maskedKey.value != null) LinkButton(onClick = vm::clearKey) { Text("Xóa khóa") }
                    }
                    KeyEntry(vm)
                    if (vm.keyNotice.value.isNotEmpty()) Text(vm.keyNotice.value)
                }

            "Kết nối" -> SectionCard("2. Chọn vòng và kết nối") {
                    Text("Vòng chỉ nhận một kết nối Bluetooth cùng lúc.", color = Muted, fontSize = 13.sp)
                    BondedDevices(vm)
                    Actions() {
                        SecondaryButton(onClick = vm::refreshDevices) { Text("Làm mới") }
                        val busy = status.serviceActive
                        if (busy) CompactButton(onClick = vm::disconnect) { Text("Ngắt") }
                        else CompactButton(onClick = vm::connect) { Text("Kết nối") }
                    }
                    Text("Trạng thái: ${status.hint.ifBlank { stateLabel(status.connection) }}", fontWeight = FontWeight.SemiBold)
                }

            "Ứng dụng" -> SectionCard("3. App trên vòng") {
                    val connected = status.connection == BandSession.State.Authenticated
                    Actions() {
                        SecondaryButton(onClick = vm::listApps, enabled = connected) { Text("Liệt kê app") }
                        CompactButton(onClick = { pickRpk.launch(arrayOf("*/*")) }, enabled = connected) { Text("Cài file .rpk") }
                    }
                    val context = LocalContext.current
                    SecondaryButton(onClick = { vm.sendJson(testJson(RideSettings(context).vehicle)) }, enabled = connected) { Text("Gửi thử") }
                    status.apps?.let { apps ->
                        if (apps.isEmpty()) Text("Chưa có app trên vòng")
                        PageItems(apps, 6) { app ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(app.name?.ifBlank { null } ?: app.id, fontWeight = FontWeight.SemiBold)
                                    val details = listOfNotNull(app.id.takeIf { !app.name.isNullOrBlank() },
                                        app.versionCode?.let { "v$it" }).joinToString(" · ")
                                    if (details.isNotEmpty()) Text(details, color = Muted, fontSize = 13.sp)
                                }
                                LinkButton(onClick = { vm.deleteApp(app.id) }, enabled = connected && app.canRemove != false) {
                                    Text("Xóa")
                                }
                            }
                        }
                    }
                }

        }
    }
}

@Composable
private fun PagedText(message: String, latest: Boolean = false) {
    val pages = message.lines().flatMap { it.chunked(34).ifEmpty { listOf("") } }.chunked(15)
    PageItems(if (latest) pages.asReversed() else pages, 1) {
        Text(it.joinToString("\n"), fontFamily = FontFamily.Monospace, fontSize = 13.sp)
    }
}

@SuppressLint("MissingPermission")
@Composable
internal fun BondedDevices(vm: MainViewModel) {
    Column {
        if (vm.devices.isEmpty()) Text("Không có thiết bị đã ghép đôi.", color = Muted)
        PageItems(vm.devices, 4) { device ->
            LineRow(device.name ?: device.address, icon = "band", onClick = { vm.select(device) }) {
                if (vm.selected.value == device) Glyph("tick", Accent)
            }
        }
    }
}

@Composable
internal fun KeyEntry(vm: MainViewModel, onSaved: () -> Unit = {}) {
    var keyText by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    val interactions = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().feedback(interactions).face(Control, Depth.Inset)
        .padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value = keyText,
            onValueChange = { keyText = it; invalid = false },
            interactionSource = interactions,
            textStyle = body(14).copy(color = if (invalid) Red else Ink),
            cursorBrush = SolidColor(Accent),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (keyText.isEmpty()) Text("hoặc dán khóa 32 ký tự", color = Muted)
                    field()
                }
            },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.weight(1f).heightIn(min = 40.dp).semantics { contentDescription = "Khóa xác thực" }
        )
        LinkButton(onClick = {
            invalid = !vm.setKeyFromText(keyText)
            if (!invalid) {
                keyText = ""
                onSaved()
            }
        }) { Text("Lưu") }
    }
    if (invalid) Text("Khóa cần 32 ký tự từ 0–9 và a–f.", color = MaterialTheme.colorScheme.error)
}

internal fun stateLabel(s: BandSession.State) = when (s) {
    BandSession.State.Idle -> "Chưa kết nối"
    BandSession.State.WaitVersion -> "Đang hỏi phiên bản giao thức…"
    BandSession.State.WaitSession -> "Đang mở phiên V2…"
    BandSession.State.WaitWatchNonce -> "Đang bắt tay (bước 1)…"
    BandSession.State.WaitConfirm -> "Đang bắt tay (bước 2)…"
    BandSession.State.Authenticated -> "Đã xác thực với vòng"
    BandSession.State.Failed -> "Thất bại, xem nhật ký"
}
