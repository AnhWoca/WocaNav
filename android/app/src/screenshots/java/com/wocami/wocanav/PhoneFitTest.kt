package com.wocami.wocanav

import android.app.Activity
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.cancel
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.wocami.wocanav.nav.Point
import com.wocami.wocanav.nav.Limit
import com.wocami.wocanav.nav.MapTheme
import com.wocami.wocanav.data.CameraStatus
import com.wocami.wocanav.protocol.RpkClient
import com.wocami.wocanav.ui.theme.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.SQLiteMode
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w394dp-h853dp-520dpi")
class PhoneFitTest {
    @get:Rule val compose = createComposeRule()
    private val viewModel = lazy {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        MainViewModel(app, SavedStateHandle())
    }

    private val out = File("../design/screenshots/fit").apply { mkdirs() }
    private val problems = mutableListOf<String>()
    private val measurements = mutableListOf<Pair<Int, Int>>()
    private val name = mutableStateOf("")

    private fun render(content: @Composable (String) -> Unit) {
        compose.setContent {
            check(LocalDensity.current.density == 3.25f)
            CompositionLocalProvider(LocalFitObserver provides { height, available ->
                measurements.add(height to available)
            }) {
                WocaTheme { key(name.value) { if (name.value.isNotBlank()) content(name.value) } }
            }
        }
    }

