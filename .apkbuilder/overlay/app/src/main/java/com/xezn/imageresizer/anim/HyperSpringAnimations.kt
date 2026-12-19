package com.xezn.imageresizer.anim

/*
 * HyperSpringAnimations.kt — all HyperSpring page animations in one file (Jetpack Compose).
 * Ported from HyperSpring's Java sources, using the original curves, durations and AGSL shaders.
 *
 * What is inside
 *  - Motion helpers : ACCENT, SETTLE / EXPO_OUT / POWER4_OUT / WAVE easings, blurEffect()
 *  - Cascade + Reveal : staggered entrance of page elements (Motion.cascade / Motion.reveal)
 *  - SplitTitle      : big title that enters letter by letter
 *  - TabRevealHost   : tab change with the liquid-glass wave (TabReveal)
 *  - PushStack / PushController : open a sub-page (PushMorph), with Emerge and FadeIn for its elements
 *
 * Usage
 *  1) Tabs:
 *       TabRevealHost(selectedTab = tab, tabCenter = { i -> centerOfTabButton(i) }) { index, revealBase ->
 *           MyPage(index, revealBase)
 *       }
 *     Inside each page: val c = remember { Cascade(revealBase) }
 *       SplitTitle("Title", delayMs = remember { c.take() })
 *       Reveal(remember { c.take() }) { ...element... }
 *       (cards with rows: val d = remember { c.take(rows = n) }; Reveal(d){ rows: Reveal(d + 70 + j * 38, dy = 11.dp){} })
 *  2) Sub-pages:
 *       val push = remember { PushController(rememberCoroutineScope()) }   // create inside a composable
 *       PushStack(push, detail = { title -> MyDetail(title) }) { /* the tabs go here */ }
 *     A row opens it with  LocalPush.current?.open(title, rowBoundsInRoot)  and push.close() goes back.
 *     In the sub-page use Emerge(delayMs){...} for elements and FadeIn(delayMs){...} for rows inside cards.
 *
 * Needs Android 12+ for blur and Android 13+ for the glass shaders (older: circle + ring only).
 * Dependencies: compose ui, foundation, activity-compose (BackHandler).
 */

import android.graphics.RuntimeShader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import com.xezn.imageresizer.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.hypot
import kotlin.math.max
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import com.xezn.imageresizer.delay
import kotlinx.coroutines.launch

// =====================================================================
// Motion.kt
// =====================================================================
// Constants copied from HyperSpring's Motion.java / PushMorph.java / TabReveal.java

/** Accent color (Motion.ACCENT). */
val ACCENT = Color(0xFFFF5F45)

/** PathInterpolator(0.2, 0, 0, 1): "SETTLE" in PushMorph, "EASE" in Motion. */
val SETTLE = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** Motion.EXPO_OUT */
val EXPO_OUT = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** Motion.POWER4_OUT */
val POWER4_OUT = CubicBezierEasing(0.165f, 0.84f, 0.44f, 1f)

/** TabReveal.WAVE */
val WAVE = CubicBezierEasing(0.4f, 0.1f, 0.15f, 1f)

/** مدد انتقال التبويبات (قبل ضربها بسرعة الانيميشن): الموجة (الأساسي) والانزلاق الجانبي. تستعملها المعاينات بواجهة الإنيميشن. */
const val TAB_WAVE_MS = 900
const val TAB_SLIDE_MS = 520
val TAB_SLIDE_EASE = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** أسلوبا الانتقال الجديدان: المكعب ثلاثي الأبعاد (يدور باتجاه المؤشر) والعمق (تركيز وغبش ناعم). */
const val TAB_CUBE_MS = 640
val TAB_CUBE_EASE = CubicBezierEasing(0.45f, 0f, 0.15f, 1f)
const val TAB_DEPTH_MS = 600
val TAB_DEPTH_EASE = CubicBezierEasing(0.3f, 0f, 0.1f, 1f)

/** تراكب (الجديدة تنزلق فوق القديمة مع ارتداد خفيف) وسائل (حافة منتفخة تكشف الصفحة). */
const val TAB_STACK_MS = 620
val TAB_STACK_EASE = CubicBezierEasing(0.34f, 1.2f, 0.64f, 1f)
const val TAB_LIQUID_MS = 720
val TAB_LIQUID_EASE = CubicBezierEasing(0.55f, 0f, 0.15f, 1f)

/** المدة والمنحنى لكل أسلوب: 0 موجة، 1 انزلاق، 2 مكعب، 3 عمق، 4 تراكب، 5 سائل */
fun tabStyleMs(style: Int): Int = when (style) {
    1 -> TAB_SLIDE_MS; 2 -> TAB_CUBE_MS; 3 -> TAB_DEPTH_MS; 4 -> TAB_STACK_MS; 5 -> TAB_LIQUID_MS; else -> TAB_WAVE_MS
}
fun tabStyleEase(style: Int): CubicBezierEasing = when (style) {
    1 -> TAB_SLIDE_EASE; 2 -> TAB_CUBE_EASE; 3 -> TAB_DEPTH_EASE; 4 -> TAB_STACK_EASE; 5 -> TAB_LIQUID_EASE; else -> WAVE
}

