package com.wocami.wocanav

import android.content.Intent
import android.graphics.Bitmap
import android.util.LruCache
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.wocami.wocanav.nav.*
import com.wocami.wocanav.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val MAPS_MODE_HINT = "Trong Maps hãy chọn chế độ Xe máy (biểu tượng xe máy) trước khi bắt đầu"
@Composable
internal fun RideOptions() {
    val context = LocalContext.current
    val prefs = remember(context) { RideSettings(context) }
    var vehicle by remember { mutableStateOf(prefs.vehicle) }
    var awake by remember { mutableStateOf(prefs.keepScreenOn) }
    var panel by rememberSaveable { mutableIntStateOf(0) }
    val enabledOptions = remember { VoiceOption.entries.associateWith { mutableStateOf(prefs.enabled(it)) } }
    Paper(gap = 8.dp) {
        LineRow("Loại xe", vehicle.label, "bike", onClick = { panel = 1 })
        HorizontalDivider()
        Toggle("Giữ sáng điện thoại khi dẫn đường", awake) { awake = it; prefs.keepScreenOn = it }
        HorizontalDivider()
        LineRow("Cảnh báo bằng giọng nói", enabledOptions.filterValues { it.value }.keys
            .joinToString(" · ") { it.label }.ifEmpty { "Đã tắt" }, "info", onClick = { panel = 2 })
    }
    if (panel == 1) SoftSheet("Loại xe", { panel = 0 }) {
        Vehicle.entries.forEach { choice ->
            LineRow(choice.label, icon = "bike", onClick = { vehicle = choice; prefs.vehicle = choice }) {
                if (vehicle == choice) Glyph("tick", Accent)
            }
        }
        Text("Ngưỡng chỉ dùng để cảnh báo. Hãy tuân thủ biển báo thực tế.", color = Muted, fontSize = 13.sp)
    }
    val available by VietnameseSpeech.available.collectAsState()
    DisposableEffect(context) {
        val owner = Any()
        val lifecycle = (context as ComponentActivity).lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) VietnameseSpeech.acquire(owner, context)
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            VietnameseSpeech.release(owner)
        }
    }
    if (available == false) Paper(gap = Space.sm) {
        Text("Chưa có giọng tiếng Việt. WocaNav sẽ im lặng cho đến khi có giọng đọc.", color = Red)
        SecondaryButton(onClick = {
            runCatching { context.startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                .onFailure { Toast.makeText(context, "Hãy mở cài đặt chuyển văn bản thành giọng nói.", Toast.LENGTH_LONG).show() }
        }) { Text("Mở cài đặt giọng nói") }
    }
    if (panel == 2) SoftSheet("Cảnh báo bằng giọng nói", { panel = 0 }) {
        VoiceOption.entries.forEach { option ->
            var enabled by enabledOptions.getValue(option)
            Toggle(option.label, enabled) {
                enabled = it
                prefs.toggle(option, it)
            }
        }
        Text("Dùng âm lượng chỉ đường của hệ thống. Cảnh báo vượt tốc độ sau 3 giây, cách nhau ít nhất 30 giây.",
            color = Muted, fontSize = 13.sp)
    }
}

@Composable
internal fun AlertOptions(vm: MainViewModel, status: NavStatus) {
    val context = LocalContext.current
    val prefs = remember(context) { AlertSettings(context) }
    var keep by remember { mutableStateOf(prefs.keepLink) }
    var callsOnly by remember { mutableStateOf(prefs.callsOnly) }
    var allowed by remember { mutableStateOf(prefs.allowed) }
    var picker by rememberSaveable { mutableStateOf(false) }
    SectionCard("Thông báo trên vòng") {
        Toggle("Giữ kết nối với vòng", keep, "Nhận thông báo khi không dẫn đường") {
            keep = it
            prefs.keepLink = it
            if (it) NavService.ensureLink(context) else if (!status.running) vm.disconnect()
        }
        Toggle("Chỉ báo cuộc gọi", callsOnly, "Khi đang dẫn đường") {
            callsOnly = it
            prefs.callsOnly = it
        }
        SecondaryButton(onClick = { picker = true }) { Text("Chọn ứng dụng gửi thông báo") }
    }
    if (picker) AlertPicker(prefs, allowed, { picker = false }) { pkg, on ->
        allowed = if (on) allowed + pkg else allowed - pkg
        prefs.allowed = allowed
    }
}

