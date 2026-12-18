package com.xezn.imageresizer

import android.graphics.ColorMatrixColorFilter
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.Canvas
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur as backdropBlur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader

/* تأثير تيليجرام: أيقونة الإعدادات تتحول لدائرة وتندمج (لزج) مع قطرة بمكان الكاميرا الأمامية */
object CameraDrop {
    var scroll by mutableStateOf<ScrollState?>(null)
    var rest by mutableStateOf(Offset.Unspecified)   // مركز الأيقونة قبل السحب
    var cameraY by mutableFloatStateOf(0f)

    val distance: Float get() = (rest.y - cameraY).coerceAtLeast(1f)

    fun progress(): Float {
        val s = scroll ?: return 0f
        if (rest == Offset.Unspecified) return 0f
        return (s.value / distance).coerceIn(0f, 1f)
    }
}

/* الجزيرة (Dynamic Island): لما تندمج الأيقونة بالقطرة وتوصل لنهايتها، القطرة تتمطط لزجاً (مثل قطرة ماء تنقسم وتلتحم)
   وتستقر حبة حول الكاميرا. الضغط عليها يطلق موجة زجاجية (IslandWave) تطلع منها بدون أي حلقات ملونة، وفي مهلة بين الضغطات. */
private const val DROP_SCALE = 0.78f        // تصغير القطرة/الجزيرة عن الحجم الأصلي
private const val RAISE_DP = 2f            // رفع الجزيرة شوي حتى تنطبق على الكاميرا بالضبط
private const val TOP_GAP_DP = 1f           // أقل مسافة بين الجزيرة وحافة الشاشة العليا (صغيرة حتى تنطبق على الكاميرا)
private const val TAP_REACH_DP = 8f         // الجزيرة تنزل شوي حتى يطلع جزء منها تحت شريط الحالة (النظام ياخذ اللمس داخل شريط الحالة)
private const val HIT_EXTRA_DP = 14f        // منطقة ضغط إضافية تحت الجزيرة
private const val ISLAND_W_RATIO = 3.3f     // عرض الجزيرة = قطرها × هذا الرقم
private const val WAVE_MS = 3200            // مدة الموجة المائية
private const val TAP_COOLDOWN_MS = 3400L   // المهلة بين ضغطة وضغطة (أطول من الموجة شوي)

