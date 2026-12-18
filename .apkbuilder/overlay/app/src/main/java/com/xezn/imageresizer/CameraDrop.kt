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
import com.kyant.shapes.Capsule
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.LocalGlasmioDisplayCutoutFixEnabled
import io.github.neoruaa.glasmio.core.glasmioColorScheme
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.GlassSurface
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
fun CameraDropOverlay(accent: Color, iconIndex: Int, glassBackdrop: io.github.neoruaa.glasmio.glass.render.Backdrop, dark: Boolean) {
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

    // طبقة وحدة: الصورة تنرسم SrcAtop فما يطلع منها أي طرف خارج شكل القطرة
    // التحويل لزجاج Liquid Glass يصير أثناء السحب: من تقرب الأيقونة للكاميرا يبدأ الأزرق يخف والزجاج يظهر،
    // وبنهاية الاندماج تكون الجزيرة زجاج كامل (ويكمل التمطط بعدها)
    val glassA = maxOf(smooth(0.3f, 0.95f, p), smooth(0.05f, 0.55f, iv))
    val gooA = 1f - maxOf(smooth(0.5f, 1f, p), smooth(0.25f, 0.8f, iv))

    Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = androidx.compose.ui.AbsoluteAlignment.TopLeft) {
    // الجزيرة الزجاجية: نفس مادة Glasmio الأصلية حقت الشريط السفلي (حواف وانكسار وإضاءة حقيقية).
    // تنرسم تحت طبقة الضغط حتى ما تمنع اللمس.
    if (glassA > 0.01f && appear > 0f) {
        val gr = lobeR * mix(0.3f, 1f, appear)
        val gw = 2f * (sep + gr)
        val gh = 2f * gr
        CompositionLocalProvider(LocalGlasmioDisplayCutoutFixEnabled provides false) {
            GlasmioTheme(
                isDark = dark,
                colorScheme = remember(dark, accent) { glasmioColorScheme(dark, accent) }
            ) {
                GlasmioBackdropProvider(glassBackdrop) {
                    GlassSurface(
                        modifier = Modifier
                            .absoluteOffset { IntOffset((camX - gw / 2f).roundToInt(), (dropY - gr).roundToInt()) }
                            .size(with(density) { gw.toDp() }, with(density) { gh.toDp() })
                            .graphicsLayer { alpha = glassA },
                        backdrop = glassBackdrop,
                        shape = Capsule(),
                        frostRadius = 2.5.dp,
                        refractionHeight = minOf(12.dp, with(density) { (gh * 0.4f).toDp() }),
                        refractionAmount = 22.dp
                    ) {}
                }
            }
        }
    }
    Box(Modifier.fillMaxWidth().height(320.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        Canvas(Modifier.fillMaxWidth().height(320.dp).graphicsLayer { renderEffect = goo; alpha = gooA }) {
            drawCircle(dropColor, dr * mix(0.3f, 1f, appear) * neck, Offset(camX, dropY), alpha = if (appear > 0f) 1f else 0f)
            // جسم الأيقونة الذايب: يصغر مع رقبة التمطط حتى ما يمنعها ترق، ويبقى مركزه ثابت
            val sd = side * neck
            val w = sd * (1f - stretch * 0.25f)
            val h = sd * (1f + stretch * 0.5f)
            val hb = side * (1f + stretch * 0.5f)
            val cyBlob = y + side / 2f - hb / 2f
            drawRoundRect(
                blobColor,
                topLeft = Offset(x - w / 2f, cyBlob - h / 2f),
                size = Size(w, h),
                cornerRadius = CornerRadius(minOf(corner, w / 2f))
            )
            // الجزيرة: فصّان + جسر بينهما، والفلتر اللزج يلحمهم
            if (iv > 0.01f) {
                drawCircle(dropColor, lobeR, Offset(camX - sep, dropY))
                drawCircle(dropColor, lobeR, Offset(camX + sep, dropY))
                val bh = lobeR * 2f * neck
                if (sep > 1f) {
                    drawRoundRect(
                        dropColor,
                        topLeft = Offset(camX - sep, dropY - bh / 2f),
                        size = Size(2f * sep, bh),
                        cornerRadius = CornerRadius(bh / 2f)
                    )
                }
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
}
