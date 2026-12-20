package com.wocami.wocanav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wocami.wocanav.nav.DriveState
import com.wocami.wocanav.nav.MapStyle
import com.wocami.wocanav.ui.theme.Bg
import com.wocami.wocanav.ui.theme.WocaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w248dp-h740dp-640dpi")
class BandPreviewScreenshotTest {
    @get:Rule val compose = createComposeRule()
    private val out = File("../design/screenshots/band").apply { mkdirs() }
    private val drive = sampleDrive.copy(guidance = null, camera = null)

    @Test fun cameraLight() = capture("camera-light", sampleDrive, MapStyle.LIGHT)
    @Test fun cameraDark() = capture("camera-dark", sampleDrive, MapStyle.DARK)
    @Test fun driveLight() = capture("drive-light", drive, MapStyle.LIGHT)
    @Test fun driveDark() = capture("drive-dark", drive, MapStyle.DARK)

    private fun capture(name: String, state: DriveState, style: MapStyle) {
        val mirror = Mirror(DisplaySettings().payload(state, style), sample = true)
        compose.setContent {
            WocaTheme {
                Box(Modifier.fillMaxSize().background(Bg)) {
                    BandPreview(mirror, width = 248.dp)
                }
            }
        }
        compose.waitForIdle()
        val root = compose.onRoot()
        val size = root.fetchSemanticsNode().size
        assertEquals(992, size.width)
        assertEquals(2960, size.height)
        root.captureRoboImage(File(out, "$name.png").absolutePath)
    }
}
