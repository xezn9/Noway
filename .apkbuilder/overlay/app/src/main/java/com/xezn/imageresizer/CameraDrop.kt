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
import androidx.compose.foundation.Canvas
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

/* الجزيرة (Dynamic Island): لما تندمج الأيقونة بالقطرة وتوصل لنهايتها، القطرة تتمدد لحبة (pill) حول الكاميرا.
   الضغط عليها يطلق موجة (حلقات بنفس شكل الجزيرة) تطلع منها، وفي مهلة بين كل ضغطة وضغطة. */
private const val ISLAND_W_RATIO = 3.3f      // عرض الجزيرة = قطر القطرة × هذا الرقم
private const val WAVE_MS = 1300             // مدة الموجة
private const val TAP_COOLDOWN_MS = 1500L    // المهلة بين ضغطة وضغطة (أطول من الموجة شوي)

private fun smooth(from: Float, to: Float, x: Float): Float {
    val t = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

@Composable
fun CameraDropOverlay(accent: Color, iconIndex: Int) {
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
    SideEffect { CameraDrop.cameraY = camY }

    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val tapSource = remember { MutableInteractionSource() }
    val island = remember { Animatable(0f) }   // 0 = قطرة دائرية .. 1 = جزيرة كاملة
    val pulse = remember { Animatable(0f) }    // نبضة الجزيرة (جلاتين) وقت الضغط
    val wave = remember { Animatable(0f) }     // تقدم الموجة 0..1
    var busyUntil by remember { mutableLongStateOf(0L) }

    val p = CameraDrop.progress()
    // الاندماج وصل لنهايته: الدائرة تتحول لجزيرة بنابض (وترجع دائرة لو سحب المستخدم للأعلى)
    val atEnd = p >= 0.985f
    LaunchedEffect(atEnd) {
        island.animateTo(if (atEnd) 1f else 0f, spring(dampingRatio = 0.62f, stiffness = 260f))
    }
    if (p <= 0f) return

    val circleD = camR * 2f
    val pillW = (circleD * ISLAND_W_RATIO).coerceAtMost(view.width * 0.5f)
    val isl = island.value.coerceAtLeast(0f)
    val islandW = mix(circleD, pillW, isl) * (1f + 0.10f * pulse.value)
    val islandH = circleD * (1f - 0.07f * pulse.value)
    val rest = CameraDrop.rest
    val scrolled = CameraDrop.scroll?.value ?: 0

    val full = with(density) { 84.dp.toPx() }
    val side = mix(full, camR * 1.5f, smooth(0f, 1f, p))
    val x = mix(rest.x, camX, smooth(0f, 0.85f, p))
    val y = (rest.y - scrolled).coerceAtLeast(camY)
    val corner = side * mix(24f / 84f, 0.5f, smooth(0f, 0.4f, p))

    // مقدار الالتصاق (0 منفصلين .. 1 ذابت) حسب المسافة بين حافة الأيقونة وحافة القطرة
    val gap = (y - camY) - camR - side / 2f
    val m = 1f - smooth(with(density) { -14.dp.toPx() }, with(density) { 18.dp.toPx() }, gap)

    val iconColor = IconBackgrounds[iconIndex]
    val blended = lerp(accent, iconColor, 0.5f)
    val t = smooth(0f, 0.8f, m)
    val blobColor = lerp(iconColor, blended, t)
    val dropColor = lerp(accent, blended, t)
    val appear = smooth(0.03f, 0.35f, p)
    // تتمطط باتجاه القطرة أثناء الالتصاق حتى ما تبقى دائرة
    val stretch = 4f * m * (1f - m) * 0.35f

    val goo = remember(density) {
        val r = with(density) { 11.dp.toPx() }
        // ضباب ثم عتبة على الشفافية = اندماج لزج
        val threshold = android.graphics.ColorMatrix(
            floatArrayOf(
                1f, 0f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f, 0f,
                0f, 0f, 1f, 0f, 0f,
                0f, 0f, 0f, 40f, -5100f
            )
        )
        AndroidRenderEffect.createColorFilterEffect(
            ColorMatrixColorFilter(threshold),
            AndroidRenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL)
        ).asComposeRenderEffect()
    }

    Box(Modifier.fillMaxWidth().height(420.dp)) {
    // موجة الجزيرة: حلقات بنفس شكل الجزيرة تتوسع منها وتتحول تدريجياً لدوائر وتذوب (تحت الجزيرة نفسها)
    if (wave.value > 0.001f && wave.value < 0.999f) {
        Canvas(Modifier.fillMaxSize()) {
            val w0 = wave.value
            val maxInflate = minOf(size.width * 0.9f, 330.dp.toPx())
            val flat0 = (pillW - circleD).coerceAtLeast(0f)
            for (i in 0 until 3) {
                val t = ((w0 - i * 0.16f) / 0.68f).coerceIn(0f, 1f)
                if (t <= 0f || t >= 1f) continue
                val e = 1f - (1f - t) * (1f - t) * (1f - t)          // تبدأ سريعة وتهدأ
                val inflate = e * maxInflate
                val rw = circleD + flat0 * (1f - e) + 2f * inflate    // الجزء المسطح يذوب لين تصير الحلقة دائرة
                val rh = circleD + 2f * inflate
                val a = (1f - t) * (1f - t)
                val sw = mix(5.dp.toPx(), 1.2f.dp.toPx(), t)
                val tl = Offset(camX - rw / 2f, camY - rh / 2f)
                val cr = CornerRadius(rh / 2f)
                // توهج عريض خفيف + خط رفيع واضح
                drawRoundRect(accent.copy(alpha = 0.22f * a), tl, Size(rw, rh), cr, style = Stroke(sw * 3.2f))
                drawRoundRect(accent.copy(alpha = 0.85f * a * (1f - 0.25f * i)), tl, Size(rw, rh), cr, style = Stroke(sw))
            }
        }
    }
    // طبقة وحدة: الصورة تنرسم SrcAtop فما يطلع منها أي طرف خارج شكل القطرة
    Box(Modifier.fillMaxWidth().height(320.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        Canvas(Modifier.fillMaxWidth().height(320.dp).graphicsLayer { renderEffect = goo }) {
            drawCircle(dropColor, camR * mix(0.3f, 1f, appear), Offset(camX, camY), alpha = if (appear > 0f) 1f else 0f)
            val w = side * (1f - stretch * 0.25f)
            val h = side * (1f + stretch * 0.5f)
            drawRoundRect(
                blobColor,
                topLeft = Offset(x - w / 2f, y + side / 2f - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(minOf(corner, w / 2f))
            )
            // الجزيرة: تتمدد من مركز الكاميرا وتلتحم لزجاً مع القطرة
            if (isl > 0.01f) {
                drawRoundRect(
                    dropColor,
                    topLeft = Offset(camX - islandW / 2f, camY - islandH / 2f),
                    size = Size(islandW, islandH),
                    cornerRadius = CornerRadius(islandH / 2f)
                )
            }
        }
        val imageAlpha = 1f - smooth(0.4f, 1f, m)
        if (imageAlpha > 0f) {
            // الإحداثيات مطلقة (من يسار الشاشة) حتى مع اتجاه RTL
            Box(
                Modifier.fillMaxWidth().height(320.dp).drawWithContent {
                    drawIntoCanvas { canvas ->
                        canvas.saveLayer(
                            Rect(Offset.Zero, size),
                            Paint().apply { blendMode = BlendMode.SrcAtop }
                        )
                        drawContent()
                        canvas.restore()
                    }
                },
                contentAlignment = androidx.compose.ui.AbsoluteAlignment.TopLeft
            ) {
                AppIconThumb(
                    ctx, iconIndex,
                    Modifier
                        .size(with(density) { side.toDp() })
                        .graphicsLayer {
                            alpha = imageAlpha
                            translationX = x - side / 2f
                            translationY = y - side / 2f
                            clip = true
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(corner)
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        // حافة ناعمة تتآكل تدريجياً، فيبقى الشكل الخارجي هو القطرة اللزجة فقط
                        .drawWithContent {
                            drawContent()
                            if (m > 0f) drawRect(
                                Brush.radialGradient(
                                    0f to Color.Black,
                                    (1f - m * 0.9f).coerceIn(0.05f, 0.99f) to Color.Black,
                                    1f to Color.Transparent,
                                    radius = size.width / 2f * (1f + (1f - m) * 0.42f)
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        }
                        .blur((m * 8f).dp)
                )
            }
        }

        // منطقة الضغط على الجزيرة (تشتغل بس لما تستقر الجزيرة)
        if (isl > 0.9f) {
            val hitW = pillW
            val hitH = maxOf(circleD, with(density) { 48.dp.toPx() })
            Box(
                Modifier
                    .align(androidx.compose.ui.AbsoluteAlignment.TopLeft)
                    .absoluteOffset { IntOffset((camX - hitW / 2f).roundToInt(), (camY - hitH / 2f).roundToInt()) }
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
                            wave.snapTo(0f)
                            wave.animateTo(1f, tween(WAVE_MS, easing = LinearEasing))
                        }
                    }
            )
        }
    }
    }
}
