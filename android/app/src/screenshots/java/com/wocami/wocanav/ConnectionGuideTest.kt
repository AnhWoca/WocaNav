package com.wocami.wocanav

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.wocami.wocanav.ui.theme.WocaTheme
import com.wocami.wocanav.ui.theme.Bg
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
class ConnectionGuideTest {
    @get:Rule val compose = createComposeRule()

    @Test fun swipeThroughGuide() {
        val dir = File("../design/screenshots/guide-sheet").apply { mkdirs() }
        val open = mutableStateOf(false)
        compose.setContent {
            WocaTheme {
                val status = NavStatus()
                val mirror = rememberMirror(status, DisplaySettings(), fixture = true)
                val device = DeviceUi(status, mirror, PhoneItem.entries.associateWith { false }, false, AppState.WAITING)
                Box(Modifier.fillMaxSize().background(Bg).padding(top = 32.dp, bottom = 24.dp)) {
                    Frame(Screen.CONNECT, "", {}) {
                        Connection(device, {}, {}, {}, {}, {}, {}, {}, explainKey = { open.value = true })
                    }
                }
                if (open.value) ConnectionGuideSheet(true, LogImport.Idle, {}, {}, { open.value = false }, reducedMotion = true)
            }
        }
        compose.onNodeWithText("Xem hướng dẫn").assertIsDisplayed().performClick()
        val root = compose.onNode(isDialog())
        val bounds = root.fetchSemanticsNode().boundsInRoot
        assertEquals(394f, bounds.width / 3.25f, 1f)
        assertEquals(853f, bounds.height / 3.25f, 1f)
        ConnectionStep.entries.forEachIndexed { index, step ->
            if (index > 0) compose.onNode(hasScrollToIndexAction()).performTouchInput { swipeLeft() }
            compose.onNodeWithText("Hướng dẫn kết nối").assertIsDisplayed()
            compose.onNodeWithContentDescription("Đóng").assertIsDisplayed()
            compose.onNodeWithText(step.caption).assertIsDisplayed()
            step.actions(true).forEach { compose.onNodeWithText(it.label).assertIsDisplayed() }
            root.captureRoboImage(File(dir, "${index+1}-${step.name.lowercase()}.png").absolutePath)
        }
    }

    @Test fun shortcutOpensPickerThenAllowsRetryAndClosesOnlyOnSuccess() {
        val result = mutableStateOf<LogImport>(LogImport.Idle)
        var picks = 0
        var closed = false
        var store = false
        compose.setContent {
            WocaTheme {
                ConnectionGuideSheet(false, result.value, { store = true }, { picks++ },
                    { closed = true }, reducedMotion = true)
            }
        }
        compose.onNodeWithText("Cài Mi Fitness").performClick()
        compose.runOnIdle { assertTrue(store) }
        compose.onNodeWithText("Đã lưu nhật ký").performClick()
        compose.onNodeWithText(ConnectionStep.FILES.caption).assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, picks); result.value = LogImport.Failed }
        compose.onNodeWithText(LogImport.Failed.notice).assertIsDisplayed()
        compose.onNodeWithText("Chọn tệp nhật ký").performClick()
        compose.runOnIdle {
            assertEquals(2, picks)
            assertFalse(closed)
            result.value = LogImport.Saved("a4bc…def4")
        }
        compose.onNodeWithText("Đã đọc khóa: a4…f4").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(2200)
        compose.runOnIdle { assertTrue(closed) }
    }

    @Test fun touchingSheetPausesAutoAdvanceUntilRelease() {
        compose.setContent {
            WocaTheme {
                ConnectionGuideSheet(true, LogImport.Idle, {}, {}, {}, reducedMotion = false)
            }
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        val title = compose.onNodeWithText("Hướng dẫn kết nối")
        title.performTouchInput { down(center) }
        // Flush Android layout passes between the timer and the pager animation.
        fun advancePastOnePage() {
            repeat(10) {
                compose.mainClock.advanceTimeBy(440)
                compose.waitForIdle()
            }
        }
        advancePastOnePage()
        compose.onNodeWithText(ConnectionStep.HOME.caption).assertIsDisplayed()
        title.performTouchInput { up() }
        advancePastOnePage()
        compose.onNodeWithText(ConnectionStep.PROFILE.caption).assertIsDisplayed()
        compose.mainClock.autoAdvance = true
    }

    @Test fun requestsZipFromWearableLog() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val types = arrayOf("application/zip", "application/x-zip-compressed")
        val intent = WearableLogPicker.createIntent(context, types)
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
        assertArrayEquals(types, intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES))
        val folder = intent.getParcelableExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri::class.java)
        assertEquals("primary:Download/wearablelog", DocumentsContract.getDocumentId(folder!!))
    }
}
