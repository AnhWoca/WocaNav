package com.wocami.wocanav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wocami.wocanav.data.CameraStatus
import com.wocami.wocanav.nav.*
import com.wocami.wocanav.ui.theme.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w394dp-h853dp-520dpi")
class HazardScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private val dir = File("../design/screenshots/hazards").apply { mkdirs() }

    private fun capture(name: String) {
        compose.waitForIdle()
        val root = compose.onRoot()
        val size = root.fetchSemanticsNode().size
        assertEquals(394f, size.width / 3.25f, 1f)
        assertEquals(853f, size.height / 3.25f, 1f)
        root.captureRoboImage(File(dir, "$name.png").absolutePath)
    }

    @Test fun settings() {
        var settings by mutableStateOf(DisplaySettings())
        var open by mutableStateOf(false)
        compose.setContent {
            WocaTheme {
                Box(Modifier.fillMaxSize().background(Bg).padding(top = 32.dp, bottom = 24.dp)) {
                    CompositionLocalProvider(LocalFitObserver provides { actual, max ->
                        assertTrue("Height $actual exceeds $max", actual <= max)
                    }) {
                        if (open) HazardOptions(settings, { settings = it }) { open = false }
                        else SpeedOptions(settings.copy(warning = 600), CameraStatus(failed = cameraOrigins),
                            "Chưa cập nhật", false, {}, {}, {},
                            openHazards = { open = true })
                    }
                }
            }
        }
        compose.onNodeWithText("Cảnh báo đường").assertIsDisplayed().performClick()
        HazardKind.entries.forEach { compose.onNodeWithText(it.label).assertIsOn() }
        compose.onNodeWithText("Chỉ rung, không đọc").assertIsOff()
        capture("settings")
        compose.onNodeWithText("Đường sắt").performClick()
        compose.onNodeWithText("Chỉ rung, không đọc").performClick()
        compose.runOnIdle {
            assertTrue(settings.hazardSilent)
            assertFalse(HazardKind.RAIL in settings.hazards)
        }
    }

    @Test fun chips() {
        var kind by mutableStateOf(HazardKind.LIGHT)
        compose.setContent {
            WocaTheme {
                val s = DisplaySettings()
                val warning = HazardWarning(Hazard(kind, Point(10.78, 106.68)), when (kind) {
                    HazardKind.LIGHT -> 120
                    HazardKind.RAIL -> 260
                    HazardKind.BUMP -> 80
                })
                val drive = sampleDrive.copy(camera = null, hazard = warning, bandHazard = warning,
                    guidance = sampleDrive.guidance!!.copy(dist = "450"))
                val status = NavStatus(running = true, fix = Fix(Point(10.77, 106.69), 22.0, 34), drive = drive)
                val mirror = rememberMirror(status, s, fixture = true).copy(payload = s.payload(drive, MapStyle.LIGHT))
                Box(Modifier.fillMaxSize().background(Bg).padding(top = 32.dp, bottom = 24.dp)) {
                    Directions(status, s, mirror, "Phố đi bộ Nguyễn Huệ") {}
                }
            }
        }
        HazardKind.entries.forEach { target ->
            compose.runOnIdle { kind = target }
            compose.onNodeWithContentDescription(target.label, substring = true).assertIsDisplayed()
            capture(target.key)
        }
    }
}
