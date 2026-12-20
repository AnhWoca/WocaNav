package com.wocami.wocanav

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import com.wocami.wocanav.NavRuntime.record
import com.wocami.wocanav.NavRuntime.status
import com.wocami.wocanav.band.AuthKeyStore
import com.wocami.wocanav.band.BandConnection
import com.wocami.wocanav.nav.BandPayload
import com.wocami.wocanav.nav.DriveState
import com.wocami.wocanav.nav.Fix
import com.wocami.wocanav.nav.MapStyle
import com.wocami.wocanav.protocol.BandSession.State
import com.wocami.wocanav.protocol.RpkClient
import com.wocami.wocanav.protocol.NotificationProtocol
import com.wocami.wocanav.protocol.SystemProtocol
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.io.IOException

/** Owned by NavService. All scheduling and state changes run on its main scope. */
internal class BandLink(private val context: Context, private val scope: CoroutineScope,
                        private val mapSettings: MapSettings,
                        private val onReply: (NotificationProtocol.Reply) -> Unit) {
    private val queue = BandSendQueue()
    private val wakeSender = Channel<Unit>(Channel.CONFLATED)
    private val maps = BandMaps(context, scope, queue) { wakeSender.trySend(Unit) }
    private var displayedStyle: MapStyle? = null
    private var mapWasEnabled = true
    private var sendStarted = 0L
    private var connection: BandConnection? = null
    private var charging = false
    private var systemLevelReceived = false
    private var retry: Job? = null
    private var timeout: Job? = null
    private var attempts = 0
    private var last = ""
    private var nextSend = 0L
    private var idle = true
    private var pendingPulse = 0
    private var pulseVersion = 0L
    private var debugCommands = 0
    private var pulseAt = 0L
    private val idleJson = BandPayload.build(DriveState())

    fun updateFix(fix: Fix?) {
        maps.updateFix(fix)
        wakeSender.trySend(Unit)
    }

    fun resetDisplay() {
        maps.reset()
        displayedStyle = null
        idle = true
        pendingPulse = 0
        last = ""
        // The send loop parks once navigation stops, so tell the band app to leave the map now.
        scope.launch {
            repeat(10) {
                val client = connection?.apps ?: return@launch
                if (status.value.running) return@launch
                if (status.value.connection == State.Authenticated) {
                    val sent = withContext(Dispatchers.IO) {
                        runCatching {
                            if (client.messagePending) false
                            else { client.sendMessage(APP, idleJson.encodeToByteArray()); true }
                        }.getOrDefault(false)
                    }
                    if (sent) { record("Đã đưa vòng về màn chờ"); return@launch }
                }
                delay(500)
            }
        }
    }

    fun pulse(count: Int) {
        if (count > 0) {
            pulseAt = SystemClock.elapsedRealtime()
            pendingPulse = maxOf(pendingPulse, count)
            pulseVersion++
        }
    }

    fun close() {
        maps.stop()
        maps.resetLatency()
        queue.clear()
        displayedStyle = null
        NavRuntime.alerts.disconnected()
        retry?.cancel()
        timeout?.cancel()
        connection?.disconnect()
        connection = null
        charging = false
        systemLevelReceived = false
        status.update { it.copy(battery = null) }
    }

    fun requestBattery() = connection?.requestBattery() == true

    private fun updateBattery(level: Int) {
        val battery = BandBattery(level, charging, System.currentTimeMillis())
        status.update { it.copy(battery = battery) }
        record("Pin vòng: $level% · " + if (charging) "đang sạc" else "không sạc")
    }

    private fun systemBattery(update: SystemProtocol.BatteryUpdate) {
        update.charging?.let { charging = it }
        if (update.level != null) systemLevelReceived = true
        (update.level ?: status.value.battery?.level)?.let(::updateBattery)
    }

    private fun failed(hint: String) {
        close()
        val seconds = listOf(2, 5, 10, 30)[attempts.coerceAtMost(3)]
        attempts++
        val detail = if (hint == LOST) LOST else "$hint Thử lại sau $seconds giây."
        status.update { it.copy(connection = State.Failed, apps = null, install = null, hint = detail) }
        record(detail)
        retry = scope.launch { delay(seconds * 1000L); connect() }
    }

    @SuppressLint("MissingPermission")
    fun connect() {
        close()
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
            return failed("Cần quyền Thiết bị ở gần.")
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter?.isEnabled != true) return failed("Hãy bật Bluetooth.")
        val address = context.getSharedPreferences("band", 0).getString("device", null)
        val devices = runCatching { adapter.bondedDevices }.getOrNull().orEmpty()
        val device = devices.find { it.address == address } ?: devices.find { it.name.orEmpty().contains("band", true) }
            ?: return failed("Hãy chọn vòng đã ghép đôi ở bước 2.")
        val key = AuthKeyStore(context).load() ?: return failed("Hãy lưu khóa của vòng ở bước 1.")
        status.update { it.copy(hint = "Đang kết nối với vòng…", apps = null, install = null, connection = State.Idle) }
        lateinit var link: BandConnection
        link = BandConnection(context.applicationContext, scope, ::record, onState = { state ->
            scope.launch { if (connection === link) changed(state) }
        }, onApps = { apps ->
            scope.launch {
                if (connection === link) {
                    if (apps.none { it.id == APP }) {
                        idle = true
                        displayedStyle = null
                        maps.stop()
                        queue.clear() // A failed app lookup has no onMessageSent callback.
                    }
                    status.update { it.copy(apps = apps) }
                }
            }
        }, onConnectError = {
            scope.launch { if (connection === link) failed(SOCKET_HINT) }
        }, onBattery = { update ->
            scope.launch { if (connection === link) systemBattery(update) }
        }, onReply = { reply ->
            scope.launch {
                if (connection === link) {
                    if (reply is NotificationProtocol.Reply.Dismiss) NavRuntime.alerts.dismissed(reply.ids)
                    onReply(reply)
                }
            }
        })
        connection = link
        link.connect(device, key)
        timeout = scope.launch {
            delay(25000)
            if (connection === link) failed("Quá thời gian kết nối với vòng.")
        }
    }

    private fun changed(state: State) {
        when (state) {
            State.Idle -> return failed(LOST)
            State.Failed -> return failed("Xác thực thất bại. Kiểm tra khóa vòng.")
            State.Authenticated -> {
                timeout?.cancel()
                attempts = 0
                last = ""
                nextSend = 0
                idle = true
                val client = connection?.apps ?: return
                client.onMessage = { app, bytes ->
                    val received = SystemClock.elapsedRealtime()
                    if (app.id == APP) scope.launch {
                        if (client === connection?.apps) {
                            val json = bytes.decodeToString()
                            // Battery is optional in companion status/hello messages.
                            val battery = runCatching { JSONObject(json).optInt("battery", -1) }.getOrNull()
                            if (!systemLevelReceived && battery != null && battery in 0..100) updateBattery(battery)
                            maps.receive(json, received)
                        }
                    }
                }
                client.onInstall = { progress ->
                    scope.launch {
                        if (client !== connection?.apps) return@launch
                        if (progress.active && status.value.install?.active != true) {
                            maps.stop() // Cancel the render and discard any remaining chunks.
                            displayedStyle = null
                            last = ""
                        }
                        status.update { it.copy(install = progress) }
                        if (!progress.active) wakeSender.trySend(Unit)
                    }
                }
                client.onMessageSent = { app, bytes ->
                    val writtenAt = SystemClock.elapsedRealtime()
                    val json = bytes.decodeToString()
                    scope.launch {
                        if (client === connection?.apps) {
                            messageWritten(app.id, json, writtenAt)
                        }
                    }
                }
            }
            else -> Unit
        }
        status.update { it.copy(connection = state, hint = "") }
    }

    private fun messageWritten(app: String, json: String, now: Long) {
        if (app == APP) {
            val isChunk = queue.inFlight?.let { it.image != null && it.json == json } == true
            queue.written(json)?.let {
                maps.sent(it, now - sendStarted)
                record("Bản đồ id=${it.id} bytes=${it.bytes} chunks=${it.chunks.size} send=${now - sendStarted}ms")
            }
            // Image writes must neither reset the nav timer nor put base64 in the log/UI.
            if (isChunk) {
                wakeSender.trySend(Unit)
                return
            }
            val state = runCatching { JSONObject(json) }.getOrNull()
            displayedStyle = when (state?.optString("t")) {
                "nav", "drive" -> MapStyle.entries.find { it.wire == state.optString("theme") }
                else -> null
            }
        }
        record("Đã gửi $app $json")
        nextSend = now + 1000
        status.update { it.copy(sent = json) }
        wakeSender.trySend(Unit)
    }

    fun sendNotification(bytes: ByteArray, description: String): Boolean =
        status.value.connection == State.Authenticated && connection?.sendNotification(bytes, description) == true

    fun command(action: RpkClient.() -> Unit) {
        val client = connection?.apps
        if (client == null || status.value.connection != State.Authenticated) {
            record("Hãy kết nối và xác thực với vòng trước")
            return
        }
        scope.launch {
            debugCommands++
            try {
                withContext(Dispatchers.IO) {
                    // An automatic launch can occupy the message slot for four seconds.
                    withTimeout(8000) {
                        while (client.messagePending || client.iconPending) delay(100)
                    }
                    client.action()
                }
            } catch (e: Exception) {
                record("Lỗi thao tác app: ${e.message}")
            } finally {
                debugCommands--
            }
        }
    }

    suspend fun sendLoop() {
        while (currentCoroutineContext().isActive) {
            // Park the same sender in standby. Cancelling between take() and the IO dispatch
            // would leave a reserved slot with no write callback after a stop/start.
            if (!status.value.running) status.first { it.running }
            // A completed write wakes us immediately. Also sample GPS, settings and the 5 s timer.
            withTimeoutOrNull(150) { wakeSender.receive() }
            val snapshot = status.value
            if (!snapshot.running || snapshot.install?.active == true) continue
            val client = connection?.apps ?: continue
            if (snapshot.connection != State.Authenticated) continue
            if (snapshot.apps?.none { it.id == APP } == true) continue
            val now = SystemClock.elapsedRealtime()
            val style = mapSettings.style()
            // Older receivers clear the last image only on idle.
            if (mapWasEnabled && !mapSettings.options.map && displayedStyle != null) idle = true
            mapWasEnabled = mapSettings.options.map
            val showMap = !idle && displayedStyle == style && mapSettings.options.map &&
                !NavRuntime.alerts.blocksMap(now) && snapshot.fix != null &&
                (snapshot.drive.speed != null || snapshot.drive.guidance != null)
            maps.update(snapshot.simulation, style.takeIf { showMap }, now, mapSettings.options)
            if (debugCommands > 0 || queue.busy) continue
            if (now - pulseAt > 8000) pendingPulse = 0
            val opening = idle
            val version = pulseVersion
            val nav = if (now < nextSend) null else if (opening) idleJson else
                mapSettings.options.payload(snapshot.drive.copy(vibrate = pendingPulse), style).json()
                    .takeIf { it != last || pendingPulse > 0 }
            val message = queue.take(nav) ?: continue
            if (message.chunkIndex == 0) sendStarted = now
            try {
                val accepted = withContext(Dispatchers.IO) {
                    if (client.messagePending) false else {
                        client.sendMessage(APP, message.json.encodeToByteArray())
                        true
                    }
                }
                if (!accepted) {
                    queue.retry(message)
                    continue
                }
                if (client !== connection?.apps || message.image != null || !status.value.running) continue
                last = message.json
                if (opening) idle = status.value.apps?.none { it.id == APP } == true
                else if (version == pulseVersion) pendingPulse = 0
                nextSend = SystemClock.elapsedRealtime() + 1000
            } catch (e: IllegalStateException) {
                currentCoroutineContext().ensureActive()
                queue.retry(message)
                // RpkClient is still waiting for LIST/REQUEST_STATUS. Keep only the latest state and pending pulse.
                nextSend = maxOf(nextSend, SystemClock.elapsedRealtime() + 250)
            } catch (e: IOException) {
                if (client === connection?.apps) failed(LOST)
            }
        }
    }

    companion object {
        private const val APP = "com.wocami.wocanav"
        private const val LOST = "Mất kết nối với vòng, đang thử lại…"
        private const val SOCKET_HINT = "Kết nối đang bị Mi Fitness/Xiaomi giữ… Hãy kiểm tra kết nối Bluetooth."
    }
}
