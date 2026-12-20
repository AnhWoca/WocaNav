package com.wocami.wocanav

import android.content.Context
import android.os.SystemClock
import com.wocami.wocanav.nav.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.update
import java.time.LocalTime

internal class MapSettings(context: Context) {
    private val store = DisplayStore(context)
    var options = store.read()
        private set
    private val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        options = store.read()
    }
    fun observe() = store.prefs.registerOnSharedPreferenceChangeListener(listener)
    fun close() = store.prefs.unregisterOnSharedPreferenceChangeListener(listener)
    fun style() = (debugOverride ?: options.theme).resolve(LocalTime.now().hour)

    companion object {
        // Debug intents never overwrite the user's saved preference.
        var debugOverride: MapTheme? = null
    }
}

/** One render or transfer at a time. Keep following the course even when the link is busy. */
internal class BandMaps(private val context: Context, private val scope: CoroutineScope,
                        private val queue: BandSendQueue, private val onReady: () -> Unit) {
    private var renderer: BandMapRenderer? = null
    private var rendering: Job? = null
    private var frames = MapFrames()
    private var latency = MapLatency()
    private var missingAck: Job? = null
    private var currentStyle: MapStyle? = null
    private var currentRoute: List<Point>? = null
    private var currentOptions: DisplaySettings? = null
    private var retryAt = 0L

    fun stop() {
        rendering?.cancel()
        rendering = null
        renderer = null
        currentStyle = null
        currentRoute = null
        retryAt = 0
        queue.replaceImage(null)
        NavRuntime.status.update { it.copy(bandMap = null) }
    }

    fun reset() {
        stop()
        frames = MapFrames()
        resetLatency()
    }

    fun resetLatency() {
        missingAck?.cancel()
        missingAck = null
        latency = MapLatency()
        NavRuntime.status.update { it.copy(mapLatencyMs = null) }
    }

    fun updateFix(fix: Fix?) = frames.offer(fix, latency.median)

    fun sent(image: BandImage, sendMs: Long) {
        latency.sent(image.id, image.fixAt, image.renderMs, sendMs)
    }

    private fun watchForAck() {
        if (missingAck == null) missingAck = scope.launch {
            delay(30_000)
            if (latency.median == null) NavRuntime.warn(
                "⚠ CẢNH BÁO: Sau 30 giây chưa nhận ACK bản đồ 20/9 từ vòng. Đang dùng độ trễ 1.000 ms.")
        }
    }

    fun receive(json: String, now: Long) {
        val line = latency.receive(json, now) ?: return
        missingAck?.cancel()
        NavRuntime.record(line)
        NavRuntime.status.update { it.copy(mapLatencyMs = latency.median) }
    }

    fun update(simulation: Boolean, style: MapStyle?, now: Long, options: DisplaySettings) {
        if (style == null) {
            if (currentStyle != null) stop()
            return
        }
        val route = NavRuntime.status.value.trip?.route?.points ?: HanoiDrive.points.takeIf { simulation }
        if (style != currentStyle || options != currentOptions || currentRoute !== route) {
            currentOptions = options
            stop()
            currentStyle = style
            currentRoute = route
            frames.restart()
        }
        val frame = frames.take(now, rendering?.isActive == true || queue.hasImage || now < retryAt) ?: return
        val id = ++nextId
        rendering = scope.launch {
            try {
                val map = renderer ?: BandMapRenderer(context.applicationContext, style, route, options).also { renderer = it }
                queue.replaceImage(map.render(id, options.cameraFor(frame.camera)).copy(fixAt = frame.fix.arrivedAt))
                watchForAck()
                onReady()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                renderer = null
                retryAt = SystemClock.elapsedRealtime() + 5000
                NavRuntime.record("Không dựng được bản đồ id=$id: ${e.message}")
            }
        }
    }

    private companion object {
        var nextId = 0
    }
}
