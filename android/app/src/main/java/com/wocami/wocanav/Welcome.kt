package com.wocami.wocanav

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wocami.wocanav.ui.theme.*
import kotlinx.coroutines.delay

@Composable
internal fun Welcome(dismiss: () -> Unit) {
    val reduced = !ValueAnimator.areAnimatorsEnabled()
    val time = remember { Animatable(if (reduced) 1600f else 0f) }
    LaunchedEffect(reduced) {
        if (reduced) delay(1000) else time.animateTo(3000f, tween(3000, easing = LinearEasing))
        dismiss()
    }
    WelcomeTile(time.value, dismiss)
}

@Composable
internal fun WelcomeTile(ms: Float, dismiss: () -> Unit) {
    fun phase(start: Int, length: Int) = emphasized.transform(((ms - start) / length).coerceIn(0f, 1f))
    val enter = phase(0, 182)
    val exit = phase(1625, 182)
    val arrow = phase(1760, 165) * (1 - phase(2360, 190))
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1 - phase(2550, 450) }
        .background(lerp(colorResource(R.color.welcome_canvas), CanvasBg, enter)).clickable(remember { MutableInteractionSource() }, null,
            onClickLabel = "Bỏ qua", onClick = dismiss), contentAlignment = Alignment.Center) {
        Box(Modifier.width(340.dp).naturalHeight().height(220.dp)
            .face(28.dp, Depth.Frame), contentAlignment = Alignment.Center) {
            Column(Modifier.graphicsLayer {
                alpha = enter * (1 - exit)
                scaleX = .94f + .06f * enter - .14f * exit
                scaleY = scaleX
            }, Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(64.dp, 84.dp), contentAlignment = Alignment.Center) {
                        Image(painterResource(R.drawable.launcher_face), null, Modifier.requiredSize(128.dp))
                    }
                    Text("WocaNav", style = heading(32), color = Accent)
                }
                Text("Chào mừng bạn đến với WocaNav", style = body(14, FontWeight.SemiBold), color = Muted)
                SoftProgress(phase(0, 1560), Modifier.width(180.dp))
            }
            Glyph("turn", Accent, 52, Modifier.graphicsLayer {
                scaleX = .65f + .35f * arrow
                scaleY = scaleX
                alpha = arrow
            })
        }
    }
}
