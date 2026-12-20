package com.xezn.imageresizer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/* منتقي الألوان الكامل: ثلاث سلايدرات (الدرجة، التشبّع، السطوع) = أي لون موجود */

fun hsvColor(h: Float, s: Float, v: Float): Color =
    Color(
        android.graphics.Color.HSVToColor(
            floatArrayOf(h.coerceIn(0f, 359.9f), s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
        )
    )

/** سلايدر بمسار ملوّن (gradient) وكرة تتبع الإصبع. داخله دايماً LTR عشان الألوان والسحب يتطابقون. */
@Composable
fun SpectrumSlider(
    value: Float,
    onChange: (Float) -> Unit,
    brush: Brush,
    thumbColor: Color,
    modifier: Modifier = Modifier
) {
    val currentOnChange by rememberUpdatedState(onChange)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            modifier
                .fillMaxWidth()
                .height(36.dp)
        ) {
            val density = LocalDensity.current
            val widthPx = with(density) { maxWidth.toPx() }
            val thumbPx = with(density) { 30.dp.toPx() }
            val travel = (widthPx - thumbPx).coerceAtLeast(1f)

            Box(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .height(16.dp)
                    .clip(CircleShape)
                    .background(brush)
                    .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
            )

            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .graphicsLayer { translationX = value.coerceIn(0f, 1f) * travel }
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .padding(4.dp)
                    .clip(CircleShape)
                    .background(thumbColor)
            )

            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(widthPx) {
                        fun toValue(x: Float) = ((x - thumbPx / 2f) / travel).coerceIn(0f, 1f)
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            currentOnChange(toValue(down.position.x))
                            val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                                change.consume()
                            }
                            if (slop != null) {
                                horizontalDrag(slop.id) { change ->
                                    currentOnChange(toValue(change.position.x))
                                    change.consume()
                                }
                            }
                        }
                    }
            )
        }
    }
}

@Composable
private fun ColorSliderRow(
    ui: UiCtx,
    title: String,
    percent: Int,
    value: Float,
    brush: Brush,
    thumbColor: Color,
    onChange: (Float) -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = ui.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
            Text("$percent%", color = ui.subText, fontSize = 14.sp)
        }
        SpectrumSlider(value, onChange, brush, thumbColor)
    }
}

/** صفوف "لون مخصص": معاينة اللون + سلايدرات الدرجة والتشبّع والسطوع. تُوضع داخل IosGroup. */
@Composable
fun ColumnScope.CustomAccentRows(ui: UiCtx, settings: SettingsStore) {
    val h = settings.accentHue
    val s = settings.accentSat
    val v = settings.accentVal
    val current = hsvColor(h, s, v)

    IosRow(ui, tr("لون مخصص", "Custom color"), icon = R.drawable.ic_row_palette, iconBg = IosColors.Pink) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(current)
                .border(
                    if (settings.customAccent) 3.dp else 1.dp,
                    if (settings.customAccent) ui.text else Color.White.copy(alpha = 0.3f),
                    CircleShape
                )
        )
    }
    IosDivider(ui)

    val hueBrush = Brush.horizontalGradient(
        (0..6).map { hsvColor(it * 60f, 1f, 1f) }
    )
    ColorSliderRow(
        ui, tr("الدرجة", "Hue"), (h / 360f * 100f).roundToInt(), h / 360f, hueBrush, current
    ) { settings.updateCustomAccent(h = it * 360f) }

    IosDivider(ui, withIcon = false)
    ColorSliderRow(
        ui, tr("التشبّع", "Saturation"), (s * 100f).roundToInt(), s,
        Brush.horizontalGradient(listOf(hsvColor(h, 0f, v), hsvColor(h, 1f, v))), current
    ) { settings.updateCustomAccent(s = it) }

    IosDivider(ui, withIcon = false)
    ColorSliderRow(
        ui, tr("السطوع", "Brightness"), (v * 100f).roundToInt(), v,
        Brush.horizontalGradient(listOf(Color.Black, hsvColor(h, s, 1f))), current
    ) { settings.updateCustomAccent(v = it) }
}

