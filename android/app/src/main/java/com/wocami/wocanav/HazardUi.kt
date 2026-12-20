package com.wocami.wocanav

import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.wocami.wocanav.nav.HazardKind
import com.wocami.wocanav.nav.HazardWarning
import com.wocami.wocanav.ui.theme.*

@Composable
internal fun HazardChip(warning: HazardWarning) {
    val kind = warning.hazard.kind
    Row(Modifier.face(20.dp, Depth.Button, Cream)
        .clearAndSetSemantics { contentDescription = "${kind.label} phía trước ${warning.metres} mét" }
        .padding(horizontal = 13.dp, vertical = 7.dp),
        Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
        Glyph(kind.key, Amber, 22)
        Text("${warning.metres} m", style = heading(16), color = Amber)
    }
}

@Composable
internal fun HazardOptions(s: DisplaySettings, save: (DisplaySettings) -> Unit, back: () -> Unit) {
    Page {
        Header("Cảnh báo đường", back)
        Section("Điểm cần chú ý")
        Paper(gap = 10.dp) {
            HazardKind.entries.forEachIndexed { i, kind ->
                if (i > 0) HorizontalDivider()
                val detail = when (kind) {
                    HazardKind.LIGHT -> "Báo trước 150 m, hoặc 200 m khi đi từ 40 km/h"
                    HazardKind.RAIL -> "Báo trước 300 m · Rung 2 lần"
                    HazardKind.BUMP -> "Báo trước 100 m khi đi từ 25 km/h"
                }
                Toggle(kind.label, kind in s.hazards, detail, kind.key) { enabled ->
                    save(s.copy(hazards = if (enabled) s.hazards + kind else s.hazards - kind))
                }
            }
        }
        Section("Giọng nói")
        Paper {
            Toggle("Chỉ rung, không đọc", s.hazardSilent,
                "Chỉ áp dụng cho ba cảnh báo trên", "vibrate") { save(s.copy(hazardSilent = it)) }
        }
        Text("Dữ liệu từ OpenStreetMap có thể chưa đầy đủ. Hãy quan sát biển báo và tín hiệu trên đường.",
            Modifier.padding(horizontal = 6.dp), color = Muted, style = body(13))
    }
}
