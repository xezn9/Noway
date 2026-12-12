package com.xezn.imageresizer

import android.animation.ValueAnimator
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.neoruaa.glasmio.glass.render.drawBackdrop
import io.github.neoruaa.glasmio.glass.render.effects.blur
import io.github.neoruaa.glasmio.glass.render.effects.lens
import io.github.neoruaa.glasmio.glass.render.effects.vibrancy
import io.github.neoruaa.glasmio.glass.render.highlight.Highlight
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * عجلة (طبلة) عمودية — منقولة من FeatureWheel.java في HyperSpring إلى Compose بنفس الفيزياء:
 *  - العنصر اللي بالنص حاد وبحجم كامل داخل إطار "عدسة"، والباقي كل ما بعد عن النص يميل أكثر
 *    ويصغر ويبهت ويتغبّش، وفوق وتحت يذوبون في خلفية الصفحة.
 *  - السحب 1:1، وعند الإفلات بسرعة تكمل دوران وتتباطأ بالاحتكاك، وبعدها نابض يثبّتها على أقرب عنصر.
 *  - العجلة تدور دورة كاملة (بعد آخر عنصر يرجع الأول).
 *  - اهتزاز خفيف كل ما مر عنصر بالنص.
 *  - لمس عنصر ثاني يجيبه للنص، ولمس اللي بالنص يعيد تطبيقه.
 */

private const val STEP_DEG = 26f      // الدرجات بين عنصر والتالي
private const val MAX_DEG = 82f       // أبعد من هذا الزاوية العنصر ما يظهر (خلف الطبلة)
private const val VISIBLE_DEG = 64f   // الجزء الظاهر من الطبلة فوق وتحت (يحدد ارتفاع العجلة)
private const val GAP = 1.06f         // المسافة بين العناصر عند النص بالنسبة لارتفاع العنصر
private const val SNAP_K = 170f       // صلابة النابض
private const val SNAP_ZETA = 0.82f   // التخميد
private const val FRICTION = 3.2f     // احتكاك الدوران الحر
private const val SETTLE_SPEED = 2.2f // أقل من هذي السرعة (عنصر/ثانية) تتوقف وتثبت
private const val DEG2RAD = (PI / 180.0).toFloat()

@Stable
private class WheelState(val n: Int, initial: Int) {
    /** العنصر اللي بالنص (قيمة مستمرة، 2.4 = بين الثاني والثالث). دائماً داخل [0, n). */
    var pos by mutableFloatStateOf(initial.toFloat())
    var vel = 0f
    var target = Float.NaN
    var job: Job? = null
    var tickAt = initial

    fun wrap(p: Float): Float {
        var x = p % n
        if (x < 0f) x += n
        return x
    }

    fun rnd(x: Float): Float = floor(x + 0.5f)

    fun centerIndex(): Int = ((rnd(pos).toInt() % n) + n) % n

    fun cancel() {
        job?.cancel()
        job = null
        vel = 0f
        target = Float.NaN
    }

    fun drag(deltaItems: Float) {
        pos = wrap(pos + deltaItems)
    }

    /** نفس حلقة الفريمات في FeatureWheel: احتكاك ثم نابض نحو الهدف. */
    suspend fun animate(onTick: () -> Unit) {
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            val dt = if (last == 0L) 1f / 60f else min(1f / 30f, (now - last) / 1e9f)
            last = now
            var running = true
            if (target.isNaN()) {
                vel *= exp(-FRICTION * dt)
                pos += vel * dt
                if (abs(vel) < SETTLE_SPEED) target = rnd(pos + vel * 0.12f)
            } else {
                val c = 2f * SNAP_ZETA * sqrt(SNAP_K)
                var left = dt
                while (left > 0f) {
                    val h = min(0.004f, left)
                    vel += (SNAP_K * (target - pos) - c * vel) * h
                    pos += vel * h
                    left -= h
                }
                if (abs(target - pos) < 0.0015f && abs(vel) < 0.02f) {
                    pos = target
                    running = false
                }
            }
            val t = target
            val before = pos
            val wrapped = wrap(before)
            if (!t.isNaN()) target = t + (wrapped - before) // الهدف يتحرك مع اللفة
            pos = wrapped
            if (!running) {
                pos = wrap(rnd(pos))
                vel = 0f
                target = Float.NaN
            }
            onTick()
            if (!running) break
        }
    }
}

