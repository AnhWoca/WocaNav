@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.wocami.wocanav

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.wocami.wocanav.nav.*
import com.wocami.wocanav.ui.theme.*

internal val icons by lazy {
    (glyphPaths + mapOf(
        "straight" to "M12 22V3M5 10l7-7 7 7",
        "uturn" to "M19 22V9a6 6 0 0 0-12 0v6m-5-5 5 5 5-5",
        "slight" to "M17 21v-7L6 4M6 14V4h10"
    )).mapValues { PathParser().parsePathString(it.value).toPath() }
}

internal fun DrawScope.drawGlyph(name: String, tint: Color, x: Float, y: Float, width: Float, stroke: Float = 1.9f) {
    val key = when (name) {
        "left", "right" -> "turn"
        "slight-left", "slight-right" -> "slight"
        "u-turn" -> "uturn"
        "arrive" -> "flag"
        else -> name
    }
    val path = icons.getValue(key)
    translate(x, y) {
        scale(width / 24, width / 24, androidx.compose.ui.geometry.Offset.Zero) {
            val flip = name == "right" || name == "slight-right"
            scale(if (flip) -1f else 1f, 1f, androidx.compose.ui.geometry.Offset(12f, 12f)) {
                if (key in listOf("dot", "arrow", "play", "stop", "camera")) drawPath(path, tint)
                if (key != "camera") drawPath(path, tint, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

@Composable
internal fun Glyph(name: String, tint: Color = Muted, side: Int = 22, modifier: Modifier = Modifier) {
    Canvas(modifier.size(side.dp)) { drawGlyph(name, tint, 0f, 0f, size.width) }
}

@Composable
internal fun BatteryPill(battery: BandBattery?) {
    if (battery == null) return
    val (tint, fill) = when {
        battery.level <= 10 -> Red to Rose
        battery.level <= 20 -> Amber to Cream
        else -> Green to Mint
    }
    val icon = when {
        battery.charging -> "battery-charging"
        battery.level <= 20 -> "battery-low"
        else -> "battery"
    }
    Row(Modifier.background(fill, CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
        Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Glyph(icon, tint, 18, Modifier.semantics {
            contentDescription = if (battery.charging) "Pin vòng đang sạc" else "Pin vòng"
        })
        Text("${battery.level}%", style = body(13, FontWeight.Bold), color = tint, maxLines = 1)
    }
}

@Composable
internal fun Tile(name: String, color: Color, side: Int = 40) {
    val fill = when (color) {
        Amber, Color(0xff91693e) -> Cream
        Red -> Rose
        Green, Color(0xff43776a) -> Mint
        Color(0xff74658a) -> Color(0xffe6e1eb)
        else -> Soft
    }
    Box(Modifier.size(side.dp).face((side / 3f).dp, Depth.Inset, fill), contentAlignment = Alignment.Center) {
        Glyph(name, color, if (side == 26) 15 else side * 53 / 100)
    }
}

@Composable
internal fun Paper(modifier: Modifier = Modifier, padding: Dp = Space.pad, gap: Dp = 0.dp,
                   content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().face().padding(horizontal = padding, vertical = if (padding == Space.pad) 11.dp else padding), Arrangement.spacedBy(gap), content = content)
}

@Composable
internal fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Paper(gap = Space.sm) {
        Text(title, style = heading())
        content()
    }
}

@Composable
internal fun Section(title: String) = Text(title, Modifier.padding(start = 4.dp), style = heading())

@Composable
internal fun SoftProgress(value: Float? = null, modifier: Modifier = Modifier.fillMaxWidth()) {
    val progress = value?.coerceIn(0f, 1f)
    val semantics = if (progress == null) Modifier.progressSemantics() else Modifier.progressSemantics(progress)
    val fill = Brush.linearGradient(listOf(Accent, Color(0xff294758)))
    Box(modifier.height(6.dp).then(semantics).face(3.dp, Depth.Inset).clip(CircleShape)) {
        if (progress == null) {
            val phase by rememberInfiniteTransition(label = "loading").animateFloat(0f, 1f,
                infiniteRepeatable(tween(1000, easing = emphasized), RepeatMode.Reverse), label = "progress")
            Spacer(Modifier.fillMaxHeight().fillMaxWidth(.4f).graphicsLayer {
                translationX = size.width * 1.5f * phase
            }.background(fill, CircleShape))
        } else {
            Spacer(Modifier.fillMaxHeight().fillMaxWidth(progress).background(fill, CircleShape))
        }
    }
}

@Composable
internal fun Actions(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(Space.sm),
        verticalArrangement = Arrangement.spacedBy(Space.sm)) { content() }

// Keep pointer and accessibility targets outside the smaller CSS faces.
internal fun Modifier.feedback(source: MutableInteractionSource, radius: Dp = Control) = composed {
    val pressed by source.collectIsPressedAsState()
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (pressed) .98f else 1f, tween(110), label = "press")
    graphicsLayer {
        scaleX = scale
        scaleY = scale
        translationY = if (hovered && !pressed) -1.dp.toPx() else 0f
    }.drawWithContent {
        drawContent()
        val r = radius.toPx()
        if (pressed || hovered) drawRoundRect(Accent.copy(if (pressed) .1f else .04f), cornerRadius = CornerRadius(r))
        if (focused) {
            val ring = 3.5.dp.toPx()
            drawRoundRect(Color(0xffbe1e73).copy(.17f), Offset(-ring/2, -ring/2),
                Size(size.width + ring, size.height + ring), CornerRadius(r + ring/2), style = Stroke(ring))
        }
    }
}

internal fun Modifier.tap(enabled: Boolean = true, role: Role = Role.Button, radius: Dp = Control, onClick: () -> Unit) = composed {
    val source = remember { MutableInteractionSource() }
    feedback(source, radius).clickable(source, null, enabled, role = role, onClick = onClick)
}

@Composable
private fun SoftButton(click: () -> Unit, modifier: Modifier, enabled: Boolean, color: Color,
                       ghost: Boolean = false, wide: Boolean = false, chip: Boolean = false,
                       fill: Boolean = false, content: @Composable RowScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val hover by source.collectIsHoveredAsState()
    val depth = when { pressed -> Depth.Inset; hover -> Depth.Hover; else -> Depth.Button }
    val radius = if (chip) 15.dp else Control
    Box(modifier.then(if (wide) Modifier.fillMaxWidth() else Modifier)
        .sizeIn(minWidth = 40.dp, minHeight = 40.dp).alpha(if (enabled) 1f else .45f)
        .clickable(source, null, enabled, role = Role.Button, onClick = click),
        contentAlignment = Alignment.Center) {
        Row(Modifier.then(if (wide || fill) Modifier.fillMaxWidth() else Modifier)
            .heightIn(min = when { wide -> 42.dp; chip -> 30.dp; else -> ControlHeight })
            .feedback(source, radius).then(if (ghost) Modifier else Modifier.face(radius, depth))
            .padding(horizontal = when { ghost -> 8.dp; chip -> 11.dp; else -> 12.dp }),
            Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            CompositionLocalProvider(LocalContentColor provides if (hover && color == Ink) Accent else color) {
                ProvideTextStyle(body(if (wide) 15 else 13, FontWeight.SemiBold).copy(
                    letterSpacing = (-.015).em, lineHeight = 1.15.em)) { content() }
            }
        }
    }
}

@Composable
internal fun Action(label: String, icon: String? = null, enabled: Boolean = true, primary: Boolean = false,
                    danger: Boolean = false, wide: Boolean = false, outlined: Boolean = false,
                    modifier: Modifier = Modifier, chip: Boolean = false, fill: Boolean = false, click: () -> Unit) {
    val color = when { danger -> Red; primary -> Primary; outlined -> Ink; else -> Accent }
    SoftButton(click, modifier, enabled, color, wide = wide, chip = chip, fill = fill) {
        icon?.let { Glyph(it, LocalContentColor.current, if (wide) 19 else 15) }
        Text(label)
    }
}

@Composable
internal fun RoundAction(icon: String, label: String, color: Color = Ink, side: Int = 40, click: () -> Unit) {
    Box(Modifier.size(side.dp).semantics { contentDescription = label }.tap(radius = (side / 2).dp, onClick = click)
        .face((side / 2).dp, Depth.Button), contentAlignment = Alignment.Center) { Glyph(icon, color, 20) }
}

@Composable
internal fun Header(title: String, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        RoundAction("back", "Quay lại", click = back)
        Text(title, style = heading(17))
    }
}

@Composable
internal fun Page(gap: Dp = Space.gap, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().naturalHeight().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(gap), content = content)
}

@Composable
internal fun Label(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, style = body(14, FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!subtitle.isNullOrBlank()) Text(subtitle, color = Muted, style = body(), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun LineRow(title: String, sub: String? = null, icon: String? = null, color: Color = Muted,
                     onClick: (() -> Unit)? = null, minHeight: Int = if (sub == null) 40 else 44,
                     end: @Composable () -> Unit = { Glyph("chev", Muted, 16) }) {
    Row(Modifier.fillMaxWidth().heightIn(min = minHeight.dp)
        .then(if (onClick != null) Modifier.tap(onClick = onClick) else Modifier),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        icon?.let { Crossfade(it to color, label = "status") { (key, tint) -> Glyph(key, tint, 19) } }
        Label(title, sub, Modifier.weight(1f))
        end()
    }
}

@Composable
internal fun Toggle(title: String, on: Boolean, sub: String? = null, icon: String? = null, change: (Boolean) -> Unit) {
    ToggleRow(on, change) { switch -> LineRow(title, sub, icon, end = switch) }
}

@Composable
internal fun ToggleRow(on: Boolean, change: (Boolean) -> Unit, modifier: Modifier = Modifier,
                       row: @Composable (switch: @Composable () -> Unit) -> Unit) {
    val source = remember { MutableInteractionSource() }
    val x by animateDpAsState(if (on) 19.dp else 3.dp, spring(stiffness = 550f), label = "thumb")
    val track by animateColorAsState(if (on) Accent else Color(0xffe4e8e5), label = "switch")
    Box(modifier.fillMaxWidth().feedback(source).toggleable(on, source, null, role = Role.Switch, onValueChange = change)) {
        row {
            Box(Modifier.size(36.dp, 20.dp).background(track, CircleShape)
                .softShadow(10.dp, Depth.Inset).border(1.dp, Line, CircleShape)) {
                Spacer(Modifier.offset(x, 3.dp).size(14.dp).softShadow(7.dp, Depth.Button).background(Raised, CircleShape))
            }
        }
    }
}

@Composable
internal fun Seg(labels: List<String>, selected: Int, lastWeight: Float = 1f, disabled: Int = -1,
                 change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().face(12.dp, Depth.Inset).padding(horizontal = 4.dp), Arrangement.spacedBy(4.dp)) {
        labels.forEachIndexed { i, label ->
            val active = selected == i
            Box(Modifier.weight(if (i == labels.lastIndex) lastWeight else 1f).heightIn(min = 40.dp)
                .semantics { this.selected = active }.tap(i != disabled, Role.Tab) { change(i) }
                .padding(vertical = 5.dp).then(if (active) Modifier.face(9.dp, Depth.Button) else Modifier),
                contentAlignment = Alignment.Center) {
                Text(label, color = if (active) Accent else Muted, style = body(13, if (active) FontWeight.Bold else FontWeight.SemiBold),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

@Composable
internal fun Stepper(label: String, index: Int, last: Int, change: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        @Composable fun step(delta: Int) {
            val can = index + delta in 0..last
            Box(Modifier.size(40.dp).semantics { contentDescription = if (delta < 0) "Giảm" else "Tăng" }
                .tap(can) { change(index + delta) }.padding(4.dp).face(Control, Depth.Button), contentAlignment = Alignment.Center) {
                Glyph(if (delta < 0) "minus" else "plus", if (can) Accent else Strong, 17)
            }
        }
        step(-1)
        Crossfade(label, label = "value") {
            Text(it, Modifier.widthIn(min = 60.dp), style = body(13, FontWeight.Bold),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        step(1)
    }
}

@Composable
internal fun Options(title: String, labels: List<String>, index: Int, dismiss: () -> Unit, choose: (Int) -> Unit) {
    SoftSheet(title, dismiss) { close ->
        labels.forEachIndexed { i, text ->
            LineRow(text, onClick = { choose(i); close() }) { if (i == index) Glyph("check", Accent) }
            HorizontalDivider()
        }
    }
}

@Composable
internal fun Details(content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.animateContentSize()) {
        Row(Modifier.tap { expanded = !expanded }.heightIn(min = 40.dp),
            Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Text("Chi tiết", style = body(13, FontWeight.Bold), color = Accent)
            Glyph("chev", Accent, 16, Modifier.rotate(if (expanded) 90f else 0f))
        }
        if (expanded) content()
    }
}

@Composable
internal fun CompactButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                           content: @Composable RowScope.() -> Unit) = SoftButton(onClick, modifier, enabled, Primary, content = content)

@Composable
internal fun SecondaryButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                             content: @Composable RowScope.() -> Unit) = SoftButton(onClick, modifier, enabled, Ink, content = content)

@Composable
internal fun LinkButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                        content: @Composable RowScope.() -> Unit) = SoftButton(onClick, modifier, enabled, Accent, ghost = true, content = content)

@Composable
internal fun SoftCheck(checked: Boolean, label: String, change: (Boolean) -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(Modifier.size(40.dp).semantics { contentDescription = label }.feedback(source)
        .toggleable(checked, source, null, role = Role.Checkbox, onValueChange = change)
        .padding(10.dp).face(5.dp, Depth.Inset), contentAlignment = Alignment.Center) {
        Crossfade(checked, label = "check") { if (it) Glyph("check", Accent, 16) }
    }
}

@Composable
internal fun <T> PageItems(items: List<T>, count: Int, render: @Composable (T) -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val last = (items.size - 1).coerceAtLeast(0) / count
    val current = page.coerceAtMost(last)
    Column {
        AnimatedContent(current, transitionSpec = { axis(targetState > initialState, tab = true) },
            label = "list page") { index ->
            Column { items.drop(index * count).take(count).forEach { render(it) } }
        }
        if (last > 0) Row(Modifier.fillMaxWidth(), Arrangement.Center) {
            Stepper("${current + 1} / ${last + 1}", current, last) { page = it }
        }
    }
}