private fun smooth(from: Float, to: Float, x: Float): Float {
    val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

@Composable
fun CameraDropOverlay(accent: Color, iconIndex: Int, backdrop: Backdrop) {
    val view = LocalView.current
    val ctx = LocalContext.current
    val density = LocalDensity.current

    // مكان وحجم الكاميرا من الـ display cutout، وإذا ماكو نستخدم منتصف شريط الحالة
    val insets = view.rootWindowInsets
    val cut = insets?.displayCutout?.boundingRects?.firstOrNull { it.top < view.height / 4 }
    val minR = with(density) { 13.dp.toPx() }
    val maxR = with(density) { 19.dp.toPx() }
    val camX: Float
    val camY: Float
    val camR: Float
    if (cut != null) {
        val d = minOf(cut.width(), cut.height()).toFloat()
        camX = cut.exactCenterX()
        camY = if (cut.height() > cut.width()) cut.bottom - d / 2f else cut.exactCenterY()
        camR = (d / 2f * 1.15f).coerceIn(minR, maxR)
    } else {
        camX = view.width / 2f
        camY = with(density) { 18.dp.toPx() }
        camR = minR
    }
    // حجم القطرة/الجزيرة بعد التصغير، ومكانها: ما تلتصق بحافة الشاشة، وتنزل شوي (لو لزم) حتى يبقى جزء منها تحت شريط الحالة
    val dr = camR * DROP_SCALE
    val sbBottom = (insets?.getInsets(android.view.WindowInsets.Type.statusBars())?.top ?: 0).toFloat()
    val natural = maxOf(camY, dr + with(density) { TOP_GAP_DP.dp.toPx() })
    // الجزيرة تنطبق على مكان الكاميرا الأمامية بالضبط (بدون نزول) ومرفوعة شوي، وما تطلع فوق حافة الشاشة
    val dropY = maxOf(natural - with(density) { RAISE_DP.dp.toPx() }, dr)
    SideEffect { CameraDrop.cameraY = dropY }

    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val tapSource = remember { MutableInteractionSource() }
    val island = remember { Animatable(0f) }   // 0 = قطرة دائرية .. 1 = جزيرة كاملة
    val pulse = remember { Animatable(0f) }    // نبضة الجزيرة (جلاتين) وقت الضغط
    val waveAnim = remember { Animatable(0f) } // تقدم الموجة 0..1 (يُنقل لـ IslandWave)
    DisposableEffect(Unit) { onDispose { IslandWave.progress = 0f } }
    var busyUntil by remember { mutableLongStateOf(0L) }

    val p = CameraDrop.progress()
    // الاندماج وصل لنهايته: الدائرة تتحول لجزيرة بنابض (وترجع دائرة لو سحب المستخدم للأعلى)
    val atEnd = p >= 0.985f
    LaunchedEffect(atEnd) {
        island.animateTo(if (atEnd) 1f else 0f, spring(dampingRatio = 0.5f, stiffness = 170f))
    }
    if (p <= 0f) return

    val pillW = (dr * 2f * ISLAND_W_RATIO).coerceAtMost(view.width * 0.5f)
    val iv = island.value.coerceAtLeast(0f)          // 0 = قطرة .. 1 = جزيرة (النابض يتجاوز 1 شوي = ارتداد لزج)
    val pj = pulse.value
    // تمطط القطرة: فصّان يبتعدان عن المركز وبينهما رقبة رفيعة تسمك لين تلتحم (مثل قطرة تنقسم وتلتحم)
    val sep = (pillW - 2f * dr) / 2f * iv * (1f + 0.06f * pj)
    val sq = (4f * iv * (1f - iv)).coerceIn(0f, 1f)  // أقصى تمطط بنص الحركة
    val over = (iv - 1f).coerceAtLeast(0f)           // الارتداد: الرقبة ترق شوي ثم ترجع
    val thin = maxOf(sq * 0.55f, (over * 3f).coerceAtMost(0.35f))
    val neck = 1f - thin                             // 1 = سمك كامل .. أقل = رقبة أرفع
    val lobeR = dr * (1f - 0.05f * sq) * (1f - 0.05f * pj)

    val rest = CameraDrop.rest
    val scrolled = CameraDrop.scroll?.value ?: 0

    val full = with(density) { 84.dp.toPx() }
    val side = mix(full, dr * 1.5f, smooth(0f, 1f, p))
    val x = mix(rest.x, camX, smooth(0f, 0.85f, p))
    val y = (rest.y - scrolled).coerceAtLeast(dropY)
    val corner = side * mix(24f / 84f, 0.5f, smooth(0f, 0.4f, p))

    // مقدار الالتصاق (0 منفصلين .. 1 ذابت) حسب المسافة بين حافة الأيقونة وحافة القطرة
    val gap = (y - dropY) - dr - side / 2f
    val m = 1f - smooth(with(density) { -14.dp.toPx() }, with(density) { 18.dp.toPx() }, gap)

    val appear = smooth(0.03f, 0.35f, p)
    // الدائرة (الأيقونة) نفسها تتحول لزجاج أثناء السحب: الصورة تخف والزجاج يظهر مكانها (بدون أي دائرة ثانية ورا)،
    // وقرب الكاميرا تنذاب بالقطرة الزجاجية اللي تنتفخ شوي وقت الاندماج وبعدها تتمطط جزيرة
    val glassB = smooth(0.15f, 0.7f, p)
    val iconA = 1f - glassB
    val blobA = glassB * (1f - smooth(0.55f, 1f, m))
    val swell = 1f + 0.14f * 4f * m * (1f - m)

    Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = androidx.compose.ui.AbsoluteAlignment.TopLeft) {
        // الأيقونة قبل ما تصير زجاج
        if (iconA > 0.01f) {
            AppIconThumb(
                ctx, iconIndex,
                Modifier
                    .absoluteOffset { IntOffset((x - side / 2f).roundToInt(), (y - side / 2f).roundToInt()) }
                    .size(with(density) { side.toDp() })
                    .graphicsLayer {
                        alpha = iconA
                        clip = true
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(corner)
                    }
            )
        }
        // الدائرة الزجاجية (الأيقونة نفسها): Liquid Glass من الـ backdrop
        if (blobA > 0.01f) {
            Box(
                Modifier
                    .absoluteOffset { IntOffset((x - side / 2f).roundToInt(), (y - side / 2f).roundToInt()) }
                    .size(with(density) { side.toDp() })
                    .graphicsLayer { alpha = blobA }
                    .islandGlass(backdrop, side) {
                        if (corner >= side * 0.49f) Capsule() else RoundedRectangle(with(density) { corner.toDp() })
                    }
            )
        }
        // قطرة الكاميرا / الجزيرة الزجاجية
        if (appear > 0f) {
            val gr = lobeR * mix(0.3f, 1f, appear) * swell
            val gw = 2f * (sep + gr)
            val gh = 2f * gr
            Box(
                Modifier
                    .absoluteOffset { IntOffset((camX - gw / 2f).roundToInt(), (dropY - gr).roundToInt()) }
                    .size(with(density) { gw.toDp() }, with(density) { gh.toDp() })
                    .graphicsLayer { alpha = appear }
                    .islandGlass(backdrop, gh) { Capsule() }
            )
        }

        // منطقة الضغط على الجزيرة (تشتغل بس لما تستقر). تمتد تحتها شوي لأن النظام ياخذ اللمس داخل شريط الحالة نفسه
        if (iv > 0.9f) {
            val hitW = pillW
            val hitTop = dropY - dr
            // منطقة الضغط تمتد لتحت شريط الحالة (النظام ياخذ اللمس داخله) حتى تبقى الجزيرة تنضغط وهي فوق
            val hitBottom = maxOf(dropY + dr + with(density) { HIT_EXTRA_DP.dp.toPx() }, sbBottom + with(density) { TAP_REACH_DP.dp.toPx() })
            val hitH = hitBottom - hitTop
            Box(
                Modifier
                    .align(androidx.compose.ui.AbsoluteAlignment.TopLeft)
                    .absoluteOffset { IntOffset((camX - hitW / 2f).roundToInt(), hitTop.roundToInt()) }
                    .size(with(density) { hitW.toDp() }, with(density) { hitH.toDp() })
                    .clickable(interactionSource = tapSource, indication = null) {
                        // مهلة: أي ضغطة خلال فترة الموجة تنتجاهل (ما ينفع يكرر الضغط بنفس الثانية)
                        val now = SystemClock.uptimeMillis()
                        if (now < busyUntil) return@clickable
                        busyUntil = now + TAP_COOLDOWN_MS
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        scope.launch {
                            pulse.snapTo(1f)
                            pulse.animateTo(0f, spring(dampingRatio = 0.38f, stiffness = 320f))
                        }
                        scope.launch {
                            IslandWave.center = Offset(camX, dropY)
                            IslandWave.startR = dr
                            try {
                                waveAnim.snapTo(0f)
                                waveAnim.animateTo(1f, tween(WAVE_MS, easing = LinearOutSlowInEasing)) { IslandWave.progress = value }
                            } finally {
                                IslandWave.progress = 0f
                            }
                        }
                    }
            )
        }
    }
}

/* زجاج Liquid Glass من مكتبة backdrop للجزيرة: ضبابية بسيطة وانكسار عند الحواف (الشفافية تخلي اللي ورا يبين) */
private fun Modifier.islandGlass(backdrop: Backdrop, minDim: Float, shape: () -> Shape): Modifier =
    this.drawBackdrop(
        backdrop = backdrop,
        shape = shape,
        effects = {
            vibrancy()
            backdropBlur(2.5f.dp.toPx())
            lens(minOf(12.dp.toPx(), minDim * 0.42f), minOf(24.dp.toPx(), minDim * 0.9f))
        },
        onDrawSurface = { drawRect(Color.White.copy(alpha = 0.06f)) }
    )
