package com.wocami.wocanav

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import com.wocami.wocanav.NavRuntime.record
import com.wocami.wocanav.NavRuntime.status
import com.wocami.wocanav.data.NavDatabase
import com.wocami.wocanav.data.Overpass
import com.wocami.wocanav.data.Tile
import com.wocami.wocanav.nav.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

internal suspend fun Flow<NavStatus>.warnLowBatteryOnce(notice: (String) -> Unit, say: (String) -> Unit) {
    first { it.running && it.battery?.level == 15 }
    notice("Pin vòng còn 15%")
    say("Pin vòng tay còn mười lăm phần trăm")
}

class NavService : Service(), LocationListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val phone by lazy { PhoneCalls(this, scope) }
    private val mapSettings by lazy { MapSettings(this) }
    private val link by lazy { BandLink(this, scope, mapSettings) { phone.reply(it) } }
    private val settings by lazy { AlertSettings(this) }
    private val db by lazy { NavDatabase.get(this) }
    private val gps by lazy { getSystemService(LocationManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val fixes = MutableStateFlow<Fix?>(null)
    private val ride by lazy { RideSettings(this) }
    private var voice = VoiceState()
    private var lastVoiceFix: Long? = null
    private var staleFix: Job? = null
    private var pipeline: Job? = null
    private var batteryWarning: Job? = null
    private var alerts = Alerts()
    private var hazards = HazardQueue()
    private var simHazard: Hazard? = null
    private var foreground = false

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Kết nối vòng và dẫn đường", NotificationManager.IMPORTANCE_LOW))
        mapSettings.observe()
        NavRuntime.command = link::command
        NavRuntime.requestBattery = link::requestBattery
        NavRuntime.alerts.send = link::sendNotification
        NavRuntime.phone = phone
        scope.launch { link.sendLoop() }
        scope.launch {
            status.map { it.description() }.distinctUntilChanged().collect {
                if (foreground) notifications.notify(ID, notification(it))
            }
        }
    }

    private fun NavStatus.description(): String {
        val prefix = if (simulation) "Mô phỏng · " else if (!running) "Thông báo · " else ""
        val current = trip ?: return prefix + hint.ifBlank { stateLabel(connection) }
        val g = current.progress?.guidance
        return prefix + when {
            current.rerouting -> REROUTING
            current.progress?.arrived == true -> ARRIVED
            fix == null || g == null -> "Đang chờ vị trí GPS"
            else -> "${g.dist} ${g.unit} · ${g.street} · Đến lúc ${g.eta}"
        }
    }

    private fun notification(detail: String): Notification {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val stop = PendingIntent.getService(this, 1, Intent(this, NavService::class.java).setAction(STOP), flags)
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), flags)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_nav)
            .setContentTitle("WocaNav").setContentText(detail).setStyle(Notification.BigTextStyle().bigText(detail))
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(Notification.Action.Builder(null, if (status.value.running) "Dừng dẫn đường" else "Ngắt", stop).build()).build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val wasRunning = status.value.running
        val bluetooth = checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        if (action == STANDBY && foreground) {
            phone.refresh()
            return START_STICKY
        }
        val standby = action == STANDBY || action == STOP || intent == null
        if (standby && (!settings.keepLink || !bluetooth || (action == STOP && !wasRunning))) {
            stopSelf()
            return START_NOT_STICKY
        }
        val navigate = !standby && (action != CONNECT || wasRunning)
        val simulate = navigate && BuildConfig.DEBUG && (intent?.getBooleanExtra("simulate", status.value.simulation) == true)
        val location = navigate && gps.isLocationEnabled &&
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        var types = 0
        if (location) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        if (bluetooth) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        try {
            check(types != 0) { "Hãy bật GPS và cấp quyền vị trí chính xác hoặc Thiết bị ở gần." }
            startForeground(ID, notification("Đang khởi động…"), types)
        } catch (e: Exception) {
            record("Không thể chạy dịch vụ: ${e.message}")
            if (foreground) return START_STICKY
            status.update { it.copy(hint = e.message.orEmpty()) }
            stopSelf()
            return START_NOT_STICKY
        }
        val trip = if (action == ROUTE) pending?.takeIf { it.first == intent?.getLongExtra("token", -1) }?.second
            ?: return START_STICKY else null
        if (action == ROUTE) pending = null
        val first = !foreground
        foreground = true
        status.update { it.copy(serviceActive = true, running = navigate, simulation = simulate) }
        phone.refresh()
        if (first || intent?.action == CONNECT) link.connect()
        if (navigate && (!wasRunning || intent?.hasExtra("simulate") == true || action != CONNECT))
            startPipeline(simulate, location, simulate && intent?.getBooleanExtra("rideTest", false) == true, trip)
        else if (!navigate && wasRunning) {
            pipeline?.cancel()
            batteryWarning?.cancel()
            VietnameseSpeech.stop()
            VietnameseSpeech.release(this)
            staleFix?.cancel()
            gps.removeUpdates(this)
            fixes.value = null
            link.resetDisplay()
            NavRuntime.selectRoute = null
            status.update { it.copy(fix = null, drive = DriveState(), sent = "", preview = "", trip = null) }
        }
        notifications.notify(ID, notification(status.value.description()))
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startPipeline(simulate: Boolean, location: Boolean, rideTest: Boolean, trip: ActiveTrip?) {
        NavRuntime.selectRoute = null
        status.update { it.copy(trip = trip) }
        pipeline?.cancel()
        staleFix?.cancel()
        gps.removeUpdates(this)
        fixes.value = null
        alerts = Alerts()
        hazards = HazardQueue()
        simHazard = null
        voice = VoiceState()
        lastVoiceFix = null
        VietnameseSpeech.stop()
        VietnameseSpeech.acquire(this, this)
        // One collector per trip, independent of GPS fixes, rerouting, screen changes and reconnects.
        batteryWarning?.cancel()
        batteryWarning = scope.launch {
            status.warnLowBatteryOnce(
                notice = { Toast.makeText(this@NavService, it, Toast.LENGTH_LONG).show() },
                say = VietnameseSpeech::say
            )
        }
        if (status.value.drive != DriveState()) link.resetDisplay()
        publish(null, DriveState())
        if (trip != null) {
            if (!simulate && location) runCatching {
                gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, this)
            }.onFailure { record("Không bật được GPS: ${it.message}") }
            pipeline = scope.launch {
                if (!simulate) launch(Dispatchers.IO) { cacheLoop() }
                followTrip(trip, simulate)
            }
            return
        }
        if (simulate) {
            pipeline = scope.launch {
                val start = SystemClock.elapsedRealtime()
                val eta = LocalTime.now().plusSeconds((HanoiDrive.length * 3.6 / 40).toLong())
                    .format(DateTimeFormatter.ofPattern("HH:mm"))
                while (isActive) {
                    val now = SystemClock.elapsedRealtime()
                    val elapsed = (now - start) / 1000.0
                    val (fix, guidance) = HanoiDrive.sample(elapsed, eta, status.value.mapLatencyMs)
                    process(fix.copy(arrivedAt = now), guidance, true,
                        if (rideTest) HanoiDrive.testRoad(elapsed) else null)
                    if (fix.speed == 0) break
                    delay(1000 - (SystemClock.elapsedRealtime() - start) % 1000)
                }
            }
            return
        }
        if (location) runCatching {
            gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, this)
        }.onFailure { record("Không bật được GPS: ${it.message}") }
        pipeline = scope.launch {
            launch(Dispatchers.IO) { cacheLoop() }
            combine(fixes, MapsListener.current) { fix, guidance -> fix to guidance }.collect { (fix, guidance) ->
                if (guidance == null && status.value.drive.guidance != null) {
                    link.resetDisplay()
                    publish(null, DriveState())
                }
                process(fix, guidance, false)
            }
        }
    }

    private suspend fun followTrip(initial: ActiveTrip, simulate: Boolean) = coroutineScope {
        val selection = MutableStateFlow(initial)
        var pendingRoute: Job? = null
        var retryAt = 0L
        var lastRequest: Long? = null
        var lastRoute: Route? = null
        var navigator = Navigator(initial.route)
        var lastProgress: RouteProgress? = null
        NavRuntime.selectRoute = { route ->
            val active = selection.value
            val index = active.routes.indexOf(route)
            if (index >= 0 && active.selected != index && lastProgress?.arrived != true) {
                pendingRoute?.cancel()
                selection.value = active.copy(selected = index)
            }
        }
        if (simulate) launch {
            var current = initial.route
            var offset = 0.0
            var last = SystemClock.elapsedRealtime()
            fun plantCamera(route: Route) {
                // Debug: a 50 km/h speed camera ~400 m ahead so warnings can be tried at a desk.
                val at = route.sample(minOf(offset + 400.0, route.length * .9), last)
                simCamera = Camera(at.point, at.bearing, "speed_camera", "speed", "demo", "Camera mô phỏng", 50)
            }
            plantCamera(current)
            while (isActive) {
                val now = SystemClock.elapsedRealtime()
                if (selection.value.route !== current) {
                    current = selection.value.route
                    offset = fixes.value?.let { current.project(it.point).along } ?: 0.0
                    simHazard = null
                    plantCamera(current)
                }
                if (plantRequested) { plantRequested = false; plantCamera(current) }
                hazardRequested?.let { kind ->
                    hazardRequested = null
                    val at = current.sample(offset + 300.0, now)
                    simHazard = Hazard(kind, at.point, at.bearing)
                }
                offset += (now - last) * simSpeed / 3600.0
                last = now
                fixes.value = current.sample(offset, now, simSpeed)
                delay(1000)
            }
        }
        combine(fixes, selection) { fix, active -> fix to active }.collect { (fix, active) ->
            val route = active.route
            if (lastRoute !== route) {
                lastRoute = route
                navigator = Navigator(route)
                retryAt = 0
                lastProgress = null
                status.update { it.copy(trip = active) }
            }
            if (fix == null) {
                navigator.lostFix()
                process(null, lastProgress?.guidance, simulate)
                return@collect
            }
            val progress = withContext(Dispatchers.Default) { navigator.update(fix) }
            if (active !== selection.value) return@collect
            lastProgress = progress
            if (!progress.offRoute) {
                pendingRoute?.cancel()
                pendingRoute = null
                retryAt = 0
            } else if (pendingRoute?.isActive != true && fix.arrivedAt >= retryAt &&
                lastRequest?.let { fix.arrivedAt - it >= 10_000 } != false) {
                lastRequest = fix.arrivedAt
                VietnameseSpeech.say(REROUTING)
                pendingRoute = launch {
                    try {
                        val points = listOf(fix.point) + progress.remainingStops + route.points.last()
                        val routes = ride.provider().route(points, ride.vehicle)
                        ensureActive()
                        selection.value = ActiveTrip(routes, 0, active.name)
                    } catch (e: Exception) {
                        ensureActive()
                        retryAt = SystemClock.elapsedRealtime() + 30_000
                        record("Chưa tìm được đường mới: ${e.message}")
                        status.update { it.copy(trip = active.copy(progress = lastProgress, retry = true)) }
                    }
                }
            }
            progress.speech?.let(VietnameseSpeech::say)
            status.update { it.copy(trip = active.copy(progress = progress,
                rerouting = pendingRoute?.isActive == true, retry = retryAt > fix.arrivedAt)) }
            process(fix.copy(turn = progress.turn), progress.guidance, simulate,
                route = route, along = progress.along)
            if (progress.arrived) {
                gps.removeUpdates(this@NavService)
                delay(10_000)
                stopNavigation(this@NavService)
                awaitCancellation()
            }
        }
    }

    override fun onLocationChanged(location: Location) {
        if (status.value.simulation) return
        if (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos > 10_000_000_000L) return
        fixes.value = location.asFix()
        staleFix?.cancel()
        staleFix = scope.launch {
            delay(10000)
            fixes.value = null
        }
    }

    private fun Location.asFix() = Fix(Point(latitude, longitude),
        bearing.takeIf { hasBearing() && it.isFinite() }?.toDouble(),
        if (hasSpeed() && speed.isFinite()) (speed * 3.6).roundToInt().coerceAtLeast(0) else 0,
        arrivedAt = SystemClock.elapsedRealtime())

    private suspend fun cacheLoop() {
        val retryAfter = mutableMapOf<Tile, Long>()
        var route: Route? = null
        var generation = -1
        val pendingTiles = linkedSetOf<Tile>()
        while (currentCoroutineContext().isActive) {
            val fix = fixes.value
            val current = status.value.trip?.route
            if (route !== current || generation != db.generation) {
                generation = db.generation
                route = current
                pendingTiles.clear()
                if (current != null) pendingTiles.addAll(Tile.corridor(current))
            }
            val nearby = fix?.let(Tile::ahead).orEmpty()
            // Always service the rider's own tile first, even on a long reroute.
            val tiles = if (current == null) nearby.asSequence()
                else nearby.take(1).asSequence() + pendingTiles.toList().asSequence()
            for (tile in tiles) {
                if ((retryAfter[tile] ?: 0) > SystemClock.elapsedRealtime()) continue
                if (!db.stale(tile, includeHazards = true)) {
                    pendingTiles.remove(tile)
                    continue
                }
                try {
                    Overpass.tile(tile, db)
                    pendingTiles.remove(tile)
                    retryAfter.remove(tile)
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    retryAfter[tile] = SystemClock.elapsedRealtime() + 60000
                    record("Chưa tải được dữ liệu đường: ${e.message}")
                }
                break
            }
            delay(2000)
        }
    }

    private suspend fun process(fix: Fix?, guidance: Guidance?, simulation: Boolean, testRoad: Way? = null,
                                route: Route? = null, along: Double? = null) {
        val options = mapSettings.options
        val vehicle = ride.vehicle
        val basic = DriveState(guidance, fix?.speed, threshold = options.threshold)
        val drive = if (fix == null) basic else withContext(Dispatchers.IO) {
            runCatching {
                val road = testRoad ?: db.road(fix) ?: if (simulation) Way(emptyList(), "residential", null, urban = true) else null
                val rule = road?.let { SpeedLimits.rule(it, vehicle) }
                val radius = maxOf(600, options.warning)
                val cameras = when {
                    !options.camera || options.origins.isEmpty() -> emptyList()
                    simulation -> listOfNotNull(simCamera ?: HanoiDrive.camera)
                    else -> db.cameras(fix.point, options.origins, radius, options.excludedNavSources)
                }
                val warning = nearestCamera(fix, cameras, radius)?.let {
                    it.copy(camera = it.camera.copy(limit = it.camera.limit?.coerceAtMost(vehicle.maximum)))
                }
                basic.copy(limit = rule?.limit, motorway = rule?.motorway == true, camera = warning)
            }.getOrElse {
                record("Không đọc được dữ liệu đường: ${it.message}")
                basic
            }
        }
        val planted = simHazard
        val ahead = if (fix == null || options.hazards.isEmpty() || (route != null && along == null))
            emptyList() else withContext(Dispatchers.IO) {
            try {
                val nearby = if (simulation) listOfNotNull(planted) else db.hazards(fix.point)
                hazardsAhead(fix, nearby.filter { it.kind in options.hazards }, route, along ?: 0.0)
            } catch (e: Exception) {
                ensureActive()
                record("Không đọc được cảnh báo đường: ${e.message}")
                emptyList()
            }
        }
        publish(fix, drive, ahead)
    }

    private fun publish(fix: Fix?, drive: DriveState, ahead: List<HazardWarning> = emptyList()) {
        val options = mapSettings.options
        var pulse = alerts.update(drive, options.warning, fix?.point, options.patterns)
        var priority = pulse > 0 || (fix?.turn?.metres ?: Double.MAX_VALUE) < 100.0
        if (fix == null || lastVoiceFix != fix.arrivedAt) {
            lastVoiceFix = fix?.arrivedAt
            val (next, phrases) = voice.next(drive, fix, ride.voiceOptions(), options.warning)
            voice = next
            priority = priority || phrases.isNotEmpty()
            phrases.forEach(VietnameseSpeech::say)
        }
        val now = SystemClock.elapsedRealtime()
        val enabled = ahead.filter { it.hazard.kind in options.hazards }
        hazards.update(enabled, now, drive, priority, VietnameseSpeech.busy)?.let {
            pulse = it.hazard.kind.pulses
            if (!options.hazardSilent) VietnameseSpeech.sayHazard(it.hazard.kind.phrase)
        }
        val display = drive.copy(hazard = enabled.firstOrNull(), bandHazard = hazards.visible(enabled, now))
        link.pulse(pulse)
        val preview = options.payload(display.copy(vibrate = pulse), mapSettings.style()).json()
        status.update { it.copy(fix = fix, drive = display, preview = preview) }
        link.updateFix(fix)
        if (BuildConfig.DEBUG && status.value.simulation) Log.d("WocaNav", "Mô phỏng $preview")
    }

    override fun onDestroy() {
        foreground = false
        gps.removeUpdates(this)
        mapSettings.close()
        NavRuntime.selectRoute = null
        NavRuntime.command = null
        NavRuntime.requestBattery = null
        NavRuntime.alerts.send = null
        NavRuntime.phone = null
        phone.close()
        if (status.value.running) VietnameseSpeech.stop()
        VietnameseSpeech.release(this)
        scope.cancel()
        link.close()
        status.value = NavStatus(hint = status.value.hint.takeUnless { status.value.serviceActive }.orEmpty())
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val ID = 10
        private const val CHANNEL = "navigation"
        private const val STOP = "stop"
        private const val CONNECT = "connect"
        private const val STANDBY = "standby"
        private const val ROUTE = "route"
        // Same process, main looper. Never put a large polyline in a Binder transaction.
        private var pending: Pair<Long, ActiveTrip>? = null

        /** Debug only: simulated riding speed in km/h (adb --ei simSpeed 65). */
        @Volatile internal var simSpeed = 30
        // Debug demos: start simulated trips here instead of the phone's real location.
        @Volatile internal var simFrom: com.wocami.wocanav.nav.Point? = null
        @Volatile private var simCamera: Camera? = null
        @Volatile internal var plantRequested = false
        @Volatile internal var hazardRequested: HazardKind? = null

        internal fun navigate(context: Context, preview: TripPreview, simulate: Boolean) {
            val token = SystemClock.elapsedRealtimeNanos()
            pending = token to ActiveTrip(preview.routes, preview.selected, preview.place.name)
            context.startForegroundService(Intent(context, NavService::class.java).setAction(ROUTE)
                .putExtra("token", token).putExtra("simulate", simulate && BuildConfig.DEBUG))
        }

        fun ensureLink(context: Context) {
            NavRuntime.phone?.refresh()
            if (status.value.serviceActive || !AlertSettings(context).keepLink ||
                context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) return
            runCatching {
                context.startForegroundService(Intent(context, NavService::class.java).setAction(STANDBY))
            }.onFailure { record("Không thể tự khởi động kết nối: ${it.message}") }
        }

        fun stopNavigation(context: Context) {
            context.startService(Intent(context, NavService::class.java).setAction(STOP))
        }

        fun start(context: Context, simulate: Boolean? = null, reconnect: Boolean = false, rideTest: Boolean = false) {
            val request = Intent(context, NavService::class.java)
            if (simulate != null) request.putExtra("simulate", simulate)
            if (BuildConfig.DEBUG && simulate == true && rideTest) request.putExtra("rideTest", true)
            if (reconnect) request.action = CONNECT
            runCatching { context.startForegroundService(request) }
                .onFailure { record("Không thể khởi động dịch vụ: ${it.message}") }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) NavService.ensureLink(context)
    }
}
