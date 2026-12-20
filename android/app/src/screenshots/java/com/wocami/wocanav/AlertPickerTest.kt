package com.wocami.wocanav

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.drawable.ColorDrawable
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wocami.wocanav.ui.theme.WocaTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w394dp-h853dp-520dpi")
class AlertPickerTest {
    @get:Rule val compose = createComposeRule()

    @Test fun sectionsShortcutsSearchAndSelectionFitPhone() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = AlertSettings(context)
        val pm = shadowOf(context.packageManager)
        val apps = linkedMapOf(
            AlertSettings.ZALO to "Zalo", "com.facebook.orca" to "Messenger",
            "com.google.android.apps.messaging" to "Messages", "com.google.android.dialer" to "Phone",
            "org.telegram.messenger" to "Telegram", "com.google.android.gm" to "Gmail",
            "test.d" to "Duy", "test.dd" to "Đăng", "test.e" to "Em",
        )
        repeat(20) { apps["test.app.with.a.very.long.package.name.$it"] = "Ứng dụng số $it" }
        for ((pkg, label) in apps) {
            pm.installPackage(PackageInfo().apply {
                packageName = pkg
                applicationInfo = ApplicationInfo().apply {
                    packageName = pkg
                    nonLocalizedLabel = label
                }
            })
            pm.setApplicationIcon(pkg, ColorDrawable(0xff4488aa.toInt()))
            prefs.observe(pkg)
        }
        prefs.allowed = setOf(AlertSettings.ZALO)
        val choices = prefs.choices()
        assertEquals(6, choices.shortcuts.size)
        assertEquals(listOf("Duy", "Đăng", "Em"), choices.apps.filter { it.pkg in setOf("test.d", "test.dd", "test.e") }.map { it.name })
        compose.setContent {
            var selected by remember { mutableStateOf(prefs.allowed) }
            WocaTheme {
                AlertPicker(prefs, selected, {}) { pkg, on ->
                    selected = if (on) selected + pkg else selected - pkg
                    prefs.allowed = selected
                }
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Đã chọn").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        compose.onNode(isDialog()).assertWidthIsEqualTo(394.dp).assertHeightIsEqualTo(853.dp)
        compose.onNodeWithText("Xong").assertIsDisplayed()
        compose.onNodeWithText("Ứng dụng khác").assertIsDisplayed()
        compose.onNodeWithText(AlertSettings.ZALO).assertIsOn().assertHeightIsEqualTo(56.dp)
        compose.onNode(isDialog()).captureRoboImage(File("build/reports/alert-picker.png").absolutePath)
        compose.onNodeWithText("Tin nhắn").performClick()
        compose.onNodeWithText("com.google.android.apps.messaging").assertIsOn().performClick()
        compose.runOnIdle { assertEquals(setOf(AlertSettings.ZALO), prefs.allowed) }
        val input = compose.onNodeWithContentDescription("Tìm ứng dụng")
        input.performTextInput("PACKAGE.NAME.19")
        compose.onNodeWithText("Ứng dụng số 19").assertIsDisplayed().performClick()
        compose.onNodeWithText("Đã chọn").assertIsDisplayed()
        compose.onNodeWithText("Ứng dụng khác").assertDoesNotExist()
        input.performTextReplacement("không có kết quả")
        compose.onNodeWithText("Không tìm thấy ứng dụng").assertIsDisplayed()
        compose.onNodeWithContentDescription("Xóa tìm kiếm").performClick()
        compose.onNodeWithText("Ứng dụng khác").assertIsDisplayed()
    }
}
