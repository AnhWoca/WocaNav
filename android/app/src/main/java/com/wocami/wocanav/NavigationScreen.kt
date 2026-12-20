package com.wocami.wocanav

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.wocami.wocanav.nav.*
import com.wocami.wocanav.protocol.BandSession
import com.wocami.wocanav.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

internal enum class Screen { SETTINGS, MAP, SPEED, VIBRATION, HOME, NAV, CONNECT, DEBUG, RIDE, ALERTS, HAZARDS }

@Composable
fun NavigationScreen(vm: MainViewModel) {
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var destination by rememberSaveable { mutableStateOf("") }
    val status by NavRuntime.status.collectAsState()
    val step by vm.guideStep.collectAsState()
    if (screen == Screen.HOME && step == null) {
        LifecycleResumeEffect(Unit) {
            NavRuntime.requestBattery?.invoke()
            onPauseOrDispose {}
        }
    }
    val context = LocalContext.current
    val phone = rememberPhoneSettings(vm, status)
    var showKeyGuide by rememberSaveable { mutableStateOf(false) }
    fun explainKey() {
        vm.logImport.value = LogImport.Idle
        showKeyGuide = true
    }
    val guide = guideStatus(phone.checks, vm.maskedKey.value != null, status.connection,
        status.apps, vm.bundledRpk.value?.versionCode, phone.xiaomi)
    val store = remember { DisplayStore(context) }
    var settings by remember { mutableStateOf(store.read()) }
    val mirror = rememberMirror(status, settings)
    val d = DeviceUi(status, mirror, phone.checks, vm.maskedKey.value != null, guide.app)
    val scope = rememberCoroutineScope()
    var toast by remember { mutableStateOf("") }
    var clearToast by remember { mutableStateOf<Job?>(null) }
    var testJob by remember { mutableStateOf<Job?>(null) }
    val holder = rememberSaveableStateHolder()
    fun notice(text: String) {
        toast = text
        clearToast?.cancel()
        clearToast = scope.launch { delay(2100); toast = "" }
    }
    fun save(new: DisplaySettings) {
        if (new.theme != settings.theme || new == DisplaySettings()) MapSettings.debugOverride = null
        settings = new
        store.save(new)
    }
    fun go(target: Screen) { screen = target }
    fun back() = go(when (screen) {
        Screen.DEBUG -> Screen.CONNECT
        Screen.HAZARDS -> Screen.SPEED
        Screen.MAP, Screen.SPEED, Screen.VIBRATION, Screen.RIDE, Screen.ALERTS -> Screen.SETTINGS
        else -> Screen.HOME
    })
    fun permission(item: PhoneItem) {
        if (item.manual) vm.showGuide(GuideStep.PHONE) else phone.enable(item)
    }
    fun link() {
        when {
            status.serviceActive && status.connection != BandSession.State.Failed -> vm.disconnect()
            !d.keySaved -> vm.showGuide(GuideStep.KEY)
            phone.checks[PhoneItem.NEARBY] != true -> phone.enable(PhoneItem.NEARBY)
            else -> {
                vm.refreshDevices()
                if (vm.selected.value == null) vm.showGuide(GuideStep.BAND) else vm.connect()
            }
        }
    }
    fun start(query: String) {
        when {
            query.isNotBlank() -> vm.places.confirm(Destination(query.trim(), point = MapsShare.coordinates(query)))
            status.running -> go(Screen.NAV)
            vm.places.woca -> notice("Nhập điểm đến hoặc chọn một địa điểm gần đây.")
            phone.checks[PhoneItem.LOCATION] != true -> phone.enable(PhoneItem.LOCATION)
            phone.checks[PhoneItem.NEARBY] != true -> phone.enable(PhoneItem.NEARBY)
            else -> {
                destination = ""
                vm.start()
                go(Screen.NAV)
                val maps = context.packageManager.getLaunchIntentForPackage(MAPS_PACKAGE)
                    ?: Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0")).setPackage(MAPS_PACKAGE)
                runCatching { context.startActivity(maps) }.onFailure {
                    notice("Không mở được Maps. Hãy kiểm tra ứng dụng.")
                }
            }
        }
    }
    fun test(patterns: List<Int>) {
        if (!d.connected || d.app == AppState.MISSING) {
            notice("Hãy kết nối vòng và cài Chỉ đường trước")
            return
        }
        testJob?.cancel()
        notice("Thử rung · " + patterns.joinToString(" → ") + " lần")
        testJob = scope.launch {
            for (n in patterns.filter { it > 0 }) {
                val current = NavRuntime.status.value
                if (current.connection != BandSession.State.Authenticated) break
                val json = settings.payload(current.drive.copy(vibrate = n), mirror.payload.theme).json()
                vm.sendJson(json)
                // The first launch may take four seconds. Space pulses from the actual write.
                withTimeoutOrNull(6500) { NavRuntime.status.first { it.sent == json } }
                delay(1500)
            }
        }
    }
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(status.running, screen) {
        val previous = view.keepScreenOn
        if (status.running && RideSettings(context).keepScreenOn) view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }
    LaunchedEffect(status.running, status.trip != null) {
        if (status.running) go(Screen.NAV)
        else if (screen == Screen.NAV) go(Screen.HOME)
    }
    Box(Modifier.fillMaxSize().background(Bg).safeDrawingPadding()) {
        ShareFlow(vm, phone, status) { place ->
            destination = place.name
            go(Screen.NAV)
        }
        AnimatedContent(if (status.trip != null) null else step, Modifier.fillMaxSize(), transitionSpec = {
            axis(targetState != null && (initialState == null || targetState!!.ordinal > initialState!!.ordinal))
        }, label = "guide") { current ->
            if (current != null) {
                GuideScreen(vm, current, status, phone, guide, ::explainKey) {
                    if (status.running) go(Screen.NAV)
                    vm.finishGuide()
                }
            } else BackSurface(screen != Screen.HOME && step == null, ::back) {
                Frame(screen, toast, ::go) { target ->
                    holder.SaveableStateProvider(target) {
                        when (target) {
                            Screen.HOME -> Home(d, guide.firstMissing, ::go, ::link, ::start, ::permission, vm::showGuide,
                                vm.places.book, vm.places::confirm, { place, home ->
                                    vm.places.pin(place, home)
                                    notice(if (home) "Đã đặt làm Nhà" else "Đã đặt làm Công ty")
                                }, ::notice, vm.places.woca, vm.places::source)
                            Screen.SETTINGS -> Customize(settings, mirror, ::save, ::go, ::notice)
                            Screen.MAP -> MapOptions(settings, mirror, ::save, ::back)
                            Screen.HAZARDS -> HazardOptions(settings, ::save, ::back)
                            Screen.SPEED -> {
                                val cameras = vm.cameras.value
                                val last = cameras.updated.takeIf { it > 0 }?.let {
                                    SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(it))
                                } ?: "Chưa cập nhật"
                                SpeedOptions(settings, cameras, last, vm.cameraBusy.value, ::save, vm::updateCameras, ::back,
                                    openHazards = { go(Screen.HAZARDS) }) {
                                    CameraTools(vm)
                                }
                            }
                            Screen.VIBRATION -> Vibration(settings, ::save, ::test, ::back)
                            Screen.CONNECT -> Connection(d, ::go, ::link, vm::showGuide, ::permission,
                                install = {
                                    if (guide.app == AppState.CURRENT) notice("Bạn đang dùng phiên bản mới nhất")
                                    else vm.installBundled()
                                }, launch = { vm.openBand() }, remove = { vm.deleteApp(BAND_APP_ID) }, explainKey = ::explainKey) {
                                PairedDevices(vm, phone, status, d)
                            }
                            Screen.NAV -> {
                                val stop = { NavService.stopNavigation(context); go(Screen.HOME) }
                                if (status.trip != null) WocaDirections(status, settings, mirror.payload.theme, stop)
                                else Directions(status, settings, mirror, destination, stop)
                            }
                            Screen.DEBUG -> BandTestScreen(vm, ::back)
                            Screen.RIDE -> Page { Header("Loại xe & giọng nói", ::back); RideOptions() }
                            Screen.ALERTS -> AlertsPage(vm, status, phone, ::back)
                        }
                    }
                }
            }
        }
    }
    if (showKeyGuide) ConnectionGuide(vm, phone) {
        showKeyGuide = false
        if (vm.logImport.value is LogImport.Saved) vm.showGuide(GuideStep.BAND)
    }
}

