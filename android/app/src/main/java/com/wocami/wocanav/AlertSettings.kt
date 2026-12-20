package com.wocami.wocanav

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import android.telecom.TelecomManager
import java.text.Collator
import java.util.Locale

internal data class AlertApp(val pkg: String, val name: String)
internal data class AlertChoices(val apps: List<AlertApp>, val shortcuts: Map<String, String>)

internal class AlertSettings(private val context: Context) {
    private val prefs = context.getSharedPreferences("notifications", Context.MODE_PRIVATE)
    var keepLink: Boolean
        get() = prefs.getBoolean("keepLink", true)
        set(value) = prefs.edit().putBoolean("keepLink", value).apply()
    var callsOnly: Boolean
        get() = prefs.getBoolean("callsOnly", true)
        set(value) = prefs.edit().putBoolean("callsOnly", value).apply()

    private fun defaults() = setOfNotNull(ZALO, "com.facebook.orca", "com.google.android.apps.messaging",
        runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull())

    var allowed: Set<String>
        get() = prefs.getStringSet("allowed", null) ?: defaults()
        set(value) = prefs.edit().putStringSet("allowed", value.toSet()).apply()

    fun observe(pkg: String) {
        val seen = prefs.getStringSet("seen", null).orEmpty()
        if (pkg !in seen) prefs.edit().putStringSet("seen", seen + pkg).apply()
    }

    @Suppress("DEPRECATION")
    fun label(pkg: String): String? = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString().ifBlank { pkg }
    }.getOrNull()

    // Include known posters as well as installed launchable apps with notification permission.
    @Suppress("DEPRECATION")
    fun choices(): AlertChoices {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val candidates = pm.queryIntentActivities(launcher, 0).map { it.activityInfo.packageName }
            .filter { pm.checkPermission(Manifest.permission.POST_NOTIFICATIONS, it) == PackageManager.PERMISSION_GRANTED }
        val sms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        val phone = runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
        val common = linkedMapOf(
            "Zalo" to listOf(ZALO),
            "Messenger" to listOf("com.facebook.orca"),
            "Tin nhắn" to listOfNotNull(sms, "com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging"),
            "Điện thoại" to listOfNotNull(phone, "com.google.android.dialer", "com.android.dialer", "com.samsung.android.dialer"),
            "Telegram" to listOf("org.telegram.messenger", "org.telegram.messenger.web"),
            "Gmail" to listOf("com.google.android.gm"),
        )
        val packages = allowed + prefs.getStringSet("seen", null).orEmpty() + candidates +
            common.values.flatten() - context.packageName
        val collator = Collator.getInstance(Locale.forLanguageTag("vi-VN")).apply { strength = Collator.SECONDARY }
        val apps = packages.mapNotNull { pkg -> label(pkg)?.let { AlertApp(pkg, it) } }
            .sortedWith(compareBy<AlertApp, String>(collator) { it.name }.thenBy { it.pkg })
        val installed = apps.mapTo(hashSetOf()) { it.pkg }
        val shortcuts = common.mapNotNull { (title, options) ->
            options.firstOrNull { it in installed }?.let { it to title }
        }.toMap()
        return AlertChoices(apps, shortcuts)
    }

    companion object {
        const val ZALO = "com.zing.zalo"
    }
}