/**
 * منطقة الصفحة الجديدة بأسلوب "سائل": الحافة الأمامية تتقدم من جهة الدخول وبنصها انتفاخ يكبر ويصغر (sin)،
 * فتبان كأنها قطرة سائل تكشف الصفحة. d = +1 تدخل من اليمين، -1 من اليسار. p = التقدم.
 */
fun liquidEdgePath(d: Float, p: Float, w: Float, h: Float): Path {
    val q = p.coerceIn(0f, 1f)
    val bulge = kotlin.math.sin(Math.PI * q).toFloat() * 0.16f * w
    val edge = w * (1f - q)
    fun fx(x: Float) = if (d > 0f) x else w - x
    return Path().apply {
        moveTo(fx(w + 1f), 0f)
        lineTo(fx(edge), 0f)
        quadraticBezierTo(fx(edge - 2f * bulge), h * 0.5f, fx(edge), h)
        lineTo(fx(w + 1f), h)
        close()
    }
}

private class LiquidClip(val d: Float, val p: Float, val outside: Boolean) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val liquid = liquidEdgePath(d, p, size.width, size.height)
        if (!outside) return Outline.Generic(liquid)
        // القديمة تظهر بس برا منطقة الجديدة، فما يبان لها طيف من خلال الأماكن الفاضية
        return Outline.Generic(Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addPath(liquid)
        })
    }
}

fun seg(t: Float, a: Float, b: Float): Float = ((t - a) / (b - a)).coerceIn(0f, 1f)

fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** Blur of a layer (Android 12+). Below half a pixel it is removed (same rule as PushMorph.blur). */
fun blurEffect(r: Float, mode: TileMode = TileMode.Decal): RenderEffect? =
    if (Build.VERSION.SDK_INT < 31 || r < 0.5f) null else BlurEffect(r, r, mode)

/**
 * Motion.cascade: each child appears a little after the previous one.
 * Cards with [rows] rows reveal their rows right behind them.
 */
class Cascade(private val base: Int) {
    private var d = base

    /** Delay (ms) at which the next element should start. */
    fun take(rows: Int = 0): Int {
        val mine = d
        d += minOf(rows, 8) * 30
        d += 55
        if (d - base > 700) d = base + 700   // on long pages it does not drag on
        return mine
    }
}

/** Motion.reveal: fade in while rising a little (760 ms, power4.out). */
@Composable
fun Reveal(
    delayMs: Int,
    modifier: Modifier = Modifier,
    dy: Dp = 22.dp,
    content: @Composable () -> Unit
) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMs.toLong())
        a.animateTo(1f, tween(760, easing = POWER4_OUT))
    }
    Box(
        modifier.graphicsLayer {
            alpha = a.value
            translationY = (1f - a.value) * dy.toPx()
        }
    ) { content() }
}

// =====================================================================
// SplitTitle.kt
// =====================================================================
private const val CHAR_MS = 820
private const val STAGGER_MS = 26

/**
 * Port of SplitTitle.java: a big title that enters letter by letter. Each line is a "window"
 * and the letters rise from under it, rotating a little, one after another.
 *
 * Arabic-safe: the letters are NOT measured one by one (that would draw every letter in its
 * isolated form and break the joining). The whole text is laid out once, and each letter is the
 * same full layout clipped to that letter's box, then moved / rotated. So the shaping stays right
 * and the finished title is identical to a normal Text.
 *
 * @param letterSpacing keep 0.sp for Arabic (a negative spacing breaks the joining)
 * @param textAlign Center for a centered title; Unspecified follows the layout direction (RTL = right)
 * @param charMs how long one letter takes to arrive; [staggerMs] is the gap between letters
 */
