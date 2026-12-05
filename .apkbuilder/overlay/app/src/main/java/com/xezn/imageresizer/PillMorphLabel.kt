package com.xezn.imageresizer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xezn.imageresizer.anim.blurEffect
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * PillMorphLabel.kt — the motion of AttachMicPill.kt (the clip + mic button of the Duties chat bar) on the value button
 * of a menu row ("اسم مخصص" / "الاسم الأصلي").
 *
 * Every number below is the one of AttachMicPill.kt (which are the ones of EditDoneToolbar.kt), unchanged:
 *  - WIDTH   spring (zeta 0.6, stiffness 400): the button goes from the width of the old label to the width of the new one,
 *            overshoots a little and settles. (In AttachMicPill the width goes between 1 slot and 2 slots; here between the
 *            two labels. The END edge — the one next to the row's edge — does not move; the button grows toward the start.)
 *  - PULSE   scale goes linearly to x1.19 in 100 ms, then spring (zeta 0.6, stiffness 200, start velocity 0) back to 1.
 *  - COLOUR  after 30 ms, spring (zeta 1, stiffness 625) between the button colour and the app colour
 *            (app colour = the option at [accentIndex], i.e. "اسم مخصص", like the round tick button of the video).
 *  - CONTENT the old label fades in 40 ms (after 10 ms) with a blur; the new one appears after 160 ms over 60 ms and sharpens
 *            out of the blur.
 *  - SLOWDOWN the same 1.6 as AttachMicPill (durations/delays x1.6, springs softer by 1.6^2). 1 = the original speed.
 *
 * Differences from AttachMicPill (because this one is a text label of a list row, not a standalone button):
 *  - the button background is not permanent: it shows during the motion and dissolves when it settles ([KEEP_PILL] = true keeps it);
 *  - there is no "finger down" colour (the row already has its own press effect).
 */

private const val SLOWDOWN = 1.6f
private fun slowMs(ms: Int): Int = (ms * SLOWDOWN).toInt()
private fun slowK(stiffness: Float): Float = stiffness / (SLOWDOWN * SLOWDOWN)

private const val BLUR_PX = 9f          // max blur while the label is swapped (px on a 1080 wide screen)
private const val PEAK_SCALE = 1.19f

/** false = the button background dissolves after the motion (flat list look). true = it stays like the chat bar button. */
private const val KEEP_PILL = false

/** The label of the menu row: value + the two chevrons. Same look as the anchor of the liquid menu. */
@Composable
internal fun MenuValueLabel(ui: UiCtx, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text, color = ui.subText, fontSize = 17.sp)
        IosChevron(ui, upDown = true)
    }
}

/**
 * [oldText] = null: nothing is moving, only [newText] is shown (normal label).
 * [oldText] != null: the motion runs from [oldText] to [newText] and then calls [onDone].
 * [fromAccent] / [toAccent]: whether the old / new option is the one that takes the app colour.
 */