/**
 * @param labels النص الكبير لكل عنصر (مثل 50%)
 * @param subLabels نص صغير جنبه (مثل الأبعاد الناتجة)، فاضي = ما يظهر
 * @param activeIndex العنصر اللي يطابق القيم الحالية (يتلوّن بلون التطبيق)، أو null
 * @param onSettled تنادى لما العجلة تستقر على عنصر بعد لمس المستخدم (مو عند أول عرض)
 * @param resetKey لما يتغير (مثلاً صورة جديدة) ترجع العجلة لـ initialIndex
 */
@Composable
fun ScaleWheel(
    ui: UiCtx,
    labels: List<String>,
    subLabels: List<String>,
    activeIndex: Int?,
    enabled: Boolean,
    initialIndex: Int,
    resetKey: Any?,
    onSettled: (Int) -> Unit,
    modifier: Modifier = Modifier,
    cardHeight: Dp = 60.dp
) {
    val n = labels.size
    if (n == 0) return
    val st = remember(n) { WheelState(n, initialIndex.coerceIn(0, n - 1)) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val density = LocalDensity.current
    val d = density.density
    val currentOnSettled by rememberUpdatedState(onSettled)

    // الهندسة (px): نصف قطر الطبلة بحيث المسافة بين عنصرين متجاورين عند النص = GAP × ارتفاع العنصر
    val cardPx = with(density) { cardHeight.toPx() }
    val stepRad = STEP_DEG * DEG2RAD
    val radius = cardPx * GAP / sin(stepRad)
    val stepPx = radius * sin(stepRad)
    val wheelH = with(density) { (2f * radius * sin(VISIBLE_DEG * DEG2RAD) + cardPx).toDp() }

    val blurQ = remember(n) { FloatArray(n) { -1f } }
    val blurFx = remember(n) { arrayOfNulls<RenderEffect>(n) }
    val fadeBrush = remember {
        Brush.verticalGradient(
            0f to Color.Black,
            0.32f to Color.Transparent,
            0.68f to Color.Transparent,
            1f to Color.Black
        )
    }
    val centerNow by remember(st) { derivedStateOf { st.centerIndex() } }

    // أول عرض أو تغيّر الصورة: ترجع للنسبة الابتدائية (100%) بدون ما تنادي onSettled
    LaunchedEffect(resetKey) {
        st.cancel()
        st.pos = initialIndex.coerceIn(0, n - 1).toFloat()
        st.tickAt = st.centerIndex()
    }

    fun tick() {
        val at = st.centerIndex()
        if (at == st.tickAt) return
        st.tickAt = at
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
            else HapticFeedbackConstants.CLOCK_TICK
        )
    }

    fun launchPhysics() {
        st.job?.cancel()
        st.job = scope.launch {
            st.animate { tick() }
            currentOnSettled(st.centerIndex())
        }
    }

    fun snapTo(t: Float) {
        if (!ValueAnimator.areAnimatorsEnabled()) { // بدون انيميشن النظام: قفزة مباشرة
            st.pos = st.wrap(t)
            st.vel = 0f
            st.target = Float.NaN
            tick()
            currentOnSettled(st.centerIndex())
            return
        }
        st.target = t
        launchPhysics()
    }

    fun fling(v: Float) {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            snapTo(st.rnd(st.pos + v * 0.3f))
            return
        }
        st.target = Float.NaN
        st.vel = v.coerceIn(-40f, 40f)
        launchPhysics()
    }

    /** أي عنصر تحت ارتفاع معين من العجلة (عكس معادلة الطبلة). */
    fun indexAt(y: Float, h: Float): Int {
        val dy = y - h / 2f
        if (abs(dy) < cardPx / 2f) return st.centerIndex()
        val s = (dy / radius).coerceIn(-1f, 1f)
        val o = asin(s) / DEG2RAD / STEP_DEG
        return ((st.rnd(st.pos + o).toInt() % n) + n) % n
    }

    val accent = ui.accent

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(wheelH)
            .alpha(if (enabled) 1f else 0.45f)
            .pointerInput(enabled, n, stepPx) {
                if (!enabled) return@pointerInput
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    st.cancel()
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    val downY = down.position.y
                    val tapIdx = indexAt(downY, size.height.toFloat())
                    val tapOther = tapIdx != st.centerIndex()
                    var lastY = downY
                    var dragging = false
                    var released = false
                    while (!released) {
                        val event = awaitPointerEvent()
                        val ch = event.changes.firstOrNull { it.id == down.id }
                        if (ch == null) {
                            snapTo(st.rnd(st.pos))
                            return@awaitEachGesture
                        }
                        tracker.addPosition(ch.uptimeMillis, ch.position)
                        if (!ch.pressed) {
                            released = true
                            if (dragging) {
                                fling(-tracker.calculateVelocity().y / stepPx)
                            } else if (tapOther) {
                                // للنص بأقصر طريق (العجلة دائرية)
                                var o = tapIdx - st.pos
                                o -= n * floor(o / n + 0.5f)
                                snapTo(st.pos + o)
                            } else {
                                snapTo(st.rnd(st.pos))
                            }
                        } else {
                            val y = ch.position.y
                            if (!dragging && abs(y - downY) > slop) {
                                dragging = true
                                lastY = y
                            }
                            if (dragging) {
                                st.drag(-(y - lastY) / stepPx)
                                lastY = y
                                tick()
                                ch.consume() // الصفحة ما تتحرك والإصبع على العجلة
                            }
                        }
                    }
                }
            }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                // العدسة: إطار ناعم حول العنصر اللي بالنص، تحت العناصر
                val m = 1.5f * d
                val r = 19f * d
                val top = size.height / 2f - cardPx / 2f - 4f * d
                val bottom = size.height / 2f + cardPx / 2f + 4f * d
                val tl = Offset(m, top)
                val sz = Size(size.width - 2f * m, bottom - top)
                drawRoundRect(accent.copy(alpha = 16f / 255f), tl, sz, CornerRadius(r, r))
                drawRoundRect(
                    accent.copy(alpha = 89f / 255f), tl, sz, CornerRadius(r, r),
                    style = Stroke(width = max(1f, 1.2f * d))
                )
                drawContent()
                // فوق وتحت: العناصر تذوب لين تبين الخلفية الحقيقية
                drawRect(fadeBrush, blendMode = BlendMode.DstOut)
            }
    ) {
        for (i in 0 until n) {
            val dist = abs(i - centerNow).let { min(it, n - it) }
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .height(cardHeight)
                    .padding(horizontal = 4.dp)
                    .zIndex(-dist.toFloat()) // اللي بالنص فوق
                    .graphicsLayer {
                        var o = i - st.pos
                        o -= n * floor(o / n + 0.5f) // أقصر طريق (دائري)
                        val deg = o * STEP_DEG
                        if (abs(deg) > MAX_DEG) {
                            alpha = 0f
                            return@graphicsLayer
                        }
                        val a = deg * DEG2RAD
                        val cs = cos(a)
                        translationY = radius * sin(a)
                        rotationX = -deg * 0.92f
                        cameraDistance = 9000f * d
                        val k = 0.84f + 0.16f * cs
                        scaleX = k
                        scaleY = k
                        alpha = cs.coerceIn(0f, 1f).pow(1.6f)
                        if (Build.VERSION.SDK_INT >= 31) {
                            var q = (min(9f, abs(o) * 4.5f) * d).roundToInt().toFloat()
                            if (q < 1f) q = 0f
                            if (blurQ[i] != q) {
                                blurQ[i] = q
                                blurFx[i] = if (q == 0f) null else BlurEffect(q, q, TileMode.Decal)
                            }
                            renderEffect = blurFx[i]
                        }
                    }
            ) {
                WheelTile(ui, labels[i], subLabels.getOrElse(i) { "" }, activeIndex == i)
            }
        }
    }
}

@Composable
private fun WheelTile(ui: UiCtx, label: String, sub: String, active: Boolean) {
    val shape = RoundedCornerShape(18.dp)
    val glass = LocalGlass.current
    Row(
        modifier = Modifier
            .fillMaxSize()
            // Liquid Glass من Glasmio بنفس لون البطاقة
            .drawBackdrop(
                backdrop = ui.glassBg,
                shape = { shape },
                effects = {
                    vibrancy()
                    val bl = glass.blurDp.dp.toPx()
                    if (bl > 0.3f) blur(bl)
                    val ls = glass.lensScale
                    if (ls > 0.02f) lens(12.dp.toPx() * ls, 24.dp.toPx() * ls)
                },
                highlight = { Highlight(alpha = 0.8f) },
                shadow = null,
                onDrawSurface = {
                    drawRect(ui.cardBg.copy(alpha = (glass.surfaceAlpha * 2.1f).coerceIn(0.15f, 1f)))
                }
            )
            .border(1.5.dp, if (active) ui.accent else Color.Transparent, shape)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            color = if (active) ui.accent else ui.text,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.weight(1f))
        if (sub.isNotEmpty()) {
            Text(sub, color = ui.subText, fontSize = 13.sp)
        }
    }
}
