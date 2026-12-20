package com.wocami.wocanav

import com.wocami.wocanav.protocol.BandApp
import com.wocami.wocanav.protocol.BandSession

internal const val BAND_APP_ID = "com.wocami.wocanav"

internal enum class GuideStep(val title: String) {
    KEY("Khóa xác thực của vòng"),
    BAND("Chọn và kết nối vòng"),
    APP("Cài app “Chỉ đường” lên vòng"),
    PHONE("Quyền và cài đặt điện thoại"),
    TIPS("Cài đặt nên chỉnh trên vòng"),
    DONE("Xong")
}

internal enum class PhoneItem(val label: String, val hint: String = "", val manual: Boolean = false) {
    NEARBY("Thiết bị ở gần", "Kết nối Bluetooth với vòng."),
    LOCATION("Vị trí chính xác", "Đo tốc độ và báo camera."),
    NOTIFICATIONS("Thông báo", "Hiện trạng thái dẫn đường."),
    LISTENER("Truy cập thông báo", "Đọc chỉ đường Maps, Zalo và tin nhắn."),
    CALLS("Điện thoại và danh bạ", "Hiện tên, số và từ chối cuộc gọi từ vòng."),
    BATTERY("Không tối ưu pin", "Giữ kết nối khi tắt màn hình."),
    AUTOSTART("Tự khởi động", "HyperOS / MIUI · Cho phép WocaNav tự chạy.", manual = true),
    UNRESTRICTED("Tiết kiệm pin: Không giới hạn", "HyperOS · Tiết kiệm pin → Không giới hạn", manual = true)
}

internal enum class AppState { NO_BUNDLE, WAITING, MISSING, UNKNOWN_VERSION, OUTDATED, CURRENT }

internal fun compareRpk(bundled: Long?, apps: List<BandApp>?): AppState {
    if (bundled == null) return AppState.NO_BUNDLE
    if (apps == null) return AppState.WAITING
    val installed = apps.find { it.id == BAND_APP_ID } ?: return AppState.MISSING
    val version = installed.versionCode ?: return AppState.UNKNOWN_VERSION
    return if (version < bundled) AppState.OUTDATED else AppState.CURRENT
}

internal data class GuideStatus(
    val steps: Map<GuideStep, Boolean>,
    val firstMissing: GuideStep?,
    val app: AppState
)

internal fun guideStatus(
    permissions: Map<PhoneItem, Boolean>,
    keyPresent: Boolean,
    connection: BandSession.State,
    apps: List<BandApp>?,
    bundled: Long?,
    xiaomi: Boolean
): GuideStatus {
    val connected = connection == BandSession.State.Authenticated
    val app = compareRpk(bundled, apps.takeIf { connected })
    val steps = linkedMapOf(
        GuideStep.KEY to keyPresent,
        GuideStep.BAND to connected,
        GuideStep.APP to (app == AppState.CURRENT),
        GuideStep.PHONE to PhoneItem.entries.all { (!xiaomi && it.manual) || permissions[it] == true },
        GuideStep.TIPS to true // Advice only. These settings cannot be read from the phone.
    )
    val firstMissing = steps.keys.firstOrNull { steps[it] != true }
    steps[GuideStep.DONE] = firstMissing == null
    return GuideStatus(steps, firstMissing, app)
}
