package com.wocami.wocanav

import android.animation.ValueAnimator
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.wocami.wocanav.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// Measure a complete page before the viewport can compress its last children.
// Screenshot tests check the same measurement used for placement.
internal val LocalFitObserver = staticCompositionLocalOf<((Int, Int) -> Unit)?> { null }
internal fun Modifier.naturalHeight(bounded: Boolean = false) = composed {
    val observer = LocalFitObserver.current
    layout { measurable, constraints ->
        // A picker with a lazy list must receive the finite space left above the keyboard.
        val child = measurable.measure(if (bounded) constraints else constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        observer?.invoke(child.height, constraints.maxHeight)
        layout(child.width, child.height.coerceIn(constraints.minHeight, constraints.maxHeight)) { child.place(0, 0) }
    }
}

internal val emphasized = CubicBezierEasing(.2f, .8f, .2f, 1f)
private val tabs = listOf(Triple(Screen.HOME, "home", "Trang chủ"), Triple(Screen.CONNECT, "link", "Kết nối"),
    Triple(Screen.SETTINGS, "gear", "Cài đặt"))

@Composable
internal fun BackSurface(enabled: Boolean, back: () -> Unit, content: @Composable () -> Unit) {
    var drag by remember { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled) { events ->
        try {
            events.collect { if (ValueAnimator.areAnimatorsEnabled()) drag = it.progress }
            back()
        } catch (_: CancellationException) {
            // A cancelled back gesture springs back to the current page.
        } finally { drag = 0f }
    }
    val progress by animateFloatAsState(drag, spring(stiffness = 800f), label = "predictive back")
    Box(Modifier.fillMaxSize().graphicsLayer {
        translationX = size.width * .33f * progress
        alpha = 1 - .35f * progress
    }) { content() }
}

internal fun <T> AnimatedContentTransitionScope<T>.axis(forward: Boolean, tab: Boolean = false): ContentTransform {
    val sign = if (forward) 1 else -1
    val motion = tween<IntOffset>(280, easing = emphasized)
    return ((slideInHorizontally(motion) { sign * if (tab) it / 5 else if (forward) it else it / 4 } +
        fadeIn(tween(200, 55))) togetherWith
        (slideOutHorizontally(motion) { -sign * if (tab) it / 5 else if (forward) it / 4 else it } +
            fadeOut(tween(155)))).using(null)
}

@Composable
internal fun Frame(screen: Screen, toast: String, go: (Screen) -> Unit, whiteBar: Boolean = true,
                   content: @Composable (Screen) -> Unit) {
    fun index(s: Screen) = tabs.indexOfFirst { it.first == s }
    val barHeight = 78.dp
    Box(Modifier.fillMaxSize().background(Bg)) {
        // Each page keeps its own viewport throughout the transition. A departing
        // settings panel must not be squeezed by the returning navigation bar.
            AnimatedContent(screen, Modifier.fillMaxSize(), transitionSpec = {
                val from = index(initialState)
                val to = index(targetState)
                if (from >= 0 && to >= 0) axis(to > from, true) else axis(to < 0)
            }, label = "pages") { target ->
                Box(Modifier.fillMaxSize().padding(bottom = if (index(target) >= 0) barHeight else 0.dp)) {
                    content(target)
                }
            }
            androidx.compose.animation.AnimatedVisibility(toast.isNotBlank(), Modifier.align(Alignment.BottomCenter)
                .padding(bottom = if (index(screen) >= 0) barHeight else 0.dp),
                enter = slideInVertically { it } + fadeIn(), exit = fadeOut()) {
                Text(toast, Modifier.padding(16.dp).background(Ink, CircleShape)
                    .semantics { liveRegion = LiveRegionMode.Polite }.padding(horizontal = 20.dp, vertical = 12.dp),
                    style = body(), color = Panel)
            }
        androidx.compose.animation.AnimatedVisibility(index(screen) >= 0, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(280, easing = emphasized)) { it } + fadeIn(),
            exit = slideOutVertically(tween(200, easing = emphasized)) { it } + fadeOut()) {
            val selected = index(screen)
            var last by remember { mutableIntStateOf(selected.coerceAtLeast(0)) }
            if (selected >= 0) SideEffect { last = selected }
            CurvedBar(if (selected >= 0) selected else last, whiteBar, go, barHeight)
        }
    }
}