@Composable
fun SplitTitle(
    text: String,
    delayMs: Int,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 40.sp,
    color: Color = Color.White,
    letterSpacing: TextUnit = (-0.025f).em,
    textAlign: TextAlign = TextAlign.Unspecified,
    charMs: Int = CHAR_MS,
    staggerMs: Int = STAGGER_MS
) {
    val measurer = rememberTextMeasurer()
    val dir = LocalLayoutDirection.current
    val style = remember(fontSize, color, letterSpacing, textAlign) {
        TextStyle(
            color = color,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            letterSpacing = letterSpacing,
            textAlign = textAlign
        )
    }
    val total = charMs + staggerMs * text.length
    val t = remember { Animatable(-1f) }
    LaunchedEffect(text, total) {
        t.snapTo(-1f)
        delay(delayMs.toLong())
        t.snapTo(0f)
        t.animateTo(total.toFloat(), tween(total, easing = LinearEasing))
    }

    BoxWithConstraints(modifier) {
        val maxW = constraints.maxWidth
        val layout = remember(text, maxW, style, dir) {
            measurer.measure(
                text, style,
                constraints = Constraints(maxWidth = maxW),
                layoutDirection = dir
            )
        }
        val hDp = with(LocalDensity.current) { layout.size.height.toDp() }

        Canvas(Modifier.fillMaxWidth().height(hDp)) {
            val tt = t.value
            if (tt < 0f) return@Canvas                       // letters not out yet
            // The layout is only as wide as the text, so place it ourselves: centered, or at the
            // start edge (right side for RTL), like a normal Text would be.
            val offX = when {
                textAlign == TextAlign.Center -> (size.width - layout.size.width) / 2f
                dir == LayoutDirection.Rtl -> size.width - layout.size.width
                else -> 0f
            }
            if (tt >= total + staggerMs * layout.lineCount) {
                drawText(layout, topLeft = Offset(offX, 0f))  // all arrived: whole title at once
                return@Canvas
            }
            var k = 0                                         // letter number in the whole title
            for (li in 0 until layout.lineCount) {
                val top = layout.getLineTop(li)
                val lineH = layout.getLineBottom(li) - top
                val start = layout.getLineStart(li)
                val end = layout.getLineEnd(li)
                // The line's "window": what is below it is not seen (letters come out of there).
                clipRect(0f, top - lineH * 0.2f, size.width, top + lineH) {
                    for (i in start until end) {
                        val kk = k++
                        val ch = text[i]
                        if (ch == ' ' || ch == '\n') continue
                        val p = ((tt - kk * staggerMs) / charMs).coerceIn(0f, 1f)
                        if (p <= 0f) continue
                        val e = EXPO_OUT.transform(p)
                        val box = layout.getBoundingBox(i)
                        val dy = (1f - e) * lineH
                        withTransform({
                            translate(offX, dy)
                            rotate(14f * (1f - e), pivot = Offset(box.center.x, box.bottom))
                            clipRect(box.left, box.top, box.right, box.bottom)
                        }) {
                            drawText(layout, alpha = minOf(1f, p * 2.5f))
                        }
                    }
                }
                k++                                           // the gap between lines counts too
            }
        }
    }
}

// =====================================================================
// TabReveal.kt
// =====================================================================
/**
 * Port of HyperSpring's TabReveal.java: tab change with a liquid-glass wave.
 *
 * The new page is born as a circle from the tapped tab button and grows; its edge is like the
 * rim of thick glass (it bends the image and shines). Ahead of the wave the old page is pushed
 * outwards, like displaced water, and at the same time it sinks (shrinks, fades, blurs).
 *
 * The shaders below are the original AGSL sources (Android 13+); before that only the circle
 * and the ring of light are drawn.
 */

/** Glass rim of the new page (TabReveal.RIM_SHADER). */
private const val RIM_SHADER = """
uniform shader content;
uniform float2 center;
uniform float radius;
uniform float width;
uniform float amount;
half4 main(float2 p) {
  float2 d = p - center;
  float dist = length(d);
  float e = radius - dist;
  if (e < 0.0 || e > width) return content.eval(p);
  float2 n = d / max(dist, 1.0);
  float k = 1.0 - e / width;
  half4 c = content.eval(p - n * amount * k * k);
  float shine = 0.22 * k * k * k;
  c.rgb = min(c.rgb + half3(shine) * c.a, c.aaa);
  return c;
}
"""

/** Push of the old page just ahead of the wave (TabReveal.PUSH_SHADER). */
private const val PUSH_SHADER = """
uniform shader content;
uniform float2 center;
uniform float radius;
uniform float width;
uniform float amount;
half4 main(float2 p) {
  float2 d = p - center;
  float dist = length(d);
  float x = (dist - radius) / width;
  if (x < -1.0 || x > 5.0) return content.eval(p);
  float2 n = d / max(dist, 1.0);
  float push = amount * exp(-0.9 * max(x, 0.0));
  return content.eval(p - n * push);
}
"""

/**
 * Wave on the BACKGROUND (dots / grid / lines): one continuous lens at the wave front. Inside the
 * circle the rim bends the pattern like thick glass (same as RIM_SHADER); outside, just ahead of
 * the wave, the pattern is pushed outwards and calms down (same idea as PUSH_SHADER). The shift is
 * equal on both sides of the front, so there is no seam.
 */
private const val BG_WAVE_SHADER = """
uniform shader content;
uniform float2 center;
uniform float radius;
uniform float width;
uniform float reach;
uniform float amount;
half4 main(float2 p) {
  float2 d = p - center;
  float dist = max(length(d), 1.0);
  float e = radius - dist;
  float disp = 0.0;
  if (e >= 0.0) {
    if (e < width) {
      float k = 1.0 - e / width;
      disp = amount * k * k;
    }
  } else {
    float x = (-e) / reach;
    if (x < 5.0) disp = amount * exp(-0.9 * x);
  }
  if (disp <= 0.0) return content.eval(p);
  return content.eval(p - (d / dist) * disp);
}
"""

/** مستطيل (للانزلاق الجانبي): الصفحة القديمة تظهر بس بالجزء اللي ما غطّته الصفحة الجديدة. */
private class RectClip(val rect: Rect) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rectangle(rect)
}

private class CircleAt(val c: Offset, val r: Float) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(Path().apply { addOval(Rect(c, r)) })
}