/** دائرة معاينة اللون على طرف الصف (مع حلقة لما يكون هو المختار). */
@Composable
fun AccentDot(ui: UiCtx, color: Color, selected: Boolean) {
    Box(
        Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                if (selected) 3.dp else 1.dp,
                if (selected) ui.text else Color.White.copy(alpha = 0.3f),
                CircleShape
            )
    )
}

/** محتوى قائمة "لون الأزرار": شبكة الألوان الجاهزة (7 بكل صف). الاختيار يطبّق اللون ويسكّر القائمة. */
@Composable
fun AccentGridMenuContent(ui: UiCtx, settings: SettingsStore, onPicked: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        AccentColors.chunked(7).forEachIndexed { rowIndex, rowColors ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                rowColors.forEachIndexed { colIndex, col ->
                    val index = rowIndex * 7 + colIndex
                    val selected = !settings.customAccent && settings.accentIndex == index
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(col)
                            .border(
                                if (selected) 3.dp else 1.dp,
                                if (selected) ui.text else Color.White.copy(alpha = 0.3f),
                                CircleShape
                            )
                            .clickable {
                                settings.updateAccent(index)
                                onPicked()
                            }
                    )
                }
            }
        }
    }
}

/** محتوى قائمة "لون مخصص": سلايدرات الدرجة والتشبّع والسطوع (التغيير ينطبق مباشرة والقائمة تبقى مفتوحة). */
@Composable
fun CustomAccentMenuContent(ui: UiCtx, settings: SettingsStore) {
    val h = settings.accentHue
    val s = settings.accentSat
    val v = settings.accentVal
    val current = hsvColor(h, s, v)

    Column(
        Modifier
            .fillMaxSize()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        val hueBrush = Brush.horizontalGradient((0..6).map { hsvColor(it * 60f, 1f, 1f) })
        ColorSliderRow(
            ui, tr("الدرجة", "Hue"), (h / 360f * 100f).roundToInt(), h / 360f, hueBrush, current
        ) { settings.updateCustomAccent(h = it * 360f) }

        IosDivider(ui, withIcon = false)
        ColorSliderRow(
            ui, tr("التشبّع", "Saturation"), (s * 100f).roundToInt(), s,
            Brush.horizontalGradient(listOf(hsvColor(h, 0f, v), hsvColor(h, 1f, v))), current
        ) { settings.updateCustomAccent(s = it) }

        IosDivider(ui, withIcon = false)
        ColorSliderRow(
            ui, tr("السطوع", "Brightness"), (v * 100f).roundToInt(), v,
            Brush.horizontalGradient(listOf(Color.Black, hsvColor(h, s, 1f))), current
        ) { settings.updateCustomAccent(v = it) }
    }
}

/**
 * معاينة لون الأزرار: زر أساسي + زر فاتح + مفتاح تشغيل + سلايدر بلون التطبيق الحالي.
 * تتغير مباشرة (بانتقال ناعم) أثناء سحب الألوان. تُوضع داخل IosGroup تحت صف "لون مخصص".
 */
@Composable
fun AccentPreviewRow(ui: UiCtx, accent: Color) {
    val color by animateColorAsState(accent, tween(120), label = "accentPreview")
    val onColor = if (color.luminance() > 0.6f) Color(0xFF101828) else Color.White

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(tr("معاينة", "Preview"), color = ui.subText, fontSize = 13.sp)

        // الزر الأساسي + الزر الفاتح
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(color),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    tr("حفظ", "Save"), color = onColor, fontSize = 16.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                )
            }
            Box(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.18f))
                    .border(1.dp, color.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    tr("إلغاء", "Cancel"), color = color, fontSize = 16.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                )
            }
        }

        // مفتاح التشغيل + سلايدر
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                Modifier
                    .width(52.dp)
                    .height(32.dp)
                    .clip(CircleShape)
                    .background(color)
                    .padding(3.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(
                    Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            }
            Box(
                Modifier
                    .weight(1f)
                    .height(32.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(ui.fieldBg)
                )
                Box(
                    Modifier
                        .fillMaxWidth(0.62f)
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(color)
                )
            }
        }
    }
}
