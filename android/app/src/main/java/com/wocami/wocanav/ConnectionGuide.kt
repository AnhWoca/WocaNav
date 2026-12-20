package com.wocami.wocanav

import android.animation.ValueAnimator
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wocami.wocanav.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

internal object WearableLogPicker : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri(
                "com.android.externalstorage.documents", "primary:Download/wearablelog"
            ))
        }
}

@Composable
internal fun ConnectionGuide(vm: MainViewModel, phone: PhoneSettings, dismiss: () -> Unit) {
    val picker = rememberLauncherForActivityResult(WearableLogPicker) { uri ->
        if (uri != null) vm.importLogZip(uri)
    }
    ConnectionGuideSheet(phone.miFitness, vm.logImport.value, phone::launchMiFitness, pick = {
        try {
            picker.launch(arrayOf("application/zip", "application/x-zip-compressed"))
        } catch (_: ActivityNotFoundException) {
            vm.logImport.value = LogImport.Failed
        }
    }, dismiss = dismiss)
}

@Composable
internal fun ConnectionGuideSheet(
    installed: Boolean, result: LogImport, fitness: () -> Unit, pick: () -> Unit, dismiss: () -> Unit,
    reducedMotion: Boolean = !ValueAnimator.areAnimatorsEnabled()
) {
    val steps = ConnectionStep.entries
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val pager = rememberPagerState { steps.size }
    val scope = rememberCoroutineScope()
    var touching by remember { mutableStateOf(false) }
    var touchCount by remember { mutableIntStateOf(0) }
    val watchTouch = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            touching = true
            touchCount++
            try {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                } while (event.changes.any { it.pressed })
            } finally {
                touching = false
            }
        }
    }
    SoftSheet("Hướng dẫn kết nối", dismiss, modifier = watchTouch.heightIn(max = 680.dp)) { close ->
        val playing = lifecycle == Lifecycle.State.RESUMED && !reducedMotion && !touching
        val locked = result is LogImport.Saved || result == LogImport.Reading
        val current = steps[pager.currentPage]
        LaunchedEffect(playing, touchCount, pager.settledPage, result) {
            val next = steps[pager.settledPage].next
            if (playing && !locked && next != null) {
                delay(3500)
                if (!pager.isScrollInProgress) pager.animateScrollToPage(next.ordinal,
                    animationSpec = tween(360, easing = emphasized))
            }
        }
        LaunchedEffect(result) {
            if (result is LogImport.Saved) {
                delay(1500)
                close()
            }
        }
        HorizontalPager(state = pager, userScrollEnabled = !locked,
            modifier = Modifier.fillMaxWidth().weight(1f)) { index ->
            val step = steps[index]
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                GuidePhone(step, playing && index == pager.settledPage && !locked,
                    Modifier.weight(1f).fillMaxWidth().padding(vertical = 6.dp))
                Row(Modifier.padding(horizontal = 6.dp).heightIn(min = 54.dp),
                    Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    Box(Modifier.size(26.dp).background(Blue, CircleShape), contentAlignment = Alignment.Center) {
                        Text("${index + 1}", style = body(15, FontWeight.Bold), color = Panel)
                    }
                    Text(step.caption, style = body(16, FontWeight.Bold), color = Ink)
                }
            }
        }
        Row(Modifier.align(Alignment.CenterHorizontally).height(14.dp),
            Arrangement.spacedBy(7.dp), Alignment.CenterVertically) {
            steps.indices.forEach { index ->
                val amount = (1f - abs(pager.currentPage + pager.currentPageOffsetFraction - index)).coerceIn(0f, 1f)
                Spacer(Modifier.size(7.dp + 11.dp * amount, 7.dp)
                    .background(lerp(Strong, Blue, amount), CircleShape))
            }
        }
        if (result == LogImport.Failed && current == ConnectionStep.FILES) {
            Text(result.notice, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                color = Red, style = body(14, FontWeight.SemiBold), textAlign = TextAlign.Center)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp),
            Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            if (locked) {
                Row(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                    Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    if (result is LogImport.Saved) {
                        Glyph("tick", Green, 22)
                        Text(result.confirmation, style = body(16, FontWeight.Bold), color = Green)
                    } else Text(result.notice, color = Muted)
                }
            } else current.actions(installed).forEach { action ->
                LinkButton(modifier = Modifier.heightIn(min = 48.dp), onClick = {
                    when (action) {
                        GuideAction.OPEN, GuideAction.INSTALL -> fitness()
                        GuideAction.ALREADY_SAVED, GuideAction.PICK -> scope.launch {
                            pager.scrollToPage(ConnectionStep.FILES.ordinal)
                            pick()
                        }
                    }
                }) { Text(action.label, style = body(16, FontWeight.Bold), color = Primary) }
            }
        }
    }
}
