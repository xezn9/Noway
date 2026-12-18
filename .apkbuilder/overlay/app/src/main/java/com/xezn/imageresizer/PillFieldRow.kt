package com.xezn.imageresizer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import kotlin.math.roundToInt
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.xezn.imageresizer.anim.blurEffect
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * PillFieldRow.kt — the "الاسم المخصص" row (the field that appears under the file-name menu) built on the motion of
 * AttachMicPill.kt (the clip + mic button of the Duties chat bar, which is the "Edit" <-> "Done" button of EditDoneToolbar.kt).
 *
 * The field is the pill. Mapping to AttachMicPill:
 *   wide pill (with the mic)  = the field at its full width, with its text                    (the row is shown)
 *   round button (clip only)  = a small circle in the app colour at the END edge of the row     (the row is hidden)
 * "اسم مخصص" chosen   -> the circle grows into the field (like the mic coming back: the pill grows, the colour goes back to the
 *                        pill colour, the text appears after 160 ms out of the blur).
 * "الاسم الأصلي" chosen -> the field melts back into the circle (like the mic leaving), then the row is removed ([onExited]).
 *
 * Every number is the one of AttachMicPill.kt, unchanged (the shapes of the motion are unchanged, the time is stretched by SLOWDOWN):
 *  - WIDTH   spring (zeta 0.6, stiffness 400): overshoots the target a little and settles.
 *  - PULSE   scale goes linearly to x1.19 in 100 ms, then spring (zeta 0.6, stiffness 200, start velocity 0) back to 1.
 *  - COLOUR  after 30 ms, spring (zeta 1, stiffness 625) between the pill colour and the app colour.
 *  - CONTENT the text that leaves fades in 40 ms (after 10 ms) with a blur; the one that comes in appears after 160 ms over 60 ms
 *            and sharpens out of the blur.
 *  - The pill grows from the END edge toward the start side: the end edge (like the clip button) does not move.
 * The icon + title of the row only fade (no blur delay): they are not part of the button.
 */

private val SLOT = 40.dp
private const val SLOWDOWN = 1.6f          // same as AttachMicPill: 1 = the original speed
private fun slowMs(ms: Int): Int = (ms * SLOWDOWN).toInt()
private fun slowK(stiffness: Float): Float = stiffness / (SLOWDOWN * SLOWDOWN)

private const val BLUR_PX = 9f             // max blur while the content is swapped (px on a 1080 wide screen)
private const val PEAK_SCALE = 1.19f
private const val ACCENT_WHEN_CIRCLE = true

private fun mixSrgb(a: Color, b: Color, f: Float): Color = Color(
    red = a.red + (b.red - a.red) * f,
    green = a.green + (b.green - a.green) * f,
    blue = a.blue + (b.blue - a.blue) * f,
    alpha = a.alpha + (b.alpha - a.alpha) * f
)

/**
 * [shown] = the field is there (true) or it is going away (false).
 * [animateFirst] = true when this row is just being created because the option was chosen (it grows from the circle);
 *                  false when the screen opens with the option already on (it is simply there, no motion).
 * [onExited] is called once the field has melted back into the circle: the caller then removes the row.
 */
