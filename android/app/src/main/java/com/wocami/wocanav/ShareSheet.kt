package com.wocami.wocanav

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.net.Uri
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import com.wocami.wocanav.nav.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.withResumed
import com.wocami.wocanav.protocol.BandSession.State
import com.wocami.wocanav.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal const val MAPS_PACKAGE = "com.google.android.apps.maps"

@SuppressLint("MissingPermission")
private fun recentLocation(context: Context): Point? = runCatching {
    val manager = context.getSystemService(LocationManager::class.java)
    val now = SystemClock.elapsedRealtimeNanos()
    manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }
        .filter { now - it.elapsedRealtimeNanos in 0..30_000_000_000L && it.accuracy <= 50 }
        .maxByOrNull { it.elapsedRealtimeNanos }?.let { Point(it.latitude, it.longitude) }
}.getOrNull()

/** Any last known fix, however old: only a starting guess when GPS cannot answer (indoors). */
private fun anyLastLocation(context: Context): Point? = runCatching {
    val manager = context.getSystemService(LocationManager::class.java)
    manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }
        .maxByOrNull { it.elapsedRealtimeNanos }?.let { Point(it.latitude, it.longitude) }
}.getOrNull()

@SuppressLint("MissingPermission")
private suspend fun currentPoint(context: Context): Point? {
    val cached = withContext(Dispatchers.IO) { recentLocation(context) }
    if (cached != null) return cached
    val manager = context.getSystemService(LocationManager::class.java)
    if (!manager.isLocationEnabled) return null
    return withTimeoutOrNull(12_000) {
        suspendCancellableCoroutine { result ->
            val signal = android.os.CancellationSignal()
            result.invokeOnCancellation { signal.cancel() }
            manager.getCurrentLocation(LocationManager.GPS_PROVIDER, signal, context.mainExecutor) {
                result.resume(it?.let { fix -> Point(fix.latitude, fix.longitude) })
            }
        }
    }
}

private suspend fun prepareNavigation(context: Context): String? {
    val status = NavRuntime.status
    val current = status.value
    if (current.install?.active == true) return "Hãy chờ cài xong ứng dụng trên vòng."
    // Authenticate in standby first, so a failed connection doesn't start tracking GPS.
    if (!current.serviceActive || current.connection == State.Failed)
        NavService.start(context, reconnect = true)
    val ready = withTimeoutOrNull(30_000) {
        status.first { it.serviceActive && it.connection == State.Authenticated }
    } ?: return status.value.hint.ifBlank { "Chưa kết nối được vòng. Hãy kiểm tra Bluetooth và thử lại." }
    if (ready.apps?.none { it.id == BAND_APP_ID } == true) return "Hãy cài Chỉ đường trong mục Kết nối."
    if (!ready.running || ready.simulation || ready.trip != null) NavService.start(context, simulate = false)
    return if (withTimeoutOrNull(5000) {
        status.first { it.running && !it.simulation && it.trip == null && it.connection == State.Authenticated }
    } == null) "Không khởi động được dẫn đường. Hãy kiểm tra kết nối vòng." else null
}