/** Everything EXCEPT the circle: the old page is only visible outside the new page's circle. */
private class OutsideCircle(val c: Offset, val r: Float) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addOval(Rect(c, r))
        })
}

private fun shaderOrNull(src: String): RuntimeShader? =
    if (Build.VERSION.SDK_INT >= 33) runCatching { RuntimeShader(src) }.getOrNull() else null

/**
 * Shows page [selectedTab]. When it changes, the wave plays from [tabCenter] (the center of the
 * tapped tab button, in this host's coordinates).
 *
 * @param page content of a tab; [revealBase] is the delay (ms) at which its cascade should start
 */
@Composable
fun TabRevealHost(
    selectedTab: Int,
    tabCenter: (Int) -> Offset?,
    modifier: Modifier = Modifier,
    accent: Color = ACCENT,
    /**
     * The app background. It is drawn once, under the pages, and stays in place; but while the wave
     * runs (and [backgroundWave] is true) the wave bends / pushes it too, so the pattern ripples with
     * the UI instead of looking pasted on the screen.
     */
    background: (@Composable () -> Unit)? = null,
    backgroundWave: Boolean = true,
    /**
     * أسلوب الانتقال: 0 = موجة، 1 = انزلاق جانبي، 2 = مكعب ثلاثي الأبعاد، 3 = عمق (تركيز وغبش)، 4 = تراكب، 5 = سائل.
     * الأساليب 1 إلى 5 تتبع مؤشر الشريط السفلي: المؤشر يسار ← الصفحة تطلع من اليمين، المؤشر يمين ← من اليسار.
     */
    style: Int = 0,
    page: @Composable (index: Int, revealBase: Int) -> Unit
) {
    val rtlLayout = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
    var current by remember { mutableIntStateOf(selectedTab) }
    var old by remember { mutableStateOf<Int?>(null) }
    var switched by remember { mutableStateOf(false) }
    // أسلوب الانتقال الجاري حالياً (يتثبت لحظة بدايته، فتغيير الخيار بنص الانتقال ما يخربه) واتجاه الانزلاق
    var activeStyle by remember { mutableIntStateOf(0) }
    val activeSlide = activeStyle != 0   // أي أسلوب غير الموجة
    var slideDir by remember { mutableStateOf(1f) }
    var hostSize by remember { mutableStateOf(IntSize.Zero) }
    var center by remember { mutableStateOf(Offset.Zero) }
    val progress = remember { Animatable(0f) }
    val rim = remember { shaderOrNull(RIM_SHADER) }
    val push = remember { shaderOrNull(PUSH_SHADER) }
    val bgWave = remember { shaderOrNull(BG_WAVE_SHADER) }

    LaunchedEffect(selectedTab) {
        if (selectedTab == current) return@LaunchedEffect
        val c = tabCenter(selectedTab)
        val prevTab = current
        progress.snapTo(0f)
        switched = true
        if (hostSize == IntSize.Zero || (style == 0 && c == null)) {   // no animation: plain switch
            old = null
            current = selectedTab
            return@LaunchedEffect
        }
        activeStyle = style
        // الانزلاق يتبع مؤشر الشريط السفلي: المؤشر راح يسار ← الصفحة تطلع من اليمين (+1)،
        // المؤشر راح يمين ← الصفحة تطلع من اليسار (-1). نقارن مكان زر التبويب الجديد بمكان القديم على الشاشة،
        // فيشتغل صح مع العربي (RTL) والإنجليزي (LTR) بدون ما نعتمد على ترتيب الأرقام.
        val prevCenter = tabCenter(prevTab)
        slideDir = if (c != null && prevCenter != null && kotlin.math.abs(c.x - prevCenter.x) > 1f) {
            if (c.x < prevCenter.x) 1f else -1f
        } else {
            // احتياط لو مواقع الأزرار مو متوفرة: نستنتج الاتجاه من ترتيب التبويب واتجاه الواجهة
            val forward = selectedTab > prevTab
            if (forward == rtlLayout) 1f else -1f
        }
        center = c ?: Offset.Zero
        old = current                                      // an unfinished change ends right here
        current = selectedTab
        progress.animateTo(1f, tween(tabStyleMs(style), easing = tabStyleEase(style)))
        old = null
    }

    Box(modifier.onSizeChanged { hostSize = it }) {
        val animating = old != null
        if (background != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (!animating || activeSlide || !backgroundWave || Build.VERSION.SDK_INT < 33 || bgWave == null) {
                            renderEffect = null
                            return@graphicsLayer
                        }
                        val t = progress.value
                        val cx = center.x
                        val cy = center.y
                        val w = hostSize.width.toFloat().coerceAtLeast(1f)
                        val h = hostSize.height.toFloat().coerceAtLeast(1f)
                        val maxR = hypot(max(cx, w - cx), max(cy, h - cy)) + 40.dp.toPx()
                        val startR = 26.dp.toPx()
                        val r = startR + (maxR - startR) * t
                        // the front as it looks on screen (the new page is scaled 1.04 -> 1 around the center)
                        val front = r * (1.04f - 0.04f * t)
                        val force = 1f - t * t * t
                        bgWave.setFloatUniform("center", cx, cy)
                        bgWave.setFloatUniform("radius", front)
                        bgWave.setFloatUniform("width", 34.dp.toPx())
                        bgWave.setFloatUniform("reach", 40.dp.toPx())
                        bgWave.setFloatUniform("amount", 24.dp.toPx() * force)
                        renderEffect = android.graphics.RenderEffect
                            .createRuntimeShaderEffect(bgWave, "content")
                            .asComposeRenderEffect()
                    }
            ) { background() }
        }
        // New page last so it is drawn on top; keys keep each page's state when the order changes.
        for (idx in listOfNotNull(old, current)) {
            key(idx) {
                val isNew = idx == current
                // Outer layer (screen space, not scaled): the OLD page is clipped to the outside of the
                // new page's circle, so no ghost of it shows through the new page's empty areas.
                // It is a separate layer on purpose: the clip then applies after the blur/push effects below.
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (!animating) return@graphicsLayer
                            if (isNew) {
                                // أسلوب سائل: الصفحة الجديدة تظهر داخل الحافة السائلة بس
                                if (activeStyle == 5) {
                                    clip = true
                                    shape = LiquidClip(slideDir, progress.value, outside = false)
                                }
                                return@graphicsLayer
                            }
                            if (activeSlide) {
                                val sw = hostSize.width.toFloat().coerceAtLeast(1f)
                                val sh = hostSize.height.toFloat().coerceAtLeast(1f)
                                val st = progress.value
                                if (activeStyle == 1) {
                                    clip = true
                                    shape = if (slideDir > 0f) RectClip(Rect(0f, 0f, sw * (1f - st), sh))
                                    else RectClip(Rect(sw * st, 0f, sw, sh))
                                } else if (activeStyle == 4) {
                                    // تراكب: القديمة تظهر بس قدام الحافة الأمامية للجديدة
                                    val e = (1f - st).coerceIn(0f, 1f)
                                    clip = true
                                    shape = if (slideDir > 0f) RectClip(Rect(0f, 0f, sw * e, sh))
                                    else RectClip(Rect(sw * (1f - e), 0f, sw, sh))
                                } else if (activeStyle == 5) {
                                    clip = true
                                    shape = LiquidClip(slideDir, st, outside = true)
                                }
                                return@graphicsLayer
                            }
                            val t = progress.value
                            val cx = center.x
                            val cy = center.y
                            val w = hostSize.width.toFloat().coerceAtLeast(1f)
                            val h = hostSize.height.toFloat().coerceAtLeast(1f)
                            val maxR = hypot(max(cx, w - cx), max(cy, h - cy)) + 40.dp.toPx()
                            val startR = 26.dp.toPx()
                            val r = startR + (maxR - startR) * t
                            // same radius the new page has on screen (it is scaled by 1.04 -> 1), minus 1dp overlap
                            val hole = (r * (1.04f - 0.04f * t) - 1.dp.toPx()).coerceAtLeast(0f)
                            clip = true
                            shape = OutsideCircle(Offset(cx, cy), hole)
                        }
                ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (!animating) return@graphicsLayer
                            if (activeStyle == 4) {
                                // تراكب: الجديدة تنزلق فوق القديمة بارتداد خفيف وتكبر شوي، والقديمة تصغر وتتراجع وتتغبش
                                val sw = hostSize.width.toFloat().coerceAtLeast(1f)
                                val st = progress.value
                                val sc = st.coerceIn(0f, 1f)
                                val d = slideDir
                                if (isNew) {
                                    val k = 0.96f + 0.04f * st
                                    scaleX = k
                                    scaleY = k
                                    translationX = d * sw * (1f - st)
                                    clip = true
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape((40.dp.toPx() * (1f - sc)).coerceAtLeast(0f))
                                } else {
                                    val k = 1f - 0.12f * sc
                                    scaleX = k
                                    scaleY = k
                                    translationX = -d * sw * 0.18f * sc
                                    alpha = 1f - 0.45f * sc
                                    clip = true
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape(40.dp.toPx() * sc)
                                    val b = 6.dp.toPx() * sc
                                    if (Build.VERSION.SDK_INT >= 31 && b >= 0.5f) {
                                        renderEffect = android.graphics.RenderEffect.createBlurEffect(
                                            b, b, android.graphics.Shader.TileMode.CLAMP
                                        ).asComposeRenderEffect()
                                    }
                                }
                                return@graphicsLayer
                            }
                            if (activeStyle == 5) {
                                // سائل: القصّ يتم بالطبقة الخارجية، وهنا حركة المحتوى (بارالاكس ناعم)
                                val sw = hostSize.width.toFloat().coerceAtLeast(1f)
                                val st = progress.value.coerceIn(0f, 1f)
                                val d = slideDir
                                if (isNew) {
                                    translationX = d * sw * 0.18f * (1f - st)
                                } else {
                                    val k = 1f - 0.05f * st
                                    scaleX = k
                                    scaleY = k
                                    translationX = -d * sw * 0.12f * st
                                    alpha = 1f - 0.5f * st
                                    val b = 6.dp.toPx() * st
                                    if (Build.VERSION.SDK_INT >= 31 && b >= 0.5f) {
                                        renderEffect = android.graphics.RenderEffect.createBlurEffect(
                                            b, b, android.graphics.Shader.TileMode.CLAMP
                                        ).asComposeRenderEffect()
                                    }
                                }
                                return@graphicsLayer
                            }
                            if (activeStyle == 2) {
                                // مكعب ثلاثي الأبعاد: الصفحتان وجهان لمكعب يدور باتجاه المؤشر.
                                // الصفحة الجديدة تلتصق بحافة القديمة (الخط الفاصل) وتدور حوله.
                                val sw = hostSize.width.toFloat().coerceAtLeast(1f)
                                val st = progress.value
                                val d = slideDir
                                cameraDistance = 14f * density
                                if (isNew) {
                                    transformOrigin = TransformOrigin(if (d > 0f) 0f else 1f, 0.5f)
                                    translationX = d * sw * (1f - st)
                                    rotationY = d * 90f * (1f - st)
                                    alpha = 0.35f + 0.65f * st
                                } else {
                                    transformOrigin = TransformOrigin(if (d > 0f) 1f else 0f, 0.5f)
                                    translationX = -d * sw * st
                                    rotationY = -d * 90f * st
                                    alpha = 1f - 0.65f * st
                                }
                                return@graphicsLayer
                            }
                            if (activeStyle == 3) {
                                // عمق: القديمة تبتعد وتتغبش وتخفت داخل بطاقة بحواف مدورة،
                                // والجديدة تقرب من الأمام وتتوضح (تركيز) وتميل شوي من جهتها.
                                val sw = hostSize.width.toFloat().coerceAtLeast(1f)
                                val st = progress.value
                                val d = slideDir
                                if (isNew) {
                                    val k = 1.10f - 0.10f * st
                                    scaleX = k
                                    scaleY = k
                                    translationX = d * sw * 0.12f * (1f - st)
                                    alpha = seg(st, 0.08f, 0.75f)
                                    val b = 18.dp.toPx() * (1f - st)
                                    if (Build.VERSION.SDK_INT >= 31 && b >= 0.5f) {
                                        renderEffect = android.graphics.RenderEffect.createBlurEffect(
                                            b, b, android.graphics.Shader.TileMode.CLAMP
                                        ).asComposeRenderEffect()
                                    }
                                } else {
                                    val k = 1f - 0.10f * st
                                    scaleX = k
                                    scaleY = k
                                    translationX = -d * sw * 0.12f * st
                                    alpha = 1f - seg(st, 0f, 0.7f)
                                    clip = true
                                    shape = androidx.compose.foundation.shape.RoundedCornerShape((36.dp.toPx() * st).coerceAtLeast(0f))
                                    val b = 14.dp.toPx() * st
                                    if (Build.VERSION.SDK_INT >= 31 && b >= 0.5f) {
                                        renderEffect = android.graphics.RenderEffect.createBlurEffect(
                                            b, b, android.graphics.Shader.TileMode.CLAMP
                                        ).asComposeRenderEffect()
                                    }
                                }
                                return@graphicsLayer
                            }
                            if (activeSlide) {
                                val sw = hostSize.width.toFloat().coerceAtLeast(1f)
                                val st = progress.value
                                if (isNew) {
                                    // الصفحة الجديدة تدخل من جانبها لين تستقر
                                    translationX = slideDir * sw * (1f - st)
                                } else {
                                    // القديمة تنسحب بالاتجاه المعاكس أبطأ (بارالاكس) وتخفت وتتغبش شوي
                                    val k = 1f - 0.06f * st
                                    scaleX = k
                                    scaleY = k
                                    translationX = -slideDir * sw * 0.25f * st
                                    alpha = 1f - 0.6f * st
                                    val b = 8.dp.toPx() * st
                                    if (Build.VERSION.SDK_INT >= 31 && b >= 0.5f) {
                                        renderEffect = android.graphics.RenderEffect.createBlurEffect(
                                            b, b, android.graphics.Shader.TileMode.CLAMP
                                        ).asComposeRenderEffect()
                                    }
                                }
                                return@graphicsLayer
                            }
                            val t = progress.value
                            val cx = center.x
                            val cy = center.y
                            val w = hostSize.width.toFloat().coerceAtLeast(1f)
                            val h = hostSize.height.toFloat().coerceAtLeast(1f)
                            val maxR = hypot(max(cx, w - cx), max(cy, h - cy)) + 40.dp.toPx()
                            val startR = 26.dp.toPx()
                            val r = startR + (maxR - startR) * t
                            val force = 1f - t * t * t   // full for most of the way, calms at the end
                            transformOrigin = TransformOrigin(cx / w, cy / h)

                            if (isNew) {
                                // The new page only shows inside the circle.
                                val s = 1.04f - 0.04f * t           // it arrives a bit close
                                scaleX = s
                                scaleY = s
                                clip = true
                                shape = CircleAt(Offset(cx, cy), r)
                                if (Build.VERSION.SDK_INT >= 33 && rim != null) {
                                    rim.setFloatUniform("center", cx, cy)
                                    rim.setFloatUniform("width", 34.dp.toPx())
                                    rim.setFloatUniform("radius", r)
                                    rim.setFloatUniform("amount", 26.dp.toPx() * force)
                                    renderEffect = android.graphics.RenderEffect
                                        .createRuntimeShaderEffect(rim, "content")
                                        .asComposeRenderEffect()
                                }
                            } else {
                                val k = 1f - 0.08f * t
                                scaleX = k
                                scaleY = k
                                alpha = 1f - 0.55f * t
                                if (Build.VERSION.SDK_INT >= 31) {
                                    var e: android.graphics.RenderEffect? = null
                                    val b = 10.dp.toPx() * t
                                    if (b >= 0.5f) {
                                        e = android.graphics.RenderEffect.createBlurEffect(
                                            b, b, android.graphics.Shader.TileMode.CLAMP
                                        )
                                    }
                                    if (Build.VERSION.SDK_INT >= 33 && push != null) {
                                        // Wave radius in the old page's coordinates (which shrinks).
                                        push.setFloatUniform("center", cx, cy)
                                        push.setFloatUniform("width", 40.dp.toPx())
                                        push.setFloatUniform("radius", r / k)
                                        push.setFloatUniform("amount", 48.dp.toPx() * force)
                                        val pe = android.graphics.RenderEffect
                                            .createRuntimeShaderEffect(push, "content")
                                        // push first, then blur
                                        e = if (e == null) pe
                                        else android.graphics.RenderEffect.createChainEffect(e, pe)
                                    }
                                    renderEffect = e?.asComposeRenderEffect()
                                }
                            }
                        }
                ) {
                    page(idx, if (!switched) 200 else 90)
                }
                }
            }
        }

        // The ring of light on the wave front: a wide soft halo and a thin line on top.
        if (animating && !activeSlide) {
            Canvas(Modifier.fillMaxSize()) {
                val t = progress.value
                if (t >= 1f) return@Canvas
                val w = size.width
                val h = size.height
                val maxR = hypot(max(center.x, w - center.x), max(center.y, h - center.y)) + 40.dp.toPx()
                val startR = 26.dp.toPx()
                val r = startR + (maxR - startR) * t
                val fade = 1f - t
                rotate(180f * t, pivot = center) {
                    drawCircle(
                        accent.copy(alpha = 55f / 255f * fade), radius = r, center = center,
                        style = Stroke(16.dp.toPx())
                    )
                    drawCircle(
                        accent.copy(alpha = 200f / 255f * fade), radius = r, center = center,
                        style = Stroke(2.dp.toPx())
                    )
                }
            }
        }
    }
}