@Composable
fun IosPillFieldRow(
    ui: UiCtx,
    title: String,
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    icon: Int,
    iconBg: Color,
    shown: Boolean,
    animateFirst: Boolean,
    onExited: () -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    val density = LocalDensity.current
    val u = LocalConfiguration.current.screenWidthDp * density.density / 1080f   // 1 on a 1080 wide screen

    val startFull = shown && !animateFirst
    val wide = remember { Animatable(if (startFull) 1f else 0f) }       // 1 = the field .. 0 = the circle
    val scale = remember { Animatable(1f) }
    val tint = remember { Animatable(if (startFull) 0f else 1f) }       // 0 = pill colour .. 1 = app colour
    val contentA = remember { Animatable(if (startFull) 1f else 0f) }   // the text inside the field
    val labelA = remember { Animatable(if (startFull) 1f else 0f) }     // icon + title of the row
    val collapse = remember { Animatable(1f) }                          // 1 = الصف كامل .. 0 = مطوي (بعد ما تتحول الخانة لدائرة)
    var started by remember { mutableStateOf(false) }
    val onExitedNow by rememberUpdatedState(onExited)

    LaunchedEffect(shown) {
        if (!started) {
            started = true
            if (!animateFirst || !shown) return@LaunchedEffect   // the first show does not run unless the row was just created
        }
        if (shown) collapse.snapTo(1f)
        coroutineScope {
            launch { wide.animateTo(if (shown) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = slowK(400f))) }
            launch {
                scale.animateTo(PEAK_SCALE, tween(durationMillis = slowMs(100), easing = LinearEasing))
                scale.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = slowK(200f)), initialVelocity = 0f)
            }
            launch {
                delay(slowMs(30).toLong())
                tint.animateTo(if (shown) 0f else 1f, spring(dampingRatio = 1f, stiffness = slowK(625f)))
            }
            launch {
                if (shown) contentA.animateTo(1f, tween(durationMillis = slowMs(60), delayMillis = slowMs(160), easing = LinearEasing))
                else contentA.animateTo(0f, tween(durationMillis = slowMs(40), delayMillis = slowMs(10), easing = LinearEasing))
            }
            launch {
                if (shown) labelA.animateTo(1f, tween(durationMillis = slowMs(60), delayMillis = slowMs(40), easing = LinearEasing))
                else labelA.animateTo(0f, tween(durationMillis = slowMs(40), delayMillis = slowMs(10), easing = LinearEasing))
            }
        }
        if (!shown) {
            // الدائرة تصغر والصف يطوي ارتفاعه بنعومة قبل ما ينحذف (بدل ما يختفي فجأة وتقفز الصفوف اللي تحته)
            collapse.animateTo(0f, tween(durationMillis = 260, easing = FastOutSlowInEasing))
            onExitedNow()
        }
    }

    val baseFill = ui.fieldBg
    val circleFill = if (ACCENT_WHEN_CIRCLE) ui.accent.copy(alpha = if (ui.dark) 0.85f else 0.75f) else baseFill
    val fill = mixSrgb(circleFill, baseFill, 1f - tint.value)
    val ring: Brush =
        if (ui.dark) Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.05f)))
        else Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.10f), Color.Black.copy(alpha = 0.04f)))

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .layout { m, c ->
                val pl = m.measure(c)
                layout(pl.width, (pl.height * collapse.value).roundToInt()) { pl.place(0, 0) }
            }
            .clipToBounds()
            .graphicsLayer { alpha = collapse.value }
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // icon + title: they only fade (with a little blur), they are not part of the button
        Row(
            Modifier.graphicsLayer {
                alpha = labelA.value
                renderEffect = blurEffect(BLUR_PX * u * (1f - labelA.value))
            },
            verticalAlignment = Alignment.CenterVertically
        ) {
            IosIcon(icon, iconBg)
            Spacer(Modifier.width(12.dp))
            Text(title, color = ui.text, fontSize = 17.sp, maxLines = 1, softWrap = false)
        }

        BoxWithConstraints(
            Modifier
                .weight(1f)
                .padding(start = 12.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            val full = maxWidth
            val width = lerp(SLOT, full, wide.value).coerceAtLeast(SLOT * 0.85f)

            Box(
                Modifier
                    .width(width)
                    .height(SLOT)
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                    }
                    .clip(CircleShape)
                    .background(fill, CircleShape)
                    .border(0.8.dp, ring, CircleShape)
            ) {
                // the content is always as wide as the full field; the pill is only a window on it and the END edge stays put
                Box(
                    Modifier
                        .fillMaxHeight()
                        .wrapContentWidth(Alignment.End, unbounded = true)
                ) {
                    Box(
                        Modifier
                            .width(full)
                            .fillMaxHeight()
                            .padding(horizontal = 16.dp)
                            .graphicsLayer {
                                alpha = contentA.value
                                renderEffect = blurEffect(BLUR_PX * u * (1f - contentA.value))
                            },
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        BasicTextField(
                            value = value,
                            onValueChange = onChange,
                            singleLine = true,
                            enabled = shown,
                            textStyle = TextStyle(color = ui.text, fontSize = 17.sp, textAlign = TextAlign.End),
                            cursorBrush = SolidColor(ui.accent),
                            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.CenterEnd) {
                                    if (value.isEmpty()) {
                                        Text(
                                            placeholder,
                                            color = ui.subText.copy(alpha = 0.6f),
                                            fontSize = 17.sp,
                                            textAlign = TextAlign.End,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Clip
                                        )
                                    }
                                    inner()
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
