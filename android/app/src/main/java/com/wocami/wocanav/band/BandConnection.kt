package com.wocami.wocanav.band

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import com.wocami.wocanav.protocol.BandSession
import com.wocami.wocanav.protocol.BandApp
import com.wocami.wocanav.protocol.NotificationProtocol
import com.wocami.wocanav.protocol.RpkClient
import com.wocami.wocanav.protocol.SystemProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import java.io.IOException
import java.util.Locale
import java.util.UUID

/**
 * Opens an RFCOMM (Bluetooth Classic SPP) socket to the band and runs [BandSession] over it.
 * The band accepts only one companion connection.
 */
internal class BandConnection(
    private val context: Context,
    private val scope: CoroutineScope,
    private val log: (String) -> Unit,
    private val onState: (BandSession.State) -> Unit,
    private val onApps: (List<BandApp>) -> Unit,
    private val onConnectError: () -> Unit,
    private val onBattery: (SystemProtocol.BatteryUpdate) -> Unit,
    private val onReply: (NotificationProtocol.Reply) -> Unit,
) {
    private class Active(val session: BandSession, val icons: BandIcons) {
        val batteryRequests = Channel<Unit>(Channel.CONFLATED)
    }
    @Volatile private var authenticated: Active? = null
    private val notificationIo = Dispatchers.IO.limitedParallelism(1)

    fun requestBattery() = authenticated?.batteryRequests?.trySend(Unit)?.isSuccess == true

    // Preserve post/delete order. A submission belongs only to this authenticated socket.
    fun sendNotification(bytes: ByteArray, description: String): Boolean {
        val active = authenticated ?: return false
        scope.launch(notificationIo) {
            if (authenticated !== active) {
                log("Bỏ qua $description vì đã mất kết nối")
                return@launch
            }
            try {
                active.session.sendCommand(bytes, what = description) { active.icons.sent(bytes) }
            } catch (e: IOException) {
                log("Không gửi được $description")
                runCatching { socket?.close() }
            }
        }
        return true
    }

    @Volatile
    private var socket: BluetoothSocket? = null
    private var job: Job? = null
    @Volatile
    var apps: RpkClient? = null
        private set

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice, authKey: ByteArray) {
        disconnect()
        job = scope.launch(Dispatchers.IO) {
            var opened = false
            try {
                log("Đang mở kết nối SPP tới ${device.name} …")
                val s = openSocket(device)
                opened = true
                ensureActive()
                runSession(s, authKey, device.address)
            } catch (e: Exception) {
                if (isActive) log("Lỗi kết nối: ${e.message}")
            } finally {
                authenticated = null
                runCatching { socket?.close() }
                socket = null
                apps = null
                if (isActive) {
                    if (opened) onState(BandSession.State.Idle) else onConnectError()
                }
            }
        }
    }

    private suspend fun runSession(s: BluetoothSocket, authKey: ByteArray, address: String) = coroutineScope {
        log("Đã mở kết nối")
        val out = s.outputStream
        val session = BandSession(
            secretKey = authKey,
            phoneModel = Build.MODEL,
            apiLevel = Build.VERSION.SDK_INT,
            region = Locale.getDefault().language.take(2).uppercase(Locale.ROOT),
            write = { bytes -> synchronized(out) { out.write(bytes); out.flush() } },
            log = log,
        )
        val client = RpkClient(session, log, schedule = { ms, action ->
            launch {
                delay(ms)
                try {
                    action()
                } catch (e: IOException) {
                    log("Không gửi được tin: ${e.message}")
                    runCatching { s.close() }
                }
            }
        }, onApps = { if (isActive) onApps(it) })
        val icons = BandIcons(context, address, session, client, log)
        launch { icons.run() }
        var started = false
        session.onStateChanged = stateChanged@{ state ->
            if (!isActive) return@stateChanged
            if (state == BandSession.State.Authenticated && !started) {
                val active = Active(session, icons)
                authenticated = active
                started = true
                // Both jobs belong to this socket. Manual refreshes leave the five-minute timer intact.
                launch {
                    while (isActive) {
                        active.batteryRequests.trySend(Unit)
                        delay(5 * 60_000L)
                    }
                }
                launch {
                    try {
                        for (request in active.batteryRequests) {
                            session.sendCommand(SystemProtocol.batteryRequest(), what = "Đọc pin vòng")
                        }
                    } catch (e: IOException) {
                        log("Không đọc được pin vòng: ${e.message}")
                        runCatching { s.close() }
                    }
                }
                launch {
                    try {
                        syncBandClock(context, session, log)
                    } catch (e: IOException) {
                        log("Không đặt được giờ cho vòng: ${e.message}")
                        runCatching { s.close() }
                    }
                }
            }
            onState(state)
        }
        // A status request can follow authentication in the same socket read.
        client.companionId = context.packageName
        session.onCommand = { cmd ->
            val battery = SystemProtocol.battery(cmd)
            val reply = NotificationProtocol.reply(cmd)
            if (battery != null) {
                if (authenticated?.session === session) {
                    onBattery(battery)
                    if (battery.level == null && cmd.subtype != SystemProtocol.CMD_BATTERY) requestBattery()
                }
            } else if (reply != null) {
                log("Vòng trả lời 7/${cmd.subtype} $reply (status=${cmd.status()})")
                if (authenticated?.session === session) {
                    icons.handle(reply)
                    onReply(reply)
                }
            } else if (!client.handle(cmd)) log("Lệnh ${cmd.type}/${cmd.subtype}:\n${cmd.message.dump()}")
        }
        apps = client

        try {
            session.start()
            launch {
                delay(5000)
                session.onVersionTimeout()
            }
            val input = s.inputStream
            val buf = ByteArray(4096)
            while (isActive) {
                val n = input.read(buf)
                if (n < 0) break
                if (n > 0) session.onBytes(buf.copyOf(n))
            }
        } catch (e: IOException) {
            if (isActive) log("Mất kết nối: ${e.message}")
        } finally {
            coroutineContext[Job]?.cancelChildren()
            log("Kết nối đã đóng")
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun openSocket(device: BluetoothDevice): BluetoothSocket {
        suspend fun open(candidate: BluetoothSocket): BluetoothSocket {
            socket = candidate
            try {
                currentCoroutineContext().ensureActive()
                candidate.connect()
                return candidate
            } catch (e: Exception) {
                runCatching { candidate.close() }
                throw e
            }
        }
        return try {
            open(device.createRfcommSocketToServiceRecord(SPP_UUID))
        } catch (e: IOException) {
            currentCoroutineContext().ensureActive()
            log("Kết nối bảo mật thất bại (${e.message}), thử kết nối không bảo mật")
            open(device.createInsecureRfcommSocketToServiceRecord(SPP_UUID))
        }
    }

    fun disconnect() {
        authenticated = null
        job?.cancel()
        job = null
        runCatching { socket?.close() }
        socket = null
        apps = null
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")
    }
}