// =====================================================================
// PushMorph.kt
// =====================================================================
/**
 * Port of HyperSpring's PushMorph.java: opening a sub-page like the HyperOS setup wizard.
 *
 *  1. What was there dissolves in place: it blurs, shrinks a little and fades out.
 *  2. The tapped row grows until it fills the screen, as if it became the new page; if it is
 *     not known what was tapped, a circle of light is born instead.
 *  3. The elements of the new page come out of that point, small and blurry, and slide to their
 *     place while they sharpen, one after another.
 */

/** Card color (the row that grows). */
private val SURFACE = Color(0xFF22222B)

class PushRequest(val title: String, val from: Rect?)

class PushController(private val scope: CoroutineScope) {
    var request by mutableStateOf<PushRequest?>(null)
        private set

    /** 0..1: the page below dissolves (blur 22dp, scale 0.96, alpha 0). 380 ms SETTLE. */
    val under = Animatable(0f)

    /** 0..1: the growing row / circle of light. 640 ms EXPO_OUT (700 ms SETTLE for the circle). */
    val bloom = Animatable(0f)

    /** 0..1: the page slides out to the right when going back (pop). */
    val pop = Animatable(0f)
    private var closing = false

    fun open(title: String, from: Rect?) {
        if (request != null) return
        request = PushRequest(title, from)
        scope.launch {
            pop.snapTo(0f)
            under.snapTo(0f)
            under.animateTo(1f, tween(380, easing = SETTLE))
        }
        scope.launch {
            bloom.snapTo(0f)
            bloom.animateTo(
                1f,
                tween(if (from != null) 640 else 700, easing = if (from != null) EXPO_OUT else SETTLE)
            )
        }
    }