@Composable
private fun CurvedBar(selected: Int, white: Boolean, go: (Screen) -> Unit, height: Dp) {
    val position by animateFloatAsState(selected.toFloat(), tween(350, easing = emphasized), label = "notch")
    val tabSources = remember { tabs.map { MutableInteractionSource() } }
    val lift = remember { Animatable(0f) }
    LaunchedEffect(selected) {
        lift.snapTo(0f)
        lift.animateTo(0f, keyframes { durationMillis = 350; 0f at 0; 1f at 150; 0f at 350 })
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(height)) {
        val cell = maxWidth / tabs.size
        val center = cell * (position + .5f)
        val top = 22.dp
        Canvas(Modifier.fillMaxSize()) {
            val x = center.toPx()
            val y = top.toPx()
            val u = 1.dp.toPx()
            fun outline() = android.graphics.Path().apply {
                moveTo(0f,y)
                lineTo(x-58*u,y)
                cubicTo(x-40*u,y, x-38*u,y+15*u, x-30*u,y+24*u)
                cubicTo(x-16*u,y+42*u, x+16*u,y+42*u, x+30*u,y+24*u)
                cubicTo(x+38*u,y+15*u, x+40*u,y, x+58*u,y)
                lineTo(size.width,y)
                lineTo(size.width,size.height)
                lineTo(0f,size.height)
                close()
            }
            val native = drawContext.canvas.nativeCanvas
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            if (white) {
                // Same soft language as the cards: a wide, faint shade plus a white glow on the lit edge.
                paint.color = 0x2e405a48
                paint.maskFilter = android.graphics.BlurMaskFilter(14*u, android.graphics.BlurMaskFilter.Blur.NORMAL)
                native.save(); native.translate(0f, -2*u); native.drawPath(outline(), paint); native.restore()
                paint.color = 0xccffffff.toInt()
                paint.maskFilter = android.graphics.BlurMaskFilter(5*u, android.graphics.BlurMaskFilter.Blur.NORMAL)
                native.save(); native.translate(0f, -2*u); native.drawPath(outline(), paint); native.restore()
                paint.maskFilter = null
                paint.shader = android.graphics.LinearGradient(0f, y, 0f, size.height,
                    0xfff8faf7.toInt(), 0xffe9ede9.toInt(), android.graphics.Shader.TileMode.CLAMP)
                native.drawPath(outline(), paint)
                // Recessed notch: a soft inner shade along the curve, clipped to the bar.
                paint.shader = null
                paint.style = android.graphics.Paint.Style.STROKE
                paint.strokeWidth = 5*u
                paint.color = 0x22405a48
                paint.maskFilter = android.graphics.BlurMaskFilter(4*u, android.graphics.BlurMaskFilter.Blur.NORMAL)
                native.save(); native.clipPath(outline()); native.translate(0f, 2*u); native.drawPath(outline(), paint); native.restore()
                // Hairline highlight on the top edge, like the card border.
                paint.maskFilter = null
                paint.strokeWidth = 1*u
                paint.color = 0xffffffff.toInt()
                native.save(); native.clipPath(outline()); native.translate(0f, 1*u); native.drawPath(outline(), paint); native.restore()
            } else {
                paint.color = Accent.toArgb()
                native.drawPath(outline(), paint)
            }
        }
        Row(Modifier.fillMaxSize()) {
            tabs.forEachIndexed { i, (target, icon, name) ->
                Box(Modifier.weight(1f).fillMaxHeight().semantics {
                    contentDescription = name
                    this.selected = i == selected
                }.clickable(tabSources[i], null, role = Role.Tab) { go(target) }.padding(top = top), contentAlignment = Alignment.Center) {
                    val opacity by animateFloatAsState(if (i == selected) 0f else 1f, tween(160), label = "tab")
                    Glyph(icon, if (white) Muted else Panel, 22, Modifier.alpha(opacity).feedback(tabSources[i]))
                }
            }
        }
        Box(Modifier.offset(center - 26.dp, 3.dp - 3.dp * lift.value).size(52.dp)
            .feedback(tabSources[selected], 26.dp).face(26.dp, Depth.Button), contentAlignment = Alignment.Center) {
            Crossfade(selected, animationSpec = tween(210), label = "selected icon") { Glyph(tabs[it].second, Accent, 24) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SoftSheet(title: String?, dismiss: () -> Unit, fromRight: Boolean = false,
                       modifier: Modifier = Modifier.naturalHeight(),
                       content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = {
        scope.launch {
            state.hide()
            if (!state.isVisible) dismiss()
        }
    }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = state, containerColor = Color.Transparent,
        scrimColor = Color(0x551b2726), dragHandle = null, shape = RectangleShape, tonalElevation = 0.dp) {
        val shown = state.targetValue == SheetValue.Expanded
        val amount by animateFloatAsState(if (shown) 1f else 0f, tween(250, easing = emphasized), label = "sheet")
        Column(Modifier.fillMaxWidth().then(modifier).graphicsLayer {
            alpha = amount
            if (fromRight) translationX = (1 - amount) * size.width
        }.softShadow(20.dp, Depth.Overlay)
            .background(Color(0xfff2f4f2), RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .padding(horizontal = 15.dp).padding(top = 10.dp, bottom = 16.dp), Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.size(40.dp, 4.dp).background(Strong, CircleShape).align(Alignment.CenterHorizontally))
            if (title != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = heading(17), maxLines = 2)
                RoundAction("close", "Đóng", click = close)
            }
            content(close)
        }
    }
}