@Composable
internal fun PillMorphLabel(
    ui: UiCtx,
    oldText: String?,
    newText: String,
    fromAccent: Boolean,
    toAccent: Boolean,
    onDone: () -> Unit
) {
    val density = LocalDensity.current
    val u = LocalConfiguration.current.screenWidthDp * density.density / 1080f   // 1 on a 1080 wide screen

    val wide = remember { Animatable(1f) }      // 0 = width of the old label .. 1 = width of the new label
    val scale = remember { Animatable(1f) }
    val tint = remember { Animatable(0f) }      // 0 = button colour .. 1 = app colour
    val outAlpha = remember { Animatable(0f) }
    val inAlpha = remember { Animatable(1f) }
    val pillAlpha = remember { Animatable(0f) }

    // false only for the first frame of a motion: it shows the OLD label exactly as it was, then the motion starts
    var ready by remember(oldText, newText) { mutableStateOf(oldText == null) }
    val onDoneNow by rememberUpdatedState(onDone)

    LaunchedEffect(oldText, newText) {
        if (oldText == null) return@LaunchedEffect
        wide.snapTo(0f)
        scale.snapTo(1f)
        tint.snapTo(if (fromAccent) 1f else 0f)
        outAlpha.snapTo(1f)
        inAlpha.snapTo(0f)
        pillAlpha.snapTo(0f)
        ready = true
        coroutineScope {
            launch { wide.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = slowK(400f))) }
            launch {
                scale.animateTo(PEAK_SCALE, tween(durationMillis = slowMs(100), easing = LinearEasing))
                scale.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = slowK(200f)), initialVelocity = 0f)
            }
            launch {
                delay(slowMs(30).toLong())
                tint.animateTo(if (toAccent) 1f else 0f, spring(dampingRatio = 1f, stiffness = slowK(625f)))
            }
            launch { outAlpha.animateTo(0f, tween(durationMillis = slowMs(40), delayMillis = slowMs(10), easing = LinearEasing)) }
            launch { inAlpha.animateTo(1f, tween(durationMillis = slowMs(60), delayMillis = slowMs(160), easing = LinearEasing)) }
            launch { pillAlpha.animateTo(1f, tween(durationMillis = slowMs(30), easing = LinearEasing)) }
        }
        if (!KEEP_PILL) {
            delay(slowMs(80).toLong())
            pillAlpha.animateTo(0f, tween(durationMillis = slowMs(200), easing = LinearEasing))
        }
        onDoneNow()
    }

    Layout(
        content = {
            if (oldText != null) {
                Box(
                    Modifier.graphicsLayer {
                        val a = if (ready) outAlpha.value else 1f
                        alpha = a
                        renderEffect = blurEffect(BLUR_PX * u * (1f - a))
                    }
                ) { MenuValueLabel(ui, oldText) }
            }
            Box(
                Modifier.graphicsLayer {
                    val a = if (ready) inAlpha.value else if (oldText == null) 1f else 0f
                    alpha = a
                    renderEffect = blurEffect(BLUR_PX * u * (1f - a))
                }
            ) { MenuValueLabel(ui, newText) }
        },
        modifier = Modifier
            .graphicsLayer {
                val s = if (ready) scale.value else 1f
                scaleX = s
                scaleY = s
            }
            .drawBehind {
                val a = if (ready) pillAlpha.value else 0f
                if (a > 0f) {
                    // same margins as the pill of the liquid menu (10 dp / 6 dp around the text)
                    val padX = 10.dp.toPx()
                    val padY = 6.dp.toPx()
                    val base = if (ui.dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
                    val accent = ui.accent.copy(alpha = if (ui.dark) 0.38f else 0.30f)
                    val c = lerp(base, accent, tint.value.coerceIn(0f, 1f))
                    val h = size.height + 2f * padY
                    drawRoundRect(
                        color = c.copy(alpha = c.alpha * a),
                        topLeft = Offset(-padX, -padY),
                        size = Size(size.width + 2f * padX, h),
                        cornerRadius = CornerRadius(h / 2f)
                    )
                }
            }
    ) { measurables, _ ->
        val loose = Constraints()   // unbounded: each label keeps its own width
        val placeables = measurables.map { it.measure(loose) }
        val old = if (oldText != null && placeables.size == 2) placeables[0] else null
        val new = placeables.last()
        val h = placeables.maxOf { it.height }
        val w = if (old != null) {
            val t = if (ready) wide.value else 0f
            val lo = min(old.width, new.width)
            // overshoots the target a little and settles; never thinner than 85% of the thinner label (like AttachMicPill)
            max(old.width + (new.width - old.width) * t, lo * 0.85f).roundToInt()
        } else new.width
        layout(w, h) {
            // the END edge (next to the row's edge) stays put, the button grows toward the start side
            val rtl = layoutDirection == LayoutDirection.Rtl
            placeables.forEach { p ->
                val x = if (rtl) 0 else w - p.width
                p.place(x, (h - p.height) / 2)
            }
        }
    }
}