    /** Back: the page slides out (320 ms) while the one below comes back. */
    fun close() {
        if (request == null || closing) return
        closing = true
        scope.launch {
            launch { bloom.snapTo(1f) }                   // an unfinished opening is completed
            coroutineScope {
                launch { under.animateTo(0f, tween(320, easing = SETTLE)) }
                launch { pop.animateTo(1f, tween(320, easing = SETTLE)) }
            }
            request = null
            pop.snapTo(0f)
            closing = false
        }
    }
}

val LocalPush = staticCompositionLocalOf<PushController?> { null }

/** Where everything comes out of (the center of what was tapped), in root coordinates. */
val LocalPushOrigin = compositionLocalOf { Offset.Zero }

@Composable
fun PushStack(
    controller: PushController,
    modifier: Modifier = Modifier,
    detail: @Composable (title: String) -> Unit,
    under: @Composable () -> Unit
) {
    BackHandler(enabled = controller.request != null) { controller.close() }
    Box(modifier) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = controller.under.value
                    val k = 1f - 0.04f * t
                    scaleX = k
                    scaleY = k
                    alpha = 1f - t
                    renderEffect = blurEffect(22.dp.toPx() * t)
                }
        ) {
            CompositionLocalProvider(LocalPush provides controller) { under() }
        }
        controller.request?.let { r -> DetailLayer(r, controller) { detail(r.title) } }
    }
}