@Composable
internal fun ShareFlow(vm: MainViewModel, phone: PhoneSettings, status: NavStatus, started: (Destination) -> Unit) {
    val places = vm.places
    val request = places.request ?: return
    val place = request.place
    val activity = LocalContext.current as ComponentActivity
    var starting by remember(request) { mutableStateOf(request.debug) }
    val inApp = request.routeTo || places.woca
    val ride = remember { RideSettings(activity) }
    var here by remember(request) { mutableStateOf<Point?>(null) }
    var options by remember(request) { mutableStateOf(emptyList<Destination>()) }
    var chosen by remember(request) { mutableIntStateOf(0) }
    var preview by remember(request) { mutableStateOf<TripPreview?>(null) }
    var issue by remember(request) { mutableStateOf<String?>(null) }
    var retry by remember(request) { mutableIntStateOf(0) }
    val locationGranted = phone.checks[PhoneItem.LOCATION] == true
    val simulated = request.simulateRoute || (request.routeTo && status.simulation)
    fun launchTrip(trip: TripPreview) {
        val gpsEnabled = activity.getSystemService(LocationManager::class.java).isLocationEnabled
        if (!simulated && !gpsEnabled) {
            issue = "Hãy bật GPS rồi thử lại."
            return
        }
        if (simulated && !(gpsEnabled && locationGranted) && phone.checks[PhoneItem.NEARBY] != true) {
            issue = "Cần bật GPS và cấp quyền vị trí hoặc quyền Thiết bị ở gần để mô phỏng."
            return
        }
        runCatching { NavService.navigate(activity, trip, simulated) }.onFailure {
            issue = "Không thể khởi động dẫn đường. Hãy kiểm tra GPS."
            return
        }
        if (!request.routeTo) {
            places.source(true)
            places.rememberPlace(trip.place, place)
        }
        places.dismiss()
        started(trip.place)
    }
    if (place != null && !request.debug) LaunchedEffect(request, locationGranted, retry, chosen) {
        issue = null
        preview = null
        try {
            if (!locationGranted && !simulated && place.origin == null) {
                issue = "Cần quyền vị trí chính xác để dẫn đường."
                return@LaunchedEffect
            }
            if (here == null) here = (if (simulated) NavService.simFrom else null)
                ?: status.fix?.point?.takeIf { !status.simulation }
                ?: when {
                    simulated -> recentLocation(activity) ?: anyLastLocation(activity) ?: HanoiDrive.points.first()
                    place.origin != null -> if (locationGranted) recentLocation(activity) else null
                    else -> currentPoint(activity) ?: anyLastLocation(activity)
                }
            if (here == null && place.origin == null) {
                issue = "Chưa có vị trí. Hãy bật GPS và thử lại."
                return@LaunchedEffect
            }
            val origin = here ?: place.origin?.let(MapsShare::coordinates)
            if (options.isEmpty()) {
                options = if (place.point != null) listOf(place) else {
                    val bias = origin ?: PlaceSearch.find(requireNotNull(place.origin), Point(16.0, 106.0)).firstOrNull()?.point
                        ?: throw NoSuchElementException()
                    PlaceSearch.find(place.query, bias).map { it.copy(origin = place.origin, waypoints = place.waypoints) }
                }
            }
            val target = options.getOrNull(chosen) ?: throw NoSuchElementException()
            val result = previewRoute(target, here, ride.provider(), ride.vehicle)
            preview = result
            if (request.routeTo) activity.lifecycle.withResumed {
                if (places.request === request) launchTrip(result)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            NavRuntime.record("Không tính được tuyến: ${e.message}")
            issue = if (e is NoSuchElementException) "Không tìm thấy địa điểm. Hãy kiểm tra địa chỉ."
                else if (e.message?.startsWith("Quãng đường quá xa") == true)
                    "Quãng đường quá xa để WocaNav tự tính (tối đa 200 km). Hãy dùng Maps cho chuyến này."
                else "Không tính được tuyến xe máy. Hãy kiểm tra mạng và thử lại."
        }
    }
    var error by remember(request) { mutableStateOf<String?>(null) }
    val missing = listOf(PhoneItem.LOCATION, PhoneItem.NEARBY, PhoneItem.LISTENER).find { phone.checks[it] != true }
    val hasKey = vm.maskedKey.value != null
    if (starting && place != null) LaunchedEffect(request) {
        val target = options.getOrNull(chosen)?.takeIf { chosen != 0 } ?: place
        val maps = Intent(Intent.ACTION_VIEW, Uri.parse(target.navigationUri)).setPackage(MAPS_PACKAGE)
        val failure = when {
            !hasKey -> "Hãy lưu khóa vòng trong Hướng dẫn."
            missing != null -> "Cần cấp quyền ${missing.label}."
            maps.resolveActivity(activity.packageManager) == null -> "Không tìm thấy Maps trên điện thoại."
            else -> prepareNavigation(activity)
        }
        activity.lifecycle.withResumed {
            if (places.request !== request) return@withResumed
            val live = NavRuntime.status.value
            val problem = when {
                failure != null -> failure
                !live.running || live.connection != State.Authenticated -> "Vòng đã ngắt kết nối. Hãy thử lại."
                live.install?.active == true -> "Hãy chờ cài xong ứng dụng trên vòng."
                runCatching { activity.startActivity(maps) }.isFailure -> "Không mở được Maps."
                else -> null
            }
            if (problem == null) {
                places.rememberPlace(target, place)
                places.dismiss()
                started(target)
            } else if (request.debug) {
                NavRuntime.record("shareText → $problem")
                places.dismiss()
            } else {
                error = problem
                starting = false
            }
        }
    }
    if (request.debug) return
    val settings = remember(request) { DisplayStore(activity).read() }
    DestinationSheet(request, here, starting, error, places::dismiss, preview, inApp, issue, settings,
        options, chosen, { chosen = it; preview = null; error = null },
        { preview = preview?.copy(selected = it) },
        {
            error = null
            when {
                !locationGranted && (!simulated || phone.checks[PhoneItem.NEARBY] != true) -> phone.enable(PhoneItem.LOCATION)
                preview != null -> launchTrip(requireNotNull(preview))
                else -> retry++
            }
        }) {
        when {
            !hasKey -> {
                places.dismiss()
                vm.showGuide(GuideStep.KEY)
            }
            missing != null -> {
                error = "Cần cấp quyền ${missing.label} rồi nhấn bắt đầu."
                phone.enable(missing)
            }
            else -> {
                places.source(false)
                error = null
                starting = true
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DestinationSheet(request: ShareRequest, here: Point?, starting: Boolean, error: String?,
                              dismiss: () -> Unit, preview: TripPreview? = null, woca: Boolean = false,
                              issue: String? = null, settings: DisplaySettings = DisplaySettings(),
                              options: List<Destination> = emptyList(), chosen: Int = 0, choose: (Int) -> Unit = {},
                              select: (Int) -> Unit = {}, navigate: (() -> Unit)? = null, start: () -> Unit) {
    SoftSheet(null, dismiss, fromRight = true) { close ->
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            val place = options.getOrNull(chosen) ?: request.place
            if (place == null) {
                Text(if (request.loading) "Đang đọc liên kết Maps…"
                    else "Không tìm thấy điểm đến. Hãy chia sẻ lại hoặc nhập địa chỉ.", style = heading(18))
                if (request.loading) SoftProgress()
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Tile("pin", Accent)
                    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                        Text(place.name, style = heading(17), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (place.address.isNotBlank()) Text(place.address, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        else place.coordinates?.takeUnless { it == place.name }?.let { Text(it, color = Muted) }
                    }
                    if (options.size > 1) {
                        var open by remember { mutableStateOf(false) }
                        Box {
                            LinkButton({ open = true }) { Text("Đổi") }
                            DropdownMenu(open, { open = false }) {
                                options.forEachIndexed { i, option ->
                                    DropdownMenuItem(text = {
                                        Column {
                                            Text(option.name, style = heading(14), maxLines = 1)
                                            Text(option.address, color = Muted, maxLines = 1)
                                        }
                                    }, onClick = { open = false; choose(i) })
                                }
                            }
                        }
                    }
                }
                if (preview != null) {
                    Box(Modifier.fillMaxWidth().height(230.dp).clip(CardShape).background(Line)) {
                        RouteMap(preview.routes, preview.selected, settings,
                            (MapSettings.debugOverride ?: settings.theme).resolve(java.time.LocalTime.now().hour),
                            select = select)
                    }
                } else if (navigate != null && issue == null) {
                    Text("Đang tìm tuyến xe máy…", color = Muted)
                    SoftProgress()
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.background(Soft, CircleShape).padding(horizontal = 12.dp, vertical = 7.dp),
                        Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                        Glyph("bike", Accent, 19)
                        Text("Xe máy", style = body(14, FontWeight.Bold), color = Accent)
                    }
                    if (preview != null) {
                        val (d, u) = HanoiDrive.formatDistance(preview.route.metres)
                        Text("$d $u · ${durationText(preview.route.seconds.toInt())}", style = heading(16))
                    } else if (place.point != null && here != null) {
                        val (amount, unit) = HanoiDrive.formatDistance(here.distance(place.point))
                        Text("Cách $amount $unit theo đường thẳng", color = Muted, style = body(14))
                    }
                }
                if (navigate != null) {
                    if (place.waypoints.isNotEmpty() || place.origin != null)
                        Text(listOfNotNull(place.origin?.let { "Từ $it" },
                            "${place.waypoints.size} điểm dừng".takeIf { place.waypoints.isNotEmpty() })
                            .joinToString(" · "), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("Tuyến được tính lại cho xe máy, có thể khác Maps chút ít.", style = body(13), color = Muted)
                    if (issue != null) Text(issue, color = Red)
                }
                if (!woca && place.waypoints.isNotEmpty()) Text(
                    "Maps sẽ dẫn thẳng đến điểm cuối, bỏ qua ${place.waypoints.size} điểm dừng trung gian.",
                    Modifier.background(Cream, CardShape).padding(12.dp), style = body(14))
                if (error != null) Text(error, color = Red)
                val label = if (issue == null) "Dẫn đường bằng Woca Maps" else "Thử lại với Woca Maps"
                if (woca && navigate != null) {
                    Action(label, "arrow", enabled = !starting && (preview != null || issue != null),
                        primary = true, wide = true, click = navigate)
                    LinkButton(start, enabled = !starting) { Text("Mở bằng Maps") }
                } else {
                    Action(if (starting) "Đang kết nối vòng…" else if (navigate == null) "Bắt đầu dẫn đường" else "Mở bằng Maps",
                        "arrow", enabled = !starting, primary = true, wide = true, click = start)
                    if (navigate != null) LinkButton(navigate, enabled = !starting && (preview != null || issue != null)) { Text(label) }
                }
            }
            Action("Hủy", outlined = true, wide = true, click = close)
        }
    }
}
