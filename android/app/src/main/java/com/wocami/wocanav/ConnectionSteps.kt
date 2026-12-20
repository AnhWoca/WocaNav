package com.wocami.wocanav

internal enum class ConnectionStep(val caption: String) {
    HOME("Mở Mi Fitness, chọn Hồ sơ"),
    PROFILE("Chọn Giới thiệu ứng dụng này"),
    ABOUT("Chạm nhanh vào logo khoảng 6 lần"),
    EXPORT("Bấm OK để lưu nhật ký"),
    FILES("Chọn nhật ký có giờ mới nhất, WocaNav sẽ tự đọc khóa");

    val next get() = entries.getOrNull(ordinal + 1)

    fun actions(installed: Boolean) = if (this == FILES) listOf(GuideAction.PICK)
        else listOf(GuideAction.ALREADY_SAVED, if (installed) GuideAction.OPEN else GuideAction.INSTALL)
}

internal enum class GuideAction(val label: String) {
    ALREADY_SAVED("Đã lưu nhật ký"),
    OPEN("Mở Mi Fitness"),
    INSTALL("Cài Mi Fitness"),
    PICK("Chọn tệp nhật ký")
}

internal sealed class LogImport(val notice: String = "") {
    data object Idle : LogImport()
    data object Reading : LogImport("Đang đọc nhật ký…")
    data object Failed : LogImport("Chưa đọc được khóa. Hãy chọn lại tệp ZIP mới nhất của Mi Fitness.")
    class Saved(maskedKey: String) : LogImport() {
        val confirmation = "Đã đọc khóa: " + maskedKey.take(2) + "…" + maskedKey.takeLast(2)
    }
}