@Composable
private fun DetailLayer(r: PushRequest, c: PushController, content: @Composable () -> Unit) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val origin = r.from?.center ?: Offset(size.width / 2f, size.height * 0.45f)
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .graphicsLayer {
                alpha = if (c.pop.value > 0f) 1f else minOf(1f, c.under.value * 1.4f)
                translationX = c.pop.value * size.width
            }
            .background(Brush.verticalGradient(listOf(Color(0xFF14141B), Color(0xFF0B0B10))))
            .pointerInput(Unit) { detectTapGestures { } }     // covers what is below
    ) {
        CompositionLocalProvider(LocalPushOrigin provides origin) { content() }

        // The row that grows (Grow) or the circle of light (Bloom), over the new page.
        Canvas(Modifier.fillMaxSize()) {
            val t = c.bloom.value
            if (t >= 1f) return@Canvas
            val dp = density
            val from = r.from
            if (from != null) {
                val a = 1f - seg(t, 0.3f, 0.85f)
                if (a <= 0f) return@Canvas
                val left = lerpF(from.left, 0f, t)
                val top = lerpF(from.top, 0f, t)
                val right = lerpF(from.right, this.size.width, t)
                val bottom = lerpF(from.bottom, this.size.height, t)
                val rad = CornerRadius(lerpF(18f, 34f, t) * dp)   // like the screen corners
                drawRoundRect(
                    SURFACE.copy(alpha = 235f / 255f * a),
                    topLeft = Offset(left, top), size = Size(right - left, bottom - top), cornerRadius = rad
                )
                drawRoundRect(
                    ACCENT.copy(alpha = 140f / 255f * a),
                    topLeft = Offset(left, top), size = Size(right - left, bottom - top), cornerRadius = rad,
                    style = Stroke(maxOf(1f, dp))
                )
            } else {
                val ox = this.size.width / 2f
                val oy = this.size.height * 0.45f
                val rr = (24f + 190f * t) * dp
                val fade = 1f - t
                val core = ACCENT.copy(alpha = 70f / 255f * fade)
                drawCircle(
                    Brush.radialGradient(
                        0.2f to core, 1f to core.copy(alpha = 0f),
                        center = Offset(ox, oy), radius = rr
                    ),
                    radius = rr, center = Offset(ox, oy)
                )
                drawCircle(
                    Color.White.copy(alpha = 90f / 255f * fade * fade),
                    radius = rr * 0.82f, center = Offset(ox, oy), style = Stroke(1.5f * dp)
                )
            }
        }
    }
}

