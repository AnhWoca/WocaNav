package com.wocami.wocanav

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.wocami.wocanav.nav.Point
import com.wocami.wocanav.ui.theme.WocaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-mdpi")
class ShareUiTest {
    @get:Rule val compose = createComposeRule()
    private val place = Destination("Hồ Hoàn Kiếm", "Hoàn Kiếm, Hà Nội", Point(21.0288, 105.8522), listOf("Ga Hà Nội"))

    @Test fun manifestAcceptsOnlyTheExpectedMapsPaths() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fun resolves(intent: Intent) = context.packageManager.resolveActivity(
            intent.setPackage(context.packageName), PackageManager.MATCH_DEFAULT_ONLY
        )?.activityInfo?.name == MainActivity::class.java.name
        assertEquals(true, resolves(Intent(Intent.ACTION_SEND).setType("text/plain")))
        assertEquals(false, resolves(Intent(Intent.ACTION_SEND).setType("image/jpeg")))
        for (url in listOf("geo:21,105", "https://maps.app.goo.gl/abc", "https://goo.gl/maps/abc",
            "https://www.google.com/maps/place/abc", "https://www.google.com/maps?q=21,105")) {
            assertEquals(url, true, resolves(Intent(Intent.ACTION_VIEW, Uri.parse(url))))
        }
        for (url in listOf("https://goo.gl/abc", "https://www.google.com/search?q=21,105", "https://example.com/maps/abc"))
            assertEquals(url, false, resolves(Intent(Intent.ACTION_VIEW, Uri.parse(url))))
    }

    @Test fun recentShortcutsAndSearch() {
        val book = mutableStateOf(PlaceBook().visit(place, 1))
        var selected: Destination? = null
        var query = ""
        compose.setContent {
            WocaTheme {
                val status = NavStatus()
                val mirror = rememberMirror(status, DisplaySettings(), fixture = true)
                Home(DeviceUi(status, mirror, emptyMap(), true, AppState.CURRENT), null, {}, {}, { query = it },
                    {}, {}, book.value, { selected = it }, { p, _ -> book.value = book.value.copy(home = p) })
            }
        }
        compose.onRoot().captureRoboImage("build/share-home.png")
        compose.onNodeWithText(place.name).assertIsDisplayed().performTouchInput { longClick() }
        compose.onNodeWithText("Đặt làm Nhà").performClick()
        compose.onNodeWithText("Nhà ở").performClick()
        compose.runOnIdle { assertEquals(place, selected) }
        compose.onNodeWithText("Trạm xăng").performClick()
        compose.runOnIdle { assertEquals("cây xăng", query) }
        compose.onNodeWithContentDescription("Điểm đến").performTextInput("Hồ Tây")
        compose.onNodeWithContentDescription("Điểm đến").performImeAction()
        compose.runOnIdle { assertEquals("Hồ Tây", query) }
    }

    @Test fun sheetExplainsDroppedStopsAndConfirms() {
        var starts = 0
        compose.setContent {
            WocaTheme {
                DestinationSheet(ShareRequest(place), Point(21.04, 105.83), false, null, {}) { starts++ }
            }
        }
        compose.onNodeWithText("Xe máy").assertIsDisplayed()
        compose.onNodeWithText("bỏ qua 1 điểm", substring = true).assertIsDisplayed()
        compose.onNodeWithText("theo đường thẳng", substring = true).assertIsDisplayed()
        compose.onNode(isDialog()).captureRoboImage("build/share-sheet.png")
        compose.onNodeWithText("Bắt đầu dẫn đường").performClick()
        compose.runOnIdle { assertEquals(1, starts) }
    }
}
