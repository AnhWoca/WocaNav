package com.wocami.wocanav.band

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.core.content.ContextCompat
import com.wocami.wocanav.BuildConfig
import com.wocami.wocanav.protocol.BandSession
import com.wocami.wocanav.protocol.XiaomiCommands
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal const val ACTION_SET_CLOCK = "com.wocami.wocanav.SET_CLOCK"

/** Runs on the authenticated session's IO scope. Disconnecting cancels the collector. */
internal suspend fun syncBandClock(context: Context, session: BandSession, log: (String) -> Unit) {
    val format = DateTimeFormatter.ofPattern("HH:mm:ss xxx")
    callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(Unit)
            }
        }
        val filter = IntentFilter(Intent.ACTION_TIME_CHANGED).apply {
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            if (BuildConfig.DEBUG) addAction(ACTION_SET_CLOCK)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        trySend(Unit) // Initial sync, once per authenticated connection.
        awaitClose { context.unregisterReceiver(receiver) }
    }.collect {
        val now = ZonedDateTime.now()
        val command = XiaomiCommands.clockCommand(now, DateFormat.is24HourFormat(context))
        session.sendCommand(command, what = "set clock") {
            log("Đã gửi giờ cho vòng: ${now.format(format)}")
        }
    }
}
