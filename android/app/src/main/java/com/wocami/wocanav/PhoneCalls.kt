package com.wocami.wocanav

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.ContactsContract.PhoneLookup
import android.telecom.TelecomManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.wocami.wocanav.BandAlerts.Source
import com.wocami.wocanav.NavRuntime.record
import com.wocami.wocanav.protocol.NotificationProtocol.Reply
import kotlinx.coroutines.*

/** The callback owns call lifetime. Number broadcasts and dialer notifications only enrich it. */
@Suppress("DEPRECATION")
internal class PhoneCalls(private val context: Context, private val scope: CoroutineScope) {
    private val manager = context.getSystemService(TelephonyManager::class.java)
    private val alerts get() = NavRuntime.alerts
    private var registered = false
    private var listeningForNumber = false
    private var ringing = false
    private var lookup: Job? = null
    private var number = ""
    private var name = ""
    private var infoAt = 0L

    private fun granted(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
        override fun onCallStateChanged(state: Int) {
            if (!registered) return
            val incoming = state == TelephonyManager.CALL_STATE_RINGING
            if (incoming == ringing) return
            ringing = incoming
            if (incoming) {
                record("Điện thoại đang đổ chuông")
                if (SystemClock.elapsedRealtime() - infoAt > 2500) clearInfo()
                identify()
            } else {
                record("Điện thoại ngừng đổ chuông (trạng thái $state)")
                lookup?.cancel()
                clearInfo()
                alerts.end(Source.PHONE)
            }
        }
    }

    // TelephonyCallback provides no number. PHONE_STATE can arrive twice and in either order.
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED ||
                intent.getStringExtra(TelephonyManager.EXTRA_STATE) != TelephonyManager.EXTRA_STATE_RINGING) return
            val incoming = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
            if (!incoming.isNullOrBlank()) updateInfo("", incoming)
        }
    }

    fun dialerInfo(caller: String, uri: String?) {
        if (!registered) return
        val tel = uri?.let(Uri::parse)?.takeIf { it.scheme == "tel" }?.schemeSpecificPart
        updateInfo(caller, tel.orEmpty())
    }

    private fun updateInfo(caller: String, incoming: String) {
        if (caller.isBlank() && incoming.isBlank()) return
        if (!ringing && SystemClock.elapsedRealtime() - infoAt > 2500) clearInfo()
        infoAt = SystemClock.elapsedRealtime()
        val newNumber = incoming.isNotBlank() && incoming != number
        if (newNumber) number = incoming
        if (caller.isNotBlank()) name = caller
        if (ringing && alerts.ringing != Source.PHONE && (newNumber || lookup?.isActive != true)) identify()
    }

    private fun clearInfo() {
        number = ""
        name = ""
    }

    private fun identify() {
        lookup?.cancel()
        lookup = scope.launch {
            if (number.isBlank()) delay(if (name.isBlank()) 550 else 150)
            val tel = number
            val contact = if (tel.isBlank() || !granted(Manifest.permission.READ_CONTACTS)) null
                else withContext(Dispatchers.IO) {
                    runCatching {
                        val uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(tel))
                        context.contentResolver.query(uri, arrayOf(PhoneLookup.DISPLAY_NAME), null, null, null)
                            ?.use { if (it.moveToFirst()) it.getString(0) else null }
                    }.getOrNull()
                }
            val caller = contact.orEmpty().ifBlank { name }.ifBlank { tel }.ifBlank { "Cuộc gọi đến" }
            if (ringing) alerts.incoming(Source.PHONE, caller, tel)
        }
    }

    @SuppressLint("MissingPermission")
    fun refresh() {
        if (manager == null || !granted(Manifest.permission.READ_PHONE_STATE)) {
            close()
            return
        }
        if (!registered) runCatching {
            manager.registerTelephonyCallback(context.mainExecutor, callback)
            registered = true
        }.onFailure { record("Không theo dõi được trạng thái cuộc gọi") }
        if (registered && !listeningForNumber && granted(Manifest.permission.READ_CALL_LOG)) runCatching {
            ContextCompat.registerReceiver(context, receiver, IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED),
                ContextCompat.RECEIVER_EXPORTED)
            listeningForNumber = true
        }.onFailure { record("Không nhận được số gọi đến") }
    }

    @SuppressLint("MissingPermission")
    fun reply(reply: Reply) {
        if (reply != Reply.Reject && reply != Reply.Mute) return
        if (alerts.ringing != Source.PHONE || !ringing) {
            record("Bỏ qua $reply cho ${alerts.ringing ?: "cuộc gọi đã hết"}")
            return
        }
        runCatching {
            if (!granted(Manifest.permission.READ_PHONE_STATE) ||
                manager?.callStateForSubscription != TelephonyManager.CALL_STATE_RINGING) {
                record("Bỏ qua $reply vì không xác nhận được cuộc gọi đang đổ chuông")
                return
            }
            val telecom = context.getSystemService(TelecomManager::class.java) ?: return
            if (reply == Reply.Reject) {
                if (!granted(Manifest.permission.ANSWER_PHONE_CALLS)) record("Thiếu quyền từ chối cuộc gọi")
                else record(if (telecom.endCall()) "Đã từ chối cuộc gọi" else "Không từ chối được cuộc gọi")
            } else {
                telecom.silenceRinger()
                record("Đã yêu cầu tắt chuông")
            }
        }.onFailure { record("Android không cho phép $reply (${it.javaClass.simpleName})") }
    }

    fun close() {
        if (registered) runCatching { manager?.unregisterTelephonyCallback(callback) }
        if (listeningForNumber) runCatching { context.unregisterReceiver(receiver) }
        registered = false
        listeningForNumber = false
        lookup?.cancel()
        ringing = false
        clearInfo()
    }
}