@Composable
internal fun AlertsPage(vm: MainViewModel, status: NavStatus, phone: PhoneSettings, back: () -> Unit) {
    Page {
        Header("Thông báo & cuộc gọi", back)
        AlertOptions(vm, status)
        SectionCard("Quyền truy cập") {
            listOf(PhoneItem.NOTIFICATIONS,PhoneItem.LISTENER,PhoneItem.BATTERY).forEach { item ->
                PermissionLine(item.label, phone.checks[item] == true) { phone.enable(item) }
            }
            callPermissions.forEach { (id, label) ->
                PermissionLine(label, id in phone.granted) { phone.enable(PhoneItem.CALLS, id) }
            }
            var privacy by rememberSaveable { mutableStateOf(false) }
            LinkButton({ privacy = true }) { Text("Chi tiết") }
            if (privacy) SoftSheet("Quyền truy cập", { privacy = false }) {
                Text("WocaNav đọc chỉ đường Maps và thông báo của ứng dụng đã chọn. Nhật ký cuộc gọi chỉ dùng để nhận số khi đổ chuông. Android có thể hạn chế quyền này và thao tác tắt chuông.", style = body(14), color = Muted)
            }
        }
    }
}

@Composable
private fun PermissionLine(label: String, ok: Boolean, open: () -> Unit) {
    LineRow(label, icon = if (ok) "tick" else "warn", color = if (ok) Green else Amber, onClick = open) {
        Text(if (ok) "Đã bật" else "Bật", color = if (ok) Green else Accent)
    }
}

@Composable
internal fun PairedDevices(vm: MainViewModel, phone: PhoneSettings, status: NavStatus, d: DeviceUi) {
    LaunchedEffect(phone) { vm.refreshDevices() }
    SectionCard("Thiết bị đã ghép đôi") {
        BondedDevices(vm)
        Actions {
            Action("Làm mới", "refresh", click = vm::refreshDevices)
            Action("Bluetooth", click = phone::openBluetooth)
            Action("Kết nối", enabled = vm.selected.value != null && status.install?.active != true) {
                if (d.keySaved) vm.connect() else vm.showGuide(GuideStep.KEY)
            }
            Action("Kiểm tra ứng dụng", enabled = d.connected && status.install?.active != true, click = vm::listApps)
        }
    }
}