@Composable
internal fun AlertPicker(prefs: AlertSettings, allowed: Set<String>, dismiss: () -> Unit,
                         change: (String, Boolean) -> Unit) {
    val choices by produceState<AlertChoices?>(null, prefs) {
        value = withContext(Dispatchers.IO) { prefs.choices() }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(query) { list.scrollToItem(0) }
    SoftSheet("Ứng dụng gửi thông báo", dismiss, modifier = Modifier.heightIn(max = 740.dp).naturalHeight(bounded = true)) { close ->
        PickerSearch(query) { query = it }
        val data = choices
        if (data == null) SoftProgress() else {
            if (query.isBlank() && data.shortcuts.isNotEmpty()) {
                PickerShortcuts(data.shortcuts, allowed, change)
            }
            val sections = remember(data, query, allowed) {
                val term = query.trim()
                data.apps.filter { it.name.contains(term, true) || it.pkg.contains(term, true) }
                    .partition { it.pkg in allowed }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list) {
                if (sections.first.isEmpty() && sections.second.isEmpty())
                    item { Text("Không tìm thấy ứng dụng", Modifier.padding(vertical = 14.dp), color = Muted) }
                for ((label, apps) in listOf("Đã chọn" to sections.first, "Ứng dụng khác" to sections.second)) {
                    if (apps.isEmpty()) continue
                    item { Text(label, Modifier.padding(vertical = 8.dp), style = heading(14), color = Accent) }
                    items(apps, key = { it.pkg }) { app ->
                        PickerRow(app, app.pkg in allowed, Modifier.animateItem()) { change(app.pkg, it) }
                    }
                }
            }
        }
        LinkButton(onClick = close) { Text("Xong") }
    }
}

@Composable
private fun PickerSearch(query: String, setQuery: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().face(16.dp, Depth.Inset).padding(horizontal = 12.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Glyph("search", Accent, 17)
        BasicTextField(query, setQuery, Modifier.weight(1f).height(44.dp)
            .semantics { contentDescription = "Tìm ứng dụng" },
            singleLine = true, textStyle = body(14).copy(color = Ink), cursorBrush = SolidColor(Accent),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text("Tìm ứng dụng", style = body(14), color = Muted)
                    field()
                }
            })
        if (query.isNotEmpty()) Box(Modifier.size(40.dp).semantics { contentDescription = "Xóa tìm kiếm" }
            .tap { setQuery("") }, contentAlignment = Alignment.Center) { Glyph("close", Accent, 17) }
    }
}

@Composable
private fun PickerShortcuts(shortcuts: Map<String, String>, allowed: Set<String>, change: (String, Boolean) -> Unit) {
    shortcuts.entries.chunked(3).forEach { group ->
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            group.forEach { (pkg, label) ->
                val on = pkg in allowed
                val source = remember { MutableInteractionSource() }
                Box(Modifier.weight(1f).height(40.dp).feedback(source, 16.dp)
                    .toggleable(on, source, null, role = Role.Checkbox) { change(pkg, it) }
                    .padding(vertical = 3.dp).face(16.dp, if (on) Depth.Inset else Depth.Button,
                        if (on) Mint else null), contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (on) Glyph("check", Green, 14)
                        Text(label, style = body(13, FontWeight.SemiBold), color = if (on) Green else Muted,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(app: AlertApp, on: Boolean, modifier: Modifier, change: (Boolean) -> Unit) {
    ToggleRow(on, change, modifier) { switch ->
        Row(Modifier.fillMaxWidth().height(56.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            PickerIcon(app.pkg)
            Column(Modifier.weight(1f)) {
                Text(app.name, style = body(15, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(app.pkg, color = Muted, style = body(12), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            switch()
        }
    }
}

private val pickerIcons = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
}

@Composable
private fun PickerIcon(pkg: String) {
    val pm = LocalContext.current.packageManager
    val side = with(LocalDensity.current) { 36.dp.roundToPx() }
    val key = "$pkg@$side"
    val bitmap by produceState(pickerIcons.get(key), key) {
        value = pickerIcons.get(key) ?: withContext(Dispatchers.IO) {
            runCatching { pm.getApplicationIcon(pkg).toBitmap(side, side, Bitmap.Config.ARGB_8888) }
                .getOrNull()?.also { pickerIcons.put(key, it) }
        }
    }
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
        bitmap?.let { Image(it.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize()) }
            ?: Text(pkg.take(1).uppercase(), style = heading(), color = Muted)
    }
}
