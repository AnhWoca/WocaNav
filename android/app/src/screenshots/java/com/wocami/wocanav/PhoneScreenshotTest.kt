package com.wocami.wocanav

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.*
import com.wocami.wocanav.ui.theme.WocaTheme
import org.junit.Assert.assertEquals
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
class PhoneScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test fun customizeAndChangePuck() {
        val screen = mutableStateOf(Screen.SETTINGS)
        val settings = mutableStateOf(DisplaySettings())
        compose.setContent {
            WocaTheme {
                val s = settings.value
                val mirror = rememberMirror(NavStatus(), s, fixture = true)
                if (screen.value == Screen.SETTINGS)
                    Customize(s, mirror, { settings.value = it }, { screen.value = it }, {})
                else MapOptions(s, mirror, { settings.value = it }) { screen.value = Screen.SETTINGS }
            }
        }
        compose.onNodeWithText("Cỡ & vị trí").performClick()
        compose.onNodeWithText("Lớn").performClick()
        compose.runOnIdle { assertEquals(1, settings.value.size) }
        compose.onNodeWithText("Bản đồ").performClick()
        compose.onNodeWithContentDescription("Xe máy").assertIsDisplayed().performClick()
        compose.onNodeWithText("Tối").performClick()
        compose.runOnIdle {
            assertEquals(2, settings.value.position)
            assertEquals(com.wocami.wocanav.nav.MapTheme.DARK, settings.value.theme)
        }
    }

    @Test fun gallery() {
        val dir = File("../design/screenshots/compose").apply { mkdirs() }
        val screen = mutableStateOf(Screen.SETTINGS)
        compose.setContent { PhonePreview(screen.value) }
        Screen.entries.take(7).forEachIndexed { i, target ->
            compose.runOnIdle { screen.value = target }
            compose.waitForIdle()
            compose.onRoot().captureRoboImage(File(dir, "${i + 1}.png").absolutePath)
        }
    }
}
