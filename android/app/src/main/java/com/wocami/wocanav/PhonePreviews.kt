package com.wocami.wocanav

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.*
import com.wocami.wocanav.data.CameraStatus
import com.wocami.wocanav.nav.*
import com.wocami.wocanav.protocol.BandApp
import com.wocami.wocanav.protocol.BandSession
import com.wocami.wocanav.ui.theme.*

@Composable
internal fun PhonePreview(screen: Screen, whiteBar: Boolean = true, battery: BandBattery? = BandBattery(82, false, 0)) {
    val s = DisplaySettings(threshold = 5)
    val status = NavStatus(serviceActive = true, running = screen == Screen.NAV,
        connection = BandSession.State.Authenticated, drive = sampleDrive, fix = Fix(Point(0.0, 0.0), 22.0, 34),
        battery = battery, apps = listOf(BandApp(BAND_APP_ID, byteArrayOf(), 5, true)))
    val mirror = rememberMirror(status, s, fixture = true)
    val d = DeviceUi(status, mirror, PhoneItem.entries.associateWith { it != PhoneItem.AUTOSTART },
        true, AppState.CURRENT, "Tín hiệu tốt", "2.1.28")
    WocaTheme {
        // Reserve the reference handset’s system insets without drawing fake system bars.
        Box(Modifier.fillMaxSize().background(Bg).padding(top = 32.dp, bottom = 24.dp)) {
            Frame(screen, "", {}, whiteBar) { target ->
                when (target) {
                    Screen.SETTINGS -> Customize(s, mirror, {}, {}, {})
                    Screen.MAP -> MapOptions(s, mirror, {}, {})
                    Screen.SPEED -> SpeedOptions(s, CameraStatus(mapOf("overpass" to 412, "navbridge" to 8618)),
                        "15/12/2026", false, {}, {}, {})
                    Screen.VIBRATION -> Vibration(s, {}, {}, {})
                    Screen.HOME -> Home(d, null, {}, {}, {}, {}, {})
                    Screen.NAV -> Directions(status, s, mirror, "14 phút · Phố đi bộ Nguyễn Huệ, Quận 1", {})
                    Screen.CONNECT -> Connection(d, {}, {}, {}, {}, {}, {}, {})
                    else -> Unit
                }
            }
        }
    }
}

@Preview(name = "Tùy chỉnh giao diện", widthDp = 412, heightDp = 915)
@Composable private fun SettingsPreview() = PhonePreview(Screen.SETTINGS)

@Preview(name = "Bản đồ", widthDp = 412, heightDp = 915)
@Composable private fun MapPreview() = PhonePreview(Screen.MAP)

@Preview(name = "Tốc độ & Camera", widthDp = 412, heightDp = 915)
@Composable private fun SpeedPreview() = PhonePreview(Screen.SPEED)

@Preview(name = "Rung", widthDp = 412, heightDp = 915)
@Composable private fun VibrationPreview() = PhonePreview(Screen.VIBRATION)

@Preview(name = "Trang chủ", widthDp = 412, heightDp = 915)
@Composable private fun HomePreview() = PhonePreview(Screen.HOME)

@Preview(name = "Đang dẫn đường", widthDp = 412, heightDp = 915)
@Composable private fun NavPreview() = PhonePreview(Screen.NAV)

@Preview(name = "Kết nối", widthDp = 412, heightDp = 915)
@Composable private fun ConnectPreview() = PhonePreview(Screen.CONNECT)