/**
 * An element comes out of the circle: from small, blurry and shifted towards it, to sharp in
 * its place (PushMorph.emerge: 680 ms SETTLE, scale 0.84, blur 16dp).
 */
@Composable
fun Emerge(
    delayMs: Int,
    modifier: Modifier = Modifier,
    sharpen: Boolean = true,
    content: @Composable () -> Unit
) {
    val origin = LocalPushOrigin.current
    val a = remember { Animatable(0f) }
    var center by remember { mutableStateOf(Offset.Unspecified) }
    LaunchedEffect(Unit) {
        delay(delayMs.toLong())
        a.animateTo(1f, tween(680, easing = SETTLE))
    }
    Box(
        modifier
            .onGloballyPositioned { if (center == Offset.Unspecified) center = it.boundsInRoot().center }
            .graphicsLayer {
                val t = a.value
                val c = if (center == Offset.Unspecified) origin else center
                val maxDy = 180.dp.toPx()
                val dx = (origin.x - c.x) * 0.25f
                val dy = ((origin.y - c.y) * 0.45f).coerceIn(-maxDy, maxDy)
                alpha = minOf(1f, t * 1.8f)
                translationX = dx * (1f - t)
                translationY = dy * (1f - t)
                val s = 0.84f + 0.16f * t
                scaleX = s
                scaleY = s
                renderEffect = if (sharpen) blurEffect(16.dp.toPx() * (1f - t)) else null
            }
    ) { content() }
}

/** A row inside a card: it appears sharpening, without moving (the card already moves). */
@Composable
fun FadeIn(delayMs: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(delayMs.toLong())
        a.animateTo(1f, tween(520, easing = SETTLE))
    }
    Box(
        modifier.graphicsLayer {
            alpha = a.value
            renderEffect = blurEffect(10.dp.toPx() * (1f - a.value))
        }
    ) { content() }
}
