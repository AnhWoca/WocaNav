package com.wocami.wocanav

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wocami.wocanav.protocol.BandSession
import com.wocami.wocanav.ui.theme.*

@Composable
private fun CheckLabel(ok: Boolean, label: String, modifier: Modifier = Modifier) {
    Row(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        androidx.compose.animation.Crossfade(ok, label = "check") { Glyph(if (it) "tick" else "warn", if (it) Green else Amber, 18) }
        Text(label, color = Ink, style = body(13, FontWeight.Bold))
    }
}

@Composable
internal fun GuideScreen(vm: MainViewModel, step: GuideStep, status: NavStatus,
                         phone: PhoneSettings, guide: GuideStatus, explainKey: () -> Unit = {}, finish: () -> Unit) {
    val steps = GuideStep.entries
    val index = step.ordinal
    val back = { if (index == 0) finish() else vm.showGuide(steps[index - 1]) }
    // Leaving the first launch with system Back does not count as explicitly skipping setup.
    BackSurface(index > 0 || vm.guideDone, back) {
        Column(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Hướng dẫn", Modifier.weight(1f), style = heading(17))
                if (step != GuideStep.DONE) LinkButton(onClick = finish) { Text("Bỏ qua") }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                steps.forEach { target ->
                    val current = target == step
                    val number = target.ordinal + 1
                    Box(Modifier.weight(1f).height(48.dp)
                        .semantics { contentDescription = "Bước $number. ${target.title}" }
                        .tap { vm.showGuide(target) }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(38.dp).face(19.dp, if (current) Depth.Inset else Depth.Button),
                            contentAlignment = Alignment.Center) {
                            Text("$number", color = if (current) Primary else Muted, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                Column(Modifier.naturalHeight()) {
                    SectionCard("${index + 1}. ${step.title}") {
                        val ok = guide.steps.getValue(step)
                        when (step) {
                            GuideStep.KEY -> KeyStep(vm, explainKey)
                            GuideStep.BAND -> BandStep(vm, phone, status, ok)
                            GuideStep.APP -> AppStep(vm, guide.app, status)
                            GuideStep.PHONE -> PhoneStep(phone, ok)
                            GuideStep.TIPS -> TipsStep()
                            GuideStep.DONE -> SummaryStep(vm, phone, guide, finish)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            Actions(Modifier.padding(vertical = 12.dp).align(Alignment.CenterHorizontally)) {
                SecondaryButton(onClick = back, enabled = index > 0 || vm.guideDone) {
                    Text("Quay lại")
                }
                CompactButton(onClick = {
                    if (step == GuideStep.DONE) finish() else vm.showGuide(steps[index + 1])
                }) { Text(if (step == GuideStep.DONE) "Xong" else "Tiếp") }
            }
        }
    }
}

@Composable
private fun KeyStep(vm: MainViewModel, explainKey: () -> Unit) {
    var paste by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            paste = false
            vm.importLogZip(uri)
        }
    }
    val masked = vm.maskedKey.value
    CheckLabel(masked != null, masked?.let { "Đã lưu khóa $it" } ?: "Chưa có khóa")
    Action("Xem hướng dẫn", "info", primary = true, click = explainKey)
    Text("Khóa nằm ở mục encryptKey trong file nhật ký .zip của Mi Fitness.")
    Details { Text("Hồ sơ → Giới thiệu → nhấn nhiều lần vào logo → Xuất nhật ký (tùy phiên bản).", style = body(14)) }
    Text("Cất kỹ file .zip và không chia sẻ.", color = Muted)
    CompactButton(onClick = { picker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }) { Text("Chọn file log (.zip)") }
    if (vm.keyNotice.value.isNotBlank()) Text(vm.keyNotice.value, color = Muted)
    if (paste) KeyEntry(vm) { paste = false }
    else SecondaryButton(onClick = { paste = true }) { Text("Dán khóa") }
}

@Composable
private fun BandStep(vm: MainViewModel, phone: PhoneSettings, status: NavStatus, connected: Boolean) {
    val nearby = phone.checks.getValue(PhoneItem.NEARBY)
    LaunchedEffect(phone) { vm.refreshDevices() }
    CheckLabel(connected, when {
        connected -> "Đã kết nối và xác thực"
        !nearby -> "Cần quyền Thiết bị ở gần"
        vm.maskedKey.value == null -> "Cần lưu khóa ở bước 1"
        else -> status.hint.ifBlank { stateLabel(status.connection) }
    })
    if (!nearby) {
        CompactButton(onClick = { phone.enable(PhoneItem.NEARBY) }) { Text("Cấp quyền Thiết bị ở gần") }
    } else {
        BondedDevices(vm)
        Actions() {
            CompactButton(onClick = vm::connect, enabled = vm.selected.value != null && vm.maskedKey.value != null &&
                status.install?.active != true) { Text("Kết nối") }
            SecondaryButton(onClick = vm::refreshDevices) { Text("Làm mới") }
        }
    }
    if (!connected) {
        Text("Ghép đôi vòng trong Cài đặt Bluetooth trước", color = Muted)
        SecondaryButton(onClick = phone::openBluetooth) { Text("Cài đặt Bluetooth") }
    }
    HorizontalDivider()
    Text("Vòng chỉ nhận một ứng dụng. Hãy gỡ hoặc buộc dừng Mi Fitness trước khi kết nối.")
    if (phone.miFitness) SecondaryButton(onClick = phone::openMiFitness) { Text("Thông tin Mi Fitness") }
}

@Composable
private fun AppStep(vm: MainViewModel, state: AppState, status: NavStatus) {
    val connected = status.connection == BandSession.State.Authenticated
    val bundled = vm.bundledRpk.value?.versionCode
    val installed = status.apps?.find { it.id == BAND_APP_ID }?.versionCode
    val progress = status.install
    val active = progress?.active == true
    CheckLabel(state == AppState.CURRENT, when (state) {
        AppState.NO_BUNDLE -> if (vm.bundleLoading.value) "Đang đọc bản cài…" else "Không có bản cài đi kèm"
        AppState.WAITING -> if (connected) "Đang chờ danh sách ứng dụng…" else "Hãy kết nối vòng ở bước 2"
        AppState.MISSING -> "Chưa cài trên vòng"
        AppState.UNKNOWN_VERSION -> "Vòng không báo phiên bản"
        AppState.OUTDATED -> "Bản trên vòng đã cũ"
        AppState.CURRENT -> "Đã cài, không cần cập nhật"
    })
    if (bundled != null) Text("Mã phiên bản đi kèm: $bundled", color = Muted)
    if (installed != null) Text("Mã phiên bản trên vòng: $installed", color = Muted)
    if (progress != null) {
        if (active) SoftProgress(progress.percent / 100f)
        Text(progress.result ?: if (progress.percent == 100) "Đã gửi 100%. Đang chờ vòng xác nhận…"
            else "Đang gửi lên vòng · ${progress.percent}%")
    }
    CompactButton(onClick = vm::installBundled,
        enabled = connected && !active && state in listOf(AppState.MISSING, AppState.OUTDATED, AppState.UNKNOWN_VERSION)) {
        Text("Cài / cập nhật")
    }
    if (connected) SecondaryButton(onClick = vm::listApps, enabled = !active) { Text("Kiểm tra lại") }
    else LinkButton(onClick = { vm.showGuide(GuideStep.BAND) }) { Text("Chọn và kết nối vòng") }
}

@Composable
private fun PhoneStep(phone: PhoneSettings, ok: Boolean) {
    CheckLabel(ok, if (ok) "Đã thiết lập" else "Còn mục cần bật")
    CompactButton(onClick = phone::requestAll, enabled = phone.missing.isNotEmpty()) {
        Text("Cấp tất cả quyền còn thiếu")
    }
    Text("Các mục trong Cài đặt cần bật riêng từng mục.", color = Muted, fontSize = 14.sp)
    var detail by rememberSaveable { mutableStateOf<PhoneItem?>(null) }
    Column {
        PhoneItem.entries.forEach { item ->
            val granted = phone.checks.getValue(item)
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().heightIn(min = 42.dp), Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min = 40.dp).tap { detail = item },
                    verticalAlignment = Alignment.CenterVertically) {
                    CheckLabel(granted, item.label, Modifier.weight(1f))
                    Glyph("info", Muted, 16)
                }
                if (item.manual) SoftCheck(granted, "Đã bật?") { phone.setManual(item, it) }
                SecondaryButton(onClick = { phone.enable(item) }) {
                    Text(if (phone.needsRequest(item)) "Cấp" else "Mở")
                }
            }
        }
    }
    detail?.let { item ->
        SoftSheet(item.label, { detail = null }) {
            Text(item.hint)
            if (item == PhoneItem.LISTENER && android.os.Build.VERSION.SDK_INT >= 33) {
                Text("Nếu gặp “Ứng dụng đã bị từ chối cấp quyền”, mở thông tin WocaNav → ⋮ → “Cho phép cài đặt bị hạn chế”, rồi bật lại Truy cập thông báo.", color = Muted)
                Action("Thông tin WocaNav", "info", click = phone::openDetails)
            }
            if (item.manual) Toggle(if (phone.xiaomi) "Đã bật?" else "Đã bật? (không bắt buộc trên máy này)",
                phone.checks.getValue(item)) { phone.setManual(item, it) }
            Action(if (phone.needsRequest(item)) "Cấp quyền" else "Mở cài đặt") { phone.enable(item) }
        }
    }
    Text("Nếu không thấy hộp thoại cấp quyền, mở thông tin ứng dụng và chọn Quyền.", color = Muted, fontSize = 14.sp)
    LinkButton(onClick = phone::openDetails) { Text("Thông tin WocaNav") }
}

@Composable
private fun TipsStep() {
    CheckLabel(true, "Gợi ý tiết kiệm pin")
    Text("Chỉnh trực tiếp trên vòng hoặc trong Mi Fitness trước khi gỡ ứng dụng.")
    Text("• Tắt đo nhịp tim, SpO₂ và mức căng thẳng liên tục.")
    Text("• Tắt màn hình luôn sáng và tính năng nhấc tay để bật màn hình.")
    Text("• Chọn độ sáng vừa đủ nhìn.")
}

@Composable
private fun SummaryStep(vm: MainViewModel, phone: PhoneSettings, guide: GuideStatus, finish: () -> Unit) {
    val missing = guide.firstMissing
    CheckLabel(missing == null, if (missing == null) "Đã sẵn sàng" else "Cần hoàn tất bước ${missing.ordinal + 1} trước")
    GuideStep.entries.dropLast(1).forEach { target ->
        Row(Modifier.fillMaxWidth().tap { vm.showGuide(target) }.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            CheckLabel(guide.steps.getValue(target), target.title, Modifier.weight(1f)) 
            Text("›", color = Muted, fontSize = 22.sp)
        }
    }
    CompactButton(onClick = {
        when {
            !phone.checks.getValue(PhoneItem.LOCATION) -> phone.enable(PhoneItem.LOCATION)
            !phone.checks.getValue(PhoneItem.NEARBY) -> phone.enable(PhoneItem.NEARBY)
            else -> {
                vm.start()
                finish()
            }
        }
    }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Bắt đầu dẫn đường") }
    Text(MAPS_MODE_HINT, color = Muted)
}
