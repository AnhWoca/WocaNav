package com.wocami.wocanav

import android.app.Notification
import android.app.Person
import android.os.Build
import android.os.SystemClock
import android.telecom.TelecomManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.wocami.wocanav.nav.Guidance
import com.wocami.wocanav.nav.MapsParser
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Instant
import java.time.ZoneId

class MapsListener : NotificationListenerService() {
    companion object {
        val current = MutableStateFlow<Guidance?>(null)
        private const val MAPS = "com.google.android.apps.maps"
    }
    private val learned by lazy { getSharedPreferences("turn-icons", MODE_PRIVATE) }
    private val settings by lazy { AlertSettings(this) }
    private val alerts get() = NavRuntime.alerts
    private val logged = mutableSetOf<String>()
    private var active: String? = null
    private var lastMapsChannel: String? = null

    override fun onListenerConnected() {
        active = null
        current.value = null
        val snapshot = runCatching { activeNotifications }.getOrNull() ?: return
        alerts.reconcile(snapshot.mapTo(mutableSetOf()) { it.key })
        // Restore Maps and the app picker without replaying old private messages.
        snapshot.sortedBy { it.postTime }.forEach {
            if (it.packageName != packageName) settings.observe(it.packageName)
            if (it.packageName == MAPS && it.isOngoing) readMaps(it)
        }
    }

    override fun onListenerDisconnected() {
        current.value = null
        active = null
        logged.clear()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        settings.observe(sbn.packageName)
        readMaps(sbn)
        runCatching { forward(sbn) }.onFailure { NavRuntime.record("Không đọc được thông báo ${sbn.packageName}") }
    }

    @Suppress("DEPRECATION")
    private fun forward(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = n.extras ?: return
        fun read(key: String) = extras.getCharSequence(key)?.toString()?.trim().orEmpty()
        val title = read(Notification.EXTRA_TITLE)
        if (n.category == Notification.CATEGORY_CALL) {
            val ongoingCall = Build.VERSION.SDK_INT >= 34 &&
                extras.getInt(Notification.EXTRA_CALL_TYPE) == Notification.CallStyle.CALL_TYPE_ONGOING
            val person = extras.getParcelable<Person>(Notification.EXTRA_CALL_PERSON)
            val caller = person?.name?.toString().orEmpty().ifBlank { title }
            if (pkg == getSystemService(TelecomManager::class.java)?.defaultDialerPackage) {
                if (!ongoingCall)
                    NavRuntime.phone?.dialerInfo(caller, person?.uri)
                return
            }
            if (pkg == AlertSettings.ZALO) {
                // CallStyle can mark an incoming call ongoing/foreground even while ringing.
                if (ongoingCall || pkg !in settings.allowed)
                    alerts.end(BandAlerts.Source.ZALO, sbn.key)
                else alerts.incoming(BandAlerts.Source.ZALO,
                    caller.ifBlank { read(Notification.EXTRA_TEXT) }.ifBlank { "Cuộc gọi Zalo" }, "Zalo", sbn.key)
                return
            }
        }
        alerts.end(BandAlerts.Source.ZALO, sbn.key)
        if (sbn.isOngoing || n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0 || pkg !in settings.allowed) return
        val last = extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.let {
            Notification.MessagingStyle.Message.getMessagesFromBundleArray(it).lastOrNull()
        }
        val sender = (last?.senderPerson?.name ?: last?.sender)?.toString().orEmpty().ifBlank { title }
        val text = last?.text?.toString() ?: read(Notification.EXTRA_BIG_TEXT).ifBlank { read(Notification.EXTRA_TEXT) }
        val time = Instant.ofEpochMilli(n.`when`.takeIf { it > 0 } ?: sbn.postTime).atZone(ZoneId.systemDefault())
        alerts.message(pkg, settings.label(pkg) ?: pkg, sender, text, sbn.key, time,
            SystemClock.elapsedRealtime(), NavRuntime.status.value.running && settings.callsOnly)
    }

    @Suppress("DEPRECATION")
    private fun readMaps(sbn: StatusBarNotification) {
        if (sbn.packageName == MAPS) {
            val info = "Maps category=${sbn.notification.category} channel=${sbn.notification.channelId}"
            if (info != lastMapsChannel) NavRuntime.record(info)
            lastMapsChannel = info
        }
        if (sbn.packageName != MAPS || !sbn.isOngoing) {
            if (sbn.key == active) onNotificationRemoved(sbn)
            return
        }
        runCatching {
            val n = sbn.notification
            val extras = n.extras ?: return
            if (BuildConfig.DEBUG && logged.add(sbn.key)) {
                extras.keySet().forEach { key ->
                    val value = runCatching {
                        when (val v = extras.get(key)) {
                            is Array<*> -> v.contentDeepToString()
                            else -> v.toString()
                        }
                    }.getOrDefault("?")
                    Log.d("WocaNav", "Maps $key=$value")
                }
            }
            fun read(key: String) = runCatching { extras.getCharSequence(key)?.toString() }.getOrNull().orEmpty()
            val title = read(Notification.EXTRA_TITLE)
            val text = read(Notification.EXTRA_TEXT)
            val big = read(Notification.EXTRA_BIG_TEXT)
            val sub = read(Notification.EXTRA_SUB_TEXT)
            if (n.category != Notification.CATEGORY_NAVIGATION && sbn.key != active &&
                !Regex("""\d\s*(km|m|mi|ft)\b""", RegexOption.IGNORE_CASE).containsMatchIn(title) &&
                MapsParser.keyword("$title $text $big") == null) return
            val guidance = MapsParser.parse(title, text, big, sub) { keyword ->
                runCatching { iconHash(n) }.getOrNull()?.let { hash ->
                    val key = hash.toString()
                    if (keyword != null && learned.getString(key, null) != keyword) {
                        learned.edit().putString(key, keyword).apply()
                    }
                    learned.getString(key, null) ?: learned.all.entries.minByOrNull {
                        java.lang.Long.bitCount(it.key.toLong() xor hash)
                    }?.takeIf { java.lang.Long.bitCount(it.key.toLong() xor hash) <= 3 }?.value as? String
                }
            } ?: return
            active = sbn.key
            current.value = guidance
        }.onFailure { if (BuildConfig.DEBUG) Log.d("WocaNav", "Không đọc được thông báo Maps", it) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        alerts.removed(sbn.key)
        logged.remove(sbn.key)
        if (active == sbn.key) {
            active = null
            current.value = null
        }
    }

    // 64-bit average hash. Composite transparent arrow pixels on an opaque neutral background.
    @Suppress("DEPRECATION")
    private fun iconHash(n: Notification): Long? {
        val large = n.getLargeIcon() ?: n.extras?.get(Notification.EXTRA_LARGE_ICON)
            ?: n.extras?.get(Notification.EXTRA_LARGE_ICON_BIG)
        val drawable = when (large) {
            is Icon -> large.loadDrawable(this)
            is Bitmap -> BitmapDrawable(resources, large)
            else -> null
        } ?: return null
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.GRAY)
        drawable.setBounds(0, 0, 8, 8)
        drawable.draw(canvas)
        val pixels = IntArray(64) { index ->
            val p = bitmap.getPixel(index % 8, index / 8)
            Color.red(p) * 3 + Color.green(p) * 6 + Color.blue(p)
        }
        val mean = pixels.average()
        val hash = pixels.fold(0L) { acc, pixel -> (acc shl 1) or if (pixel > mean) 1L else 0L }
        return hash.takeIf { java.lang.Long.bitCount(it) in 3..61 }
    }
}
