package com.wocami.wocanav

import android.Manifest.permission.*
import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.wocami.wocanav.protocol.BandSession

private const val MI_FITNESS = "com.xiaomi.wearable"

internal val callPermissions = linkedMapOf(
    READ_PHONE_STATE to "Báo cuộc gọi đến",
    READ_CALL_LOG to "Nhận số gọi đến (nhật ký cuộc gọi)",
    READ_CONTACTS to "Tra tên trong danh bạ",
    ANSWER_PHONE_CALLS to "Từ chối cuộc gọi từ vòng"
)

internal fun runtimePermissions(sdk: Int) = mapOf(
    PhoneItem.NEARBY to listOf(BLUETOOTH_CONNECT, BLUETOOTH_SCAN),
    PhoneItem.LOCATION to listOf(ACCESS_COARSE_LOCATION, ACCESS_FINE_LOCATION),
    PhoneItem.NOTIFICATIONS to if (sdk >= 33) listOf(POST_NOTIFICATIONS) else emptyList(),
    PhoneItem.CALLS to callPermissions.keys.toList()
)

internal fun missingPermissions(requested: List<String>, granted: Set<String>): List<String> =
    requested.filter { it !in granted || (it == ACCESS_COARSE_LOCATION && ACCESS_FINE_LOCATION !in granted) }

internal class PhoneSettings(
    private val activity: Activity,
    private val request: (Array<String>) -> Unit
) {
    private val prefs = activity.getSharedPreferences("guide", 0)
    private val listener = ComponentName(activity, MapsListener::class.java)
    private val packageUri = Uri.parse("package:${activity.packageName}")
    private val runtime = runtimePermissions(Build.VERSION.SDK_INT)
    private val permissions = runtime.values.flatten()
    val granted = permissions.filterTo(mutableSetOf()) {
        activity.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }
    val xiaomi = listOf(Build.MANUFACTURER, Build.BRAND).any {
        it.lowercase() in setOf("xiaomi", "redmi", "poco")
    }
    val miFitness = runCatching { activity.packageManager.getApplicationInfo(MI_FITNESS, 0) }.isSuccess
    private val manager = activity.getSystemService(NotificationManager::class.java)
    val checks = PhoneItem.entries.associateWithTo(mutableStateMapOf()) { item ->
        when (item) {
            PhoneItem.LISTENER -> manager.isNotificationListenerAccessGranted(listener)
            PhoneItem.BATTERY -> activity.getSystemService(PowerManager::class.java)
                .isIgnoringBatteryOptimizations(activity.packageName)
            PhoneItem.AUTOSTART, PhoneItem.UNRESTRICTED -> prefs.getBoolean(item.name, false)
            PhoneItem.NOTIFICATIONS -> manager.areNotificationsEnabled() && granted.containsAll(runtime.getValue(item))
            else -> granted.containsAll(runtime.getValue(item))
        }
    }
    val missing = missingPermissions(permissions, granted)
    fun needsRequest(item: PhoneItem) = runtime[item].orEmpty().any { it in missing }

    fun setManual(item: PhoneItem, checked: Boolean) {
        require(item.manual)
        prefs.edit().putBoolean(item.name, checked).apply()
        checks[item] = checked
    }

    private fun open(vararg intents: Intent) {
        for (intent in intents) {
            if (runCatching { activity.startActivity(intent) }.isSuccess) return
        }
        Toast.makeText(activity, "Không mở được mục này. Hãy vào Cài đặt trên điện thoại.", Toast.LENGTH_LONG).show()
    }

    private fun details() = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri)
    fun openBluetooth() = open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    fun openMiFitness() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$MI_FITNESS")))
    fun launchMiFitness() {
        val launch = activity.packageManager.getLaunchIntentForPackage(MI_FITNESS)
        if (launch != null) open(launch)
        else open(
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$MI_FITNESS")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$MI_FITNESS"))
        )
    }
    fun requestAll() = request(missing.toTypedArray())

    fun enable(item: PhoneItem, single: String? = null) {
        val needed = missingPermissions(single?.let { listOf(it) } ?: runtime[item].orEmpty(), granted)
        if (needed.isNotEmpty()) {
            request(needed.toTypedArray())
            return
        }
        when (item) {
            PhoneItem.LISTENER -> open(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener.flattenToString()),
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            )
            PhoneItem.BATTERY -> if (checks[item] == true) open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                else open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri), details())
            PhoneItem.NOTIFICATIONS -> open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName), details())
            PhoneItem.AUTOSTART -> open(Intent().setClassName("com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"), details())
            else -> open(details())
        }
    }

    fun openDetails() = open(details())
}

@Composable
internal fun rememberPhoneSettings(vm: MainViewModel, status: NavStatus): PhoneSettings {
    val activity = LocalContext.current as ComponentActivity
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshKey()
                vm.places.refresh()
                revision++
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        revision++
        NavService.ensureLink(activity)
    }
    val phone = remember(activity, revision) {
        PhoneSettings(activity) { launcher.launch(it) }
    }
    LaunchedEffect(revision, status.connection) {
        if (status.connection == BandSession.State.Authenticated && status.install?.active != true) vm.listApps()
    }
    return phone
}