    private fun shot(id: String, dialog: Boolean = false, click: String? = null) {
        compose.runOnIdle { measurements.clear(); name.value = id }
        compose.waitForIdle()
        if (click != null) {
            if (dialog) compose.runOnIdle { measurements.clear() }
            val node = compose.onNodeWithText(click, substring = click in listOf("Nhật ký (", "Mũi tên ở cua", "Chi tiết nguồn"))
            if (id == "pin") node.performTouchInput { longClick() } else node.performClick()
            if (id == "picker") compose.waitUntil(5_000) {
                compose.onAllNodesWithText("Ứng dụng 01").fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
        }
        val root = if (dialog) compose.onNode(isDialog()) else compose.onRoot()
        val bounds = root.fetchSemanticsNode().boundsInRoot
        Assert.assertEquals(394f, bounds.width / 3.25f, 1f)
        Assert.assertEquals(853f, bounds.height / 3.25f, 1f)
        if (id in listOf("home", "home-accent", "nav", "nav-warnings", "connect"))
            compose.onNodeWithText("82%", useUnmergedTree = true).assertIsDisplayed()
        root.captureRoboImage(File(out, "$id.png").absolutePath)
        val vertical = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        compose.onAllNodes(vertical, useUnmergedTree = true).fetchSemanticsNodes().forEach {
            if (id != "picker" && it.config[SemanticsProperties.VerticalScrollAxisRange].maxValue() > 0f) problems.add("$id scrolls")
        }
        if (measurements.isEmpty()) problems.add("$id missing measurement")
        if (id == "nav" || id == "nav-warnings") {
            // Both overlay stacks share one viewport, anchored to opposite edges of the map.
            val stacks = measurements.takeLast(2)
            Assert.assertEquals(2, stacks.size)
            Assert.assertTrue("$id overlays collide", stacks.sumOf { it.first } <= stacks.first().second)
        }
        val controls = compose.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes()
        controls.forEach {
            if (minOf(it.size.width, it.size.height) < 130) problems.add("$id small target ${it.size}: ${it.config}")
        }
        measurements.distinct().forEach { (actual, max) ->
            println("$id: ${actual / 3.25f} dp / ${max / 3.25f} dp")
            if (actual > max || actual > 797 * 3.25f + 1) problems.add("$id: $actual px > $max px")
        }
    }

    @After fun fits() {
        if (viewModel.isInitialized()) {
            viewModel.value.viewModelScope.cancel()
            WorkManagerTestInitHelper.closeWorkDatabase()
        }
        Assert.assertTrue(problems.joinToString(), problems.isEmpty())
    }

    @Test fun mockups() {
        render { id -> PhonePreview(Screen.valueOf(id.substringBefore('-').uppercase()), !id.endsWith("-accent"),
            battery = BandBattery(82, false, 0)) }
        Screen.entries.take(7).forEach { shot(it.name.lowercase()) }
        shot("home-accent")
    }

    @Test fun batteryStates() {
        render { id ->
            val battery = when (id) {
                "battery-amber" -> BandBattery(20, false, 0)
                "battery-red" -> BandBattery(10, false, 0)
                "battery-charging" -> BandBattery(100, true, 0)
                else -> null
            }
            PhonePreview(Screen.HOME, battery = battery)
        }
        shot("battery-unknown")
        compose.onNodeWithContentDescription("Pin vòng", useUnmergedTree = true).assertDoesNotExist()
        shot("battery-amber")
        compose.onNodeWithText("20%", useUnmergedTree = true).assertIsDisplayed()
        shot("battery-red")
        compose.onNodeWithText("10%", useUnmergedTree = true).assertIsDisplayed()
        shot("battery-charging")
        compose.onNodeWithContentDescription("Pin vòng đang sạc", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("100%", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun welcomeAndShare() {
        render { id ->
            when (id) {
                "welcome" -> WelcomeTile(850f) {}
                "arrow" -> WelcomeTile(2000f) {}
                else -> {
                    PhonePreview(Screen.HOME)
                    val place = Destination("Hồ Hoàn Kiếm", "Hoàn Kiếm, Hà Nội",
                        Point(21.0288, 105.8522), listOf("Ga Hà Nội"))
                    val request = when (id) {
                        "share-loading" -> ShareRequest(loading = true)
                        "share-invalid" -> ShareRequest()
                        else -> ShareRequest(place)
                    }
                    DestinationSheet(request, Point(21.04, 105.83), id == "share-start",
                        "Cần cấp quyền Vị trí chính xác rồi nhấn bắt đầu.".takeIf { id == "share-error" }, {}) {}
                }
            }
        }
        shot("welcome")
        shot("arrow")
        listOf("share", "share-loading", "share-invalid", "share-start", "share-error").forEach { shot(it, dialog = true) }
    }

    @Test fun setupAndSettings() {
        val vm = viewModel.value
        render { id ->
            val activity = LocalContext.current as Activity
            val phone = remember { PhoneSettings(activity) {} }
            val status = NavStatus()
            val guide = guideStatus(phone.checks, false, status.connection, null, null, true)
            Box(Modifier.fillMaxSize().background(Bg).padding(top = 32.dp, bottom = 24.dp)) {
                when (id) {
                    "ride" -> Page { Header("Loại xe & giọng nói") {}; RideOptions() }
                    "alerts" -> AlertsPage(vm, status, phone) {}
                    "debug" -> BandTestScreen(vm) {}
                    else -> GuideScreen(vm, GuideStep.valueOf(id.removePrefix("guide-").uppercase()), status, phone, guide) {}
                }
            }
        }
        GuideStep.entries.forEach { shot("guide-" + it.name.lowercase()) }
        shot("ride")
        shot("alerts")
        shot("debug")
    }

    @Test fun panelsAndBusyStates() {
        val vm = viewModel.value
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        // Exercise the only scrollable panel with more installed apps than it can display.
        repeat(20) { i ->
            val pkg = "test.notifications.app$i"
            shadowOf(app.packageManager).installPackage(PackageInfo().apply {
                packageName = pkg
                applicationInfo = ApplicationInfo().apply {
                    packageName = pkg
                    nonLocalizedLabel = "Ứng dụng " + (i + 1).toString().padStart(2, '0')
                }
            })
            AlertSettings(app).observe(pkg)
        }
        val book = (1..10).fold(PlaceBook()) { b, i -> b.visit(Destination("Địa điểm $i", "Hà Nội"), i.toLong()) }
        render { id ->
            val activity = LocalContext.current as Activity
            val phone = remember { PhoneSettings(activity) {} }
            val status = NavStatus(install = RpkClient.InstallProgress(54), drive = sampleDrive)
            val settings = DisplaySettings(theme = MapTheme.AUTO, warning = 600)
            val mirror = rememberMirror(status, settings, fixture = true)
            val device = DeviceUi(status, mirror, phone.checks, false, AppState.WAITING)
            val guide = guideStatus(phone.checks, false, status.connection, null, null, true)
            if (id in listOf("size", "info", "light", "hand")) PhonePreview(Screen.SETTINGS)
            else if (id == "remove") PhonePreview(Screen.CONNECT)
            else Box(Modifier.fillMaxSize().background(Bg).padding(top = 32.dp, bottom = 24.dp)) {
                when (id) {
                    "setup-home", "recent", "journey", "pin" -> Frame(Screen.HOME, "", {}) {
                        Home(device, GuideStep.PHONE, {}, {}, {}, {}, {}, book)
                    }
                    "nav-warnings" -> Directions(status.copy(running = true, battery = BandBattery(82, false, 0), drive = sampleDrive.copy(
                        speed = 67, limit = Limit(50, estimated = true), motorway = true)), settings, mirror, "Hà Nội") {}
                    "install", "bluetooth" -> Frame(Screen.CONNECT, "", {}) {
                        Connection(device, {}, {}, {}, {}, {}, {}, {}) { PairedDevices(vm, phone, status, device) }
                    }
                    "auto-map", "turn" -> MapOptions(settings, mirror, {}) {}
                    "sources", "update-failed" -> SpeedOptions(settings,
                        CameraStatus(navSources = mapOf("osm" to 88, "here" to 52, "tomtom" to 21, "local" to 7),
                            failed = cameraOrigins), "Chưa cập nhật", false, {}, {}, {}) { CameraTools(vm) }
                    "permissions", "picker" -> AlertsPage(vm, status, phone) {}
                    "paste", "guide-details" -> GuideScreen(vm, GuideStep.KEY, status, phone, guide) {}
                    "vibration-options", "over-options" -> Vibration(settings, {}, {}, {})
                    "vehicle", "voice" -> Page { Header("Loại xe & giọng nói") {}; RideOptions() }
                    else -> if (id.startsWith("permission-")) GuideScreen(vm, GuideStep.PHONE, status, phone, guide) {}
                        else BandTestScreen(vm) {}
                }
            }
        }
        shot("setup-home")
        shot("install")
        shot("auto-map")
        shot("update-failed")
        shot("nav-warnings")
        shot("paste", click = "Dán khóa")
        shot("guide-details", click = "Chi tiết")
        PhoneItem.entries.forEach { shot("permission-" + it.name.lowercase(), dialog = true, click = it.label) }
        mapOf("turn" to "Mũi tên ở cua", "sources" to "Chi tiết nguồn", "recent" to "Tất cả (10)",
            "journey" to "Chi tiết", "pin" to "Địa điểm 10", "remove" to "Gỡ bỏ",
            "size" to "Cỡ & vị trí", "info" to "Thông tin", "light" to "Độ sáng", "hand" to "Tay đeo",
            "over-options" to "Quá tốc độ",
            "permissions" to "Chi tiết", "bluetooth" to "Thiết bị đã ghép đôi",
            "debug-key" to "Khóa xác thực", "debug-app" to "App trên vòng", "debug-connect" to "Chọn vòng và kết nối",
            "debug-log" to "Nhật ký (", "debug-message" to "Chi tiết", "vibration-options" to "Camera",
            "vehicle" to "Loại xe", "voice" to "Cảnh báo bằng giọng nói", "picker" to "Chọn ứng dụng gửi thông báo"
        ).forEach { (file, label) -> shot(file, dialog = true, click = label) }
    }
}
