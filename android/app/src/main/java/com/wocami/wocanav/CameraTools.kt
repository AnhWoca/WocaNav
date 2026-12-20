package com.wocami.wocanav

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.sp
import com.wocami.wocanav.ui.theme.Muted

@Composable
internal fun CameraTools(vm: MainViewModel) {
    val enabled = !vm.busy.value
    SectionCard("Giới hạn tốc độ") {
        Text("Dữ liệu © OpenStreetMap contributors · ODbL. Giá trị ước tính chỉ để tham khảo. Hãy tuân thủ biển báo thực tế.",
            color = Muted, fontSize = 14.sp)
        SecondaryButton(vm::clearTiles, enabled = enabled) { Text("Xóa bộ nhớ đệm giới hạn tốc độ") }
        if (vm.feedback.value.isNotBlank()) Text(vm.feedback.value, color = Muted)
    }
}