@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.xezn.imageresizer

import io.github.neoruaa.glasmio.icons.SfIcon
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.graphics.Typeface
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.acos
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
 * واجهة "تواصل" بتصميم KV Freight (index.html) محوّلة لـ Compose، نسخة الموبايل (portrait):
 *  1) هيرو أبيض: كرة أرضية منقطة تدور + عنوان يدخل بتأثير glitch + زرّين (تيليجرام وتيك توك)
 *  2) قسم الأرقام: صورة تنكشف من تحت + نص + أرقام تعدّ
 *  3) مشهد الخدمات: الشاحنة ترفع الحاوية مع السحب (إطارات WebP جاهزة بدل فيديو، فما في أي لاق)، وبعدها شريط البطاقات يمر أفقياً
 *
 * كل النصوص اللي تظهر بالصفحة مجمّعة في الكائن KvCopy تحت، عدّلها من هناك.
 * الحسابين: تيليجرام @xezn9 وتيك توك @xezn99 (الأزرار بالهيرو وروابط القسم الثاني وزرّي آخر المشهد).
 *
 * الملفات المطلوبة (موجودة بالمشروع):
 *  - إطارات الفيديو f001..f238.webp (1280x720، 60 إطار بالثانية): تنزل من GitHub أول ما يفتح التطبيق (شوف KvFrames.kt)
 *  - assets/kv/landdots.txt     (نقاط اليابسة للكرة)
 *  - res/drawable-nodpi/kv_port.webp, kv_poster.webp
 *  - res/font/kv_anton.ttf, kv_archivo.ttf, kv_mono.ttf
 */

object KvCopy {
    const val TELEGRAM_URL = "https://t.me/xezn9"
    const val TIKTOK_URL = "https://www.tiktok.com/@xezn99"
    const val TELEGRAM_HANDLE = "@xezn9"
    const val TIKTOK_HANDLE = "@xezn99"

    const val NAV_ABOUT = "About"
    const val NAV_SERVICES = "Services"
    const val OVER = "One network"
    val HEADLINE = listOf("Every leg", "of the", "route")
    const val LEDE = "Air, ocean, road and customs brokerage, run as one network under one accountable team."
    const val BTN_TELEGRAM = "Telegram"
    const val BTN_TIKTOK = "TikTok"

    val BIG = listOf("We move", "freight.", "We own", "the outcome.")
    const val INTRO_1 = "With every service under one roof, your supply chain moves the way your business demands."
    const val INTRO_2 = "From ocean to air, road to rail, we bring together global reach, local expertise and technology-driven solutions to keep your cargo moving."

    // الأرقام: (القيمة، نوع التنسيق k/p/i، النص الثابت لو ما في عدّ، العنوان)
    class Stat(val to: Float?, val fmt: Char, val fixed: String, val caption: String)
    val STATS = listOf(
        Stat(2500f, 'k', "", "Shipments per month"),
        Stat(98.2f, 'p', "", "On-time delivery rate"),
        Stat(8f, 'i', "", "Years in operation"),
        Stat(60f, 'i', "", "Countries on our network"),
        Stat(null, 'i', "24/7", "Live shipment tracking")
    )

    val SERVICES_TITLE = listOf("Everything your", "freight needs.", "Under one group.")
    val SERVICES_P1 = "From air to sea, from customs clearance to the last mile, we bring decades of practice to every freight discipline."
    val SERVICES_P2 = "One integrated network means one partner, one point of contact and full visibility from origin to destination."
    const val GIANT = "Our services"

    class Card(val symbol: String, val l1: String, val l2: String, val body: String)
    val CARDS = listOf(
        Card("airplane", "Air", "freight",
            "Express, priority and deferred options across global lanes, booked and tracked end to end."),
        Card("ferry", "Ocean", "freight",
            "FCL and LCL sailings on every major trade lane, with carrier choice based on cost and transit time."),
        Card("doc.text", "Customs", "brokerage",
            "Licensed in-house brokers for classification, duties and inspections, so goods clear first time."),
        Card("shippingbox", "Warehousing", "and 3PL",
            "Bonded and general storage, pick and pack, and distribution that plugs straight into transport."),
        Card("cube.transparent", "Project", "cargo",
            "Oversized and heavy-lift moves, engineered, permitted and escorted from factory to foundation.")
    )
}

/* ---------------- ألوان وخطوط ---------------- */
/**
 * ألوان الصفحة حسب وضع التطبيق (الداكن/الفاتح). الفاتح = التصميم الأصلي كما هو،
 * والداكن = نفس التصميم بخلفية داكنة ونصوص فاتحة.
 */
/** خلفية صفحة التواصل بالنسخة الداكنة (تُستخدم أيضاً لخلفية الورقة السفلية) */
val KvDarkPaper = Color(0xFF242428)

@Stable
private class KvPal(val dark: Boolean) {
    /** خلفية الصفحة */
    val paper: Color = if (dark) KvDarkPaper else Color.White
    val ink: Color = if (dark) Color(0xFFF2F2F4) else Color(0xFF111111)
    val lede: Color = if (dark) Color(0xFFA9ADB8) else Color(0xFF5D6270)
    val grey: Color = if (dark) Color(0xFF8E929D) else Color(0xFF6B6F78)
    val hair: Color = if (dark) Color(0xFF34363D) else Color(0xFFD9DBE0)
    /** الكتلة السودا اللي تطلع تحت الشاحنة (نفس لون أرضية الإطارات) */
    val ground: Color = Color(0xFF111111)
    /** لون نقاط اليابسة وأسماء المدن على الكرة */
    val dot: Int = if (dark) android.graphics.Color.rgb(236, 239, 246) else android.graphics.Color.rgb(17, 17, 17)
}
private val LocalPal = compositionLocalOf { KvPal(false) }

/**
 * مصفوفة تشيل الخلفية البيضا من إطار الفيديو (تحوّلها لشفاف) وتخلي ألوان العربة والشاحنة والحاويات
 * على أصلها بدون أي قلب ألوان. الخلفية الداكنة تبان من تحتها.
 * الشفافية: بكسل أفتح من 252 (بالإضاءة) = شفاف تماماً، وأغمق من 232 = ظاهر تماماً.
 */
private fun keyOutWhiteMatrix(): FloatArray {
    val k = 255f / 20f
    return floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        -k * .30f, -k * .59f, -k * .11f, 0f, k * 252f
    )
}
/** نسبة ارتفاع الإطار اللي تبدأ عندها الأرضية السودا بأول إطار (للبوستر) */
private const val POSTER_GROUND = .829f
/** اللون الأساسي للواجهة (الأزرق سابقاً): يجي من إعداد "لون الأزرار" بالتطبيق */
private val LocalAccent = compositionLocalOf { Color(0xFF2F63FF) }
/** درجة فاتحة من اللون (w = نسبة الأبيض) تُستخدم للهالة والكرة والأفق */
private fun tint(c: Color, w: Float, base: Color = Color.White): Color = androidx.compose.ui.graphics.lerp(c, base, w)

private val ANTON = FontFamily(Font(R.font.kv_anton))
private val ARCHIVO = FontFamily(
    Font(R.font.kv_archivo, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.kv_archivo, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500))),
    Font(R.font.kv_archivo, FontWeight.Bold, variationSettings = FontVariation.Settings(FontVariation.weight(700)))
)
private val MONO = FontFamily(
    Font(R.font.kv_mono, FontWeight.Normal, variationSettings = FontVariation.Settings(FontVariation.weight(400))),
    Font(R.font.kv_mono, FontWeight.Medium, variationSettings = FontVariation.Settings(FontVariation.weight(500)))
)

private fun rgba(r: Int, g: Int, b: Int, a: Float) = Color(r / 255f, g / 255f, b / 255f, a)
private fun clamp01(v: Float) = if (v < 0f) 0f else if (v > 1f) 1f else v
private fun mixf(a: Float, b: Float, k: Float) = a + (b - a) * k
private fun eqd(x: Float) = if (x < .5f) 2f * x * x else 1f - (-2f * x + 2f).pow(2) / 2f

private val EaseUp = CubicBezierEasing(.2f, .7f, .2f, 1f)
private val EaseWipe = CubicBezierEasing(.7f, 0f, .2f, 1f)
private val Ease3 = Easing { x -> 1f - (1f - x).pow(3) }

private const val FRAMES = 238
private const val FPS = 60f
private const val VIDEO_DUR = 3.9666667f
private const val A_SCROLL = 2.4f      // طول مشهد الفيديو بعدد الشاشات
/** سرعة التشغيل التلقائي للحركة: 1 = سرعة الفيديو الأصلية (~4 ثواني)، 0.7 أبطأ، 1.5 أسرع */
private const val AUTO_SPEED = 1f
/** أول ما السحب يدخل المشهد بهالمقدار (من 0 إلى 1) تبدأ الحركة تكمل لحالها */
private const val AUTO_TRIGGER = .004f
private const val R2D = (PI / 180.0).toFloat()

/* ---------------- حالة مشتركة ---------------- */
@Stable
private class Env(val scroll: ScrollState, val d: Float, val vwDp: Float, val vhDp: Float) {
    val vwPx = vwDp * d
    val vhPx = vhDp * d
    var rootTop by mutableFloatStateOf(0f)
    var wrapH by mutableFloatStateOf(vhPx * 1.65f)   // ارتفاع غلاف الهيرو
    var trackTop by mutableFloatStateOf(1e9f)
    var trackH by mutableFloatStateOf(0f)
}

private fun Env.heroE(): Float = (wrapH - scroll.value) / vhPx - .47f

@Stable
private class KvClock {
    var t by mutableFloatStateOf(0f)          // ثواني (للكرة)
    var frame by mutableIntStateOf(0)         // رقم إطار الفيديو الحالي
    var settled by mutableStateOf(false)
    var speed by mutableIntStateOf(0)
    /** 0 = السحب بيد المستخدم، 1 = الحركة تكمل للأمام تلقائياً، -1 = ترجع للخلف تلقائياً */
    var auto = 0
    /** اتجاه يريده المستخدم بسحبه أثناء التشغيل التلقائي (يعكس الحركة إذا غير الاتجاه الحالي) */
    var want = 0
    var pull = 0
    var pullAcc = 0f
}

/* ---------------- تحريك بالوقت ---------------- */
@Composable
private fun rememberTimed(delayMs: Long, durMs: Int, easing: Easing = LinearEasing, go: Boolean = true): State<Float> {
    val a = remember { Animatable(0f) }
    LaunchedEffect(go) {
        if (go) {
            delay(delayMs)
            a.animateTo(1f, tween(durMs, easing = easing))
        }
    }
    return a.asState()
}

private fun Modifier.fadeUp(p: State<Float>, dy: Float): Modifier = graphicsLayer {
    val v = p.value
    alpha = v
    translationY = (1f - v) * dy * density
}

/* الـ glitch: نفس الـ keyframes حق السكربت (steps(14)) */
private val GL_OFF = floatArrayOf(0f, .3f, .55f, .78f, 1f)
private fun kf(p: Float, v: FloatArray): Float {
    for (i in 0 until 4) {
        if (p <= GL_OFF[i + 1]) {
            val k = (p - GL_OFF[i]) / (GL_OFF[i + 1] - GL_OFF[i])
            return v[i] + (v[i + 1] - v[i]) * k
        }
    }
    return v[4]
}
private val GL_OP = floatArrayOf(0f, 1f, .8f, 1f, 1f)
private val GL_CLIP = floatArrayOf(1f, .38f, 0f, 0f, 0f)
private val GL_TX = floatArrayOf(-.05f, .035f, -.018f, .008f, 0f)
private val GL_SH = floatArrayOf(-.12f, .09f, -.045f, .015f, 0f)
private val GL_SA = floatArrayOf(.8f, .65f, .55f, .35f, 0f)

@Composable
private fun spx(v: Float): TextUnit = with(LocalDensity.current) { v.dp.toSp() }

@Composable
private fun GlitchText(text: String, style: TextStyle, p: State<Float>, modifier: Modifier = Modifier) {
    val cob = LocalAccent.current
    val pq by remember(p) { derivedStateOf { floor(clamp01(p.value) * 14f) / 14f } }
    val fsPx = with(LocalDensity.current) { style.fontSize.toPx() }
    val q = pq
    val shadow = if (q >= 1f) null else Shadow(
        color = cob.copy(alpha = kf(q, GL_SA)),
        offset = Offset(kf(q, GL_SH) * fsPx, 0f),
        blurRadius = 0f
    )
    BasicText(
        text,
        style = style.copy(shadow = shadow),
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .graphicsLayer {
                alpha = kf(q, GL_OP)
                translationX = kf(q, GL_TX) * fsPx
            }
            .drawWithContent {
                val hide = kf(q, GL_CLIP)
                clipRect(right = size.width * (1f - hide)) { this@drawWithContent.drawContent() }
            }
    )
}

/* ---------------- مراقب الظهور (IntersectionObserver) ---------------- */
private class Seen(val modifier: Modifier, val seen: State<Boolean>)

@Composable
private fun rememberSeen(env: Env, frac: Float = .85f): Seen {
    val holder = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val tick = remember { mutableIntStateOf(0) }
    val seen = remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        snapshotFlow {
            env.scroll.value
            tick.intValue
            val c = holder[0]
            if (c != null && c.isAttached) c.positionInRoot().y - env.rootTop else Float.MAX_VALUE
        }.first { it < env.vhPx * frac }
        seen.value = true
    }
    val mod = remember {
        Modifier.onGloballyPositioned {
            holder[0] = it
            tick.intValue++
        }
    }
    return Seen(mod, seen)
}

/* ---------------- الشاشة ---------------- */
@Composable
fun KvContact(revealBase: Int, accent: Color, dark: Boolean = false, onOpen: (String) -> Unit) {
    val density = LocalDensity.current
    val ctx = LocalContext.current
    val pal = remember(dark) { KvPal(dark) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, LocalAccent provides accent, LocalPal provides pal) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(pal.paper)
        ) {
            val d = density.density
            val vwDp = maxWidth.value
            val vhDp = maxHeight.value
            val scroll = rememberScrollState()
            val env = remember(vwDp, vhDp, d, scroll) { Env(scroll, d, vwDp, vhDp) }
            val clock = remember { KvClock() }
            val frames = remember(dark) { FrameCache(ctx.applicationContext, dark && KV_KEY_STAGE) }
            // أثناء التشغيل التلقائي: السحب لنفس الاتجاه ما يغير شي، والسحب للاتجاه المعاكس يعكس الحركة
            val autoBlock = remember(clock) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (clock.auto == 0) return Offset.Zero
                        // سحب باتجاه معاكس لحركة العربة => تنعكس الحركة وتتبع اتجاه سحبك
                        val dir = if (available.y < 0f) 1 else if (available.y > 0f) -1 else 0
                        if (dir != 0) {
                            if (dir != clock.pull) { clock.pull = dir; clock.pullAcc = 0f }
                            clock.pullAcc += kotlin.math.abs(available.y)
                            if (dir != clock.auto && clock.pullAcc > 14f * d) {
                                clock.want = dir
                                clock.pullAcc = 0f
                            }
                        }
                        return Offset(0f, available.y)
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity =
                        if (clock.auto != 0) Velocity(0f, available.y) else Velocity.Zero
                }
            }
            val scope = rememberCoroutineScope()
            val statusTopDp = WindowInsets.statusBarsIgnoringVisibility.getTop(density) / d
            val navBottomDp = WindowInsets.navigationBars.getBottom(density) / d

            // ارتفاع غلاف الهيرو: max(1.65 vh، ارتفاع الهيرو + .12 vh)
            var heroPx by remember { mutableFloatStateOf(0f) }
            LaunchedEffect(heroPx, env) { env.wrapH = max(1.65f * env.vhPx, heroPx + .12f * env.vhPx) }

            // ساعة الإطارات: الوقت للكرة، تنعيم الفيديو، السرعة + التشغيل التلقائي للمشهد
            LaunchedEffect(env) {
                var last = 0L
                var cur = 0f
                var prog = 0f
                var ramp = 0f
                var lastY = env.scroll.value.toFloat()
                var speed = 0f
                val maxT = VIDEO_DUR - 1f / 120f
                while (true) {
                    withFrameNanos { now ->
                        val dt = if (last == 0L) 0.016f else ((now - last) / 1_000_000_000f).coerceIn(0.001f, .05f)
                        last = now
                        clock.t += dt
                        val zone = A_SCROLL * env.vhPx
                        var y = env.scroll.value.toFloat()
                        var q = clamp01((y - env.trackTop) / zone)

                        // أول ما المستخدم يدخل مشهد العربة (نازل أو طالع) نبدأ التشغيل التلقائي
                        if (clock.auto == 0 && env.trackTop < 1e8f) {
                            val dy = y - lastY
                            if (q > AUTO_TRIGGER && q < 1f - AUTO_TRIGGER) {
                                if (dy > .5f) { clock.auto = 1; prog = q; ramp = 0f }
                                else if (dy < -.5f) { clock.auto = -1; prog = q; ramp = 0f }
                            }
                        }

                        if (clock.auto != 0 && clock.want != 0) {
                            if (clock.want != clock.auto) { clock.auto = clock.want; ramp = 0f }
                            clock.want = 0
                        }

                        if (clock.auto != 0) {
                            // الحركة تمشي لحالها بسرعة ثابتة (مع بداية ناعمة) والاسكرول يتبعها
                            ramp = min(1f, ramp + dt / .3f)
                            val sm = ramp * ramp * (3f - 2f * ramp)
                            prog += clock.auto * dt * AUTO_SPEED * (.25f + .75f * sm) / VIDEO_DUR
                            val done = (clock.auto > 0 && prog >= 1f) || (clock.auto < 0 && prog <= 0f)
                            prog = clamp01(prog)
                            env.scroll.dispatchRawDelta(env.trackTop + prog * zone - env.scroll.value)
                            cur = prog * maxT
                            q = prog
                            if (done) clock.auto = 0
                        } else {
                            val target = q * maxT
                            val k = 1f - (1f - .2f).pow(dt * 60f)
                            cur += (target - cur) * k
                        }

                        val idx = (cur * FPS + .5f).toInt().coerceIn(0, FRAMES - 1)
                        if (idx != clock.frame) clock.frame = idx
                        val st = q >= .94f
                        if (st != clock.settled) clock.settled = st
                        y = env.scroll.value.toFloat()
                        val inst = kotlin.math.abs(y - lastY) / env.d / dt / 32f
                        speed += (inst - speed) * .1f
                        lastY = y
                        val sv = min(99, speed.roundToInt())
                        if (sv != clock.speed) clock.speed = sv
                    }
                }
            }
            // تأكد أن تنزيل الإطارات شغال (لو خلص من قبل ما يسوي شي)
            LaunchedEffect(Unit) { KvFrames.start(ctx) }
            val framesReady = KvFrames.ready
            // تحميل الإطارات حول الإطار الحالي (بعد ما تنزل الصور)
            LaunchedEffect(frames, framesReady) {
                if (!framesReady) return@LaunchedEffect
                var lastIdx = 0
                snapshotFlow { clock.frame }.collectLatest { idx ->
                    val dir = if (idx >= lastIdx) 1 else -1
                    lastIdx = idx
                    frames.fill(idx, dir)
                }
            }

            Box(
                Modifier
                    .fillMaxSize()
                    .nestedScroll(autoBlock)
                    .onGloballyPositioned { env.rootTop = it.positionInRoot().y }
            ) {
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    Box(Modifier.fillMaxWidth().height(with(density) { env.wrapH.toDp() })) {
                        KvHero(
                            env = env, clock = clock, revealBase = revealBase, statusTopDp = statusTopDp,
                            onHeight = { heroPx = it.toFloat() },
                            onAbout = { scope.launch { scroll.animateScrollTo(env.wrapH.roundToInt(), tween(900, easing = EaseWipe)) } },
                            onServices = { scope.launch { scroll.animateScrollTo(env.trackTop.roundToInt(), tween(1200, easing = EaseWipe)) } },
                            onOpen = onOpen
                        )
                    }
                    KvStats(env = env, onOpen = onOpen)
                    KvTrack(
                        env = env, clock = clock, frames = frames, statusTopDp = statusTopDp,
                        navBottomDp = navBottomDp, onOpen = onOpen
                    )
                }
                // الأفق الأزرق الأبيض اللي ينزل مع الاسكرول (فوق الهيرو بس)
                KvGlow(env)
            }
            // شاشة "جاري تحميل الصفحة" طول ما الصور لسه تنزل
            val loadA by animateFloatAsState(if (framesReady) 0f else 1f, tween(500), label = "kvload")
            if (loadA > .001f) {
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = loadA }) { KvLoading() }
            }
        }
    }
}

/* ---------------- الهيرو ---------------- */
@Composable
private fun KvHero(
    env: Env, clock: KvClock, revealBase: Int, statusTopDp: Float,
    onHeight: (Int) -> Unit, onAbout: () -> Unit, onServices: () -> Unit, onOpen: (String) -> Unit
) {
    val cob = LocalAccent.current
    val pal = LocalPal.current
    val base = revealBase.toLong()
    val vwDp = env.vwDp
    val vhDp = env.vhDp
    val logoP = rememberTimed(base, 700, EaseUp)
    val nav0 = rememberTimed(base + 70, 700, EaseUp)
    val nav1 = rememberTimed(base + 140, 700, EaseUp)
    val overP = rememberTimed(base + 150, 700, EaseUp)
    val l0 = rememberTimed(base + 260, 900)
    val l1 = rememberTimed(base + 390, 900)
    val l2 = rememberTimed(base + 520, 900)
    val ledeP = rememberTimed(base + 900, 800, EaseUp)
    val btnsP = rememberTimed(base + 1040, 800, EaseUp)
    val lines = listOf(l0, l1, l2)

    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = vhDp.dp)
            .onSizeChanged { onHeight(it.height) }
    ) {
        Box(Modifier.fillMaxWidth()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 22.dp, end = 22.dp, top = (22f + statusTopDp).dp)
            ) {
                KvLogo(
                    Modifier
                        .width(58.dp)
                        .graphicsLayer {
                            val nk = clamp01((.85f - env.heroE()) / .4f)
                            alpha = logoP.value * (1f - nk)
                            translationY = (1f - logoP.value) * 8f * density
                        }
                )
                // العنوان والنص والأزرار
                val copyTop = (vhDp * .09f).coerceIn(44f, 96f)
                Column(
                    Modifier
                        .padding(top = copyTop.dp)
                        .graphicsLayer {
                            val k = clamp01((.95f - env.heroE()) / .42f)
                            alpha = 1f - k
                            translationY = -5f * k * env.vhPx / 100f
                        }
                ) {
                    BasicText(
                        KvCopy.OVER.uppercase(),
                        style = TextStyle(
                            fontFamily = ARCHIVO, fontWeight = FontWeight.Bold, fontSize = spx(14f),
                            lineHeight = spx(14f), letterSpacing = (-.005f).em, color = cob
                        ),
                        modifier = Modifier.fadeUp(overP, 10f)
                    )
                    val hs = min(.23f * vwDp, 150f)
                    val hStyle = TextStyle(
                        fontFamily = ANTON, fontSize = spx(hs), lineHeight = spx(hs * .953f),
                        letterSpacing = (-.004f).em, color = pal.ink
                    )
                    Column(Modifier.padding(top = 12.dp)) {
                        KvCopy.HEADLINE.forEachIndexed { i, line ->
                            Box(
                                Modifier
                                    .graphicsLayer {
                                        val k = clamp01((.95f - env.heroE()) / .42f)
                                        if (k > 0f && k < 1f) {
                                            val j = (((floor(k * 16f).toInt() * 9301 + 49297) % 233280) / 233280f) - .5f
                                            translationX = j * .09f * (if (i % 2 == 1) -1f else 1f) * hs * density
                                        }
                                    }
                                    .drawWithContent {
                                        val k = clamp01((.95f - env.heroE()) / .42f)
                                        if (k <= 0f) drawContent()
                                        else clipRect(right = size.width * (1f - k * k)) { this@drawWithContent.drawContent() }
                                    }
                            ) {
                                GlitchText(line.uppercase(), hStyle, lines[i])
                            }
                        }
                    }
                    BasicText(
                        KvCopy.LEDE,
                        style = TextStyle(
                            fontFamily = ARCHIVO, fontSize = spx(15f), lineHeight = spx(15f * 1.45f), color = pal.lede
                        ),
                        modifier = Modifier
                            .padding(top = 20.dp)
                            .widthIn(max = 420.dp)
                            .fadeUp(ledeP, 14f)
                    )
                    Row(
                        Modifier
                            .padding(top = 20.dp)
                            .fadeUp(btnsP, 14f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        KvPill(KvCopy.BTN_TELEGRAM, true) { onOpen(KvCopy.TELEGRAM_URL) }
                        KvPill(KvCopy.BTN_TIKTOK, false) { onOpen(KvCopy.TIKTOK_URL) }
                    }
                }
            }
            // القائمة اليمين فوق: About / Services
            Column(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 22.dp, top = (20f + statusTopDp).dp)
                    .graphicsLayer {
                        val nk = clamp01((.85f - env.heroE()) / .4f)
                        alpha = 1f - nk
                    },
                horizontalAlignment = Alignment.End
            ) {
                val navStyle = TextStyle(
                    fontFamily = MONO, fontSize = spx(12f), lineHeight = spx(12f),
                    letterSpacing = .09f.em, color = pal.ink
                )
                BasicText(
                    KvCopy.NAV_ABOUT.uppercase(), style = navStyle,
                    modifier = Modifier.fadeUp(nav0, 8f).clickable { onAbout() }.padding(vertical = 4.dp)
                )
                BasicText(
                    KvCopy.NAV_SERVICES.uppercase(), style = navStyle,
                    modifier = Modifier.fadeUp(nav1, 8f).clickable { onServices() }.padding(vertical = 4.dp)
                )
            }
        }
        // الكرة الأرضية (ارتفاعها 98vw ويتلاشى طرفها السفلي)
        KvGlobe(env, clock, base)
    }
}

@Composable
private fun KvPill(text: String, filled: Boolean, onClick: () -> Unit) {
    val cob = LocalAccent.current
    Box(
        Modifier
            .height(40.dp)
            .clip40(filled, cob)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text.uppercase(),
            style = TextStyle(
                fontFamily = MONO, fontSize = spx(11f), lineHeight = spx(11f), letterSpacing = .09f.em,
                color = if (filled) (if (cob.luminance() > .6f) Color(0xFF111111) else Color.White) else cob
            )
        )
    }
}

private fun Modifier.clip40(filled: Boolean, cob: Color): Modifier {
    val shape = RoundedCornerShape(50)
    return this
        .then(if (filled) Modifier.background(cob, shape) else Modifier)
        .border(1.3.dp, cob, shape)
        .androidxClip(shape)
}

private fun Modifier.androidxClip(shape: androidx.compose.ui.graphics.Shape): Modifier =
    this.then(Modifier.graphicsLayer { clip = true; this.shape = shape })

@Composable
private fun KvLogo(modifier: Modifier) {
    val inkC = LocalPal.current.ink
    val paths = remember {
        listOf(
            "M0 0h9.4v31H0z",
            "M9.4 14.6 20.4 0H31.2L19.4 15.2 31.6 31H20.6L12.2 19.6 9.4 23z",
            "M32.4 0h10.6l6.9 21.4L56.8 0h10.6L55.2 31H44.6z"
        ).map { PathParser().parsePathString(it).toPath() }
    }
    Canvas(modifier.aspectRatio(71f / 31f)) {
        val s = size.width / 71f
        withTransform({ scale(s, s, Offset.Zero) }) {
            for (p in paths) drawPath(p, inkC)
        }
    }
}

/* ---------------- الكرة الأرضية ---------------- */
private class GlobeData(
    val xs: FloatArray, val ys: FloatArray, val zs: FloatArray,
    val arcs: Array<FloatArray>, val cities: Array<FloatArray>
)

private fun vec(lonDeg: Float, latDeg: Float): FloatArray {
    val lon = lonDeg * R2D
    val lat = latDeg * R2D
    return floatArrayOf(cos(lat) * sin(lon), sin(lat), cos(lat) * cos(lon))
}

private fun arcPts(a: FloatArray, b: FloatArray): FloatArray {
    val dot = (a[0] * b[0] + a[1] * b[1] + a[2] * b[2]).coerceIn(-1f, 1f)
    val w = acos(dot)
    val sw = sin(w)
    val out = FloatArray(57 * 3)
    for (k in 0 until 57) {
        val t = k / 56f
        val f1 = sin((1f - t) * w) / sw
        val f2 = sin(t * w) / sw
        val l = 1f + (0.07f + 0.42f * w / PI.toFloat()) * sin(PI.toFloat() * t)
        out[k * 3] = (a[0] * f1 + b[0] * f2) * l
        out[k * 3 + 1] = (a[1] * f1 + b[1] * f2) * l
        out[k * 3 + 2] = (a[2] * f1 + b[2] * f2) * l
    }
    return out
}

private fun buildGlobe(ctx: Context): GlobeData {
    val txt = ctx.assets.open("kv/landdots.txt").bufferedReader().use { it.readText() }
    val parts = txt.split(',')
    val n = parts.size / 2
    val xs = FloatArray(n)
    val ys = FloatArray(n)
    val zs = FloatArray(n)
    for (i in 0 until n) {
        val v = vec(parts[2 * i].trim().toFloat() / 10f, parts[2 * i + 1].trim().toFloat() / 10f)
        xs[i] = v[0]; ys[i] = v[1]; zs[i] = v[2]
    }
    val cities = arrayOf(vec(4.48f, 51.92f), vec(3.39f, 6.45f), vec(-46.33f, -23.96f))
    val arcs = arrayOf(arcPts(cities[0], cities[2]), arcPts(cities[0], cities[1]), arcPts(cities[1], cities[2]))
    return GlobeData(xs, ys, zs, arcs, cities)
}

private val CITY_NAMES = arrayOf("ROTTERDAM", "LAGOS", "SANTOS")
private val TILT = 9f * R2D
private val cT = cos(TILT)
private val sT = sin(TILT)

@Composable
private fun KvGlobe(env: Env, clock: KvClock, baseMs: Long) {
    val cob = LocalAccent.current
    val pal = LocalPal.current
    val paper = pal.paper
    val ctx = LocalContext.current
    val globe = remember { buildGlobe(ctx.applicationContext) }
    val monoTf = remember { ResourcesCompat.getFont(ctx, R.font.kv_mono) ?: Typeface.MONOSPACE }
    val buckets = remember { Array(5) { FloatArray(globe.xs.size * 2) } }
    val counts = remember { IntArray(5) }
    val dotPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
        }
    }
    val textPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = monoTf
            letterSpacing = .05f
        }
    }
    val tmp = remember { FloatArray(3) }
    val vwDp = env.vwDp

    Box(
        Modifier
            .fillMaxWidth()
            .height((.98f * vwDp).dp)
            .graphicsLayer {
                alpha = .45f + .55f * clamp01(env.heroE() / .7f)
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(0f to Color.Black, .72f to Color.Black, 1f to Color.Transparent),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            if (env.heroE() < -.1f) return@Canvas
            val d = env.d
            val t = max(0f, clock.t - baseMs / 1000f)
            val up = 1.25f * vwDp / 800f           // = uv (px للـ css)
            val ox = vwDp - 1440f * up
            val oy = 16f - 130f * up
            val cx = (ox + 1166f * up) * d
            val cy = (oy + 530f * up) * d
            val R = 400f * up * d
            val uvPx = up * d
            val ga = 1f - (1f - clamp01(t / 1.1f)).pow(3)

            // هالة خارجية
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0f to cob.copy(alpha = .55f), .6f to cob.copy(alpha = .55f),
                        .648f to tint(cob, .2f, paper).copy(alpha = .32f), .76f to tint(cob, .58f, paper).copy(alpha = .16f),
                        1f to tint(cob, .92f, paper).copy(alpha = 0f)
                    ),
                    center = Offset(cx - .05f * R, cy + .08f * R), radius = 1.5f * R
                ),
                alpha = ga
            )
            // جسم الكرة
            drawCircle(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0f to paper, .55f to tint(cob, .957f, paper), .85f to tint(cob, .89f, paper), 1f to tint(cob, .80f, paper)
                    ),
                    center = Offset(cx + .2f * R, cy - .28f * R), radius = 1.2f * R
                ),
                radius = R, center = Offset(cx, cy), alpha = ga
            )
            val circle = Path().apply { addOval(Rect(Offset(cx, cy), R)) }
            clipPath(circle) {
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to cob.copy(alpha = 0f), .8f to cob.copy(alpha = 0f),
                            .95f to cob.copy(alpha = .10f), 1f to cob.copy(alpha = .42f)
                        ),
                        center = Offset(cx, cy), radius = R
                    ),
                    topLeft = Offset(cx - R, cy - R), size = Size(2 * R, 2 * R), alpha = ga
                )
                drawRect(
                    brush = Brush.linearGradient(
                        listOf(cob.copy(alpha = .30f), cob.copy(alpha = 0f)),
                        start = Offset(cx - .8f * R, cy + .8f * R), end = Offset(cx + .2f * R, cy - .2f * R)
                    ),
                    topLeft = Offset(cx - R, cy - R), size = Size(2 * R, 2 * R), alpha = ga
                )

                // نقاط اليابسة
                val L = (-10f - t * 2.4f) * R2D
                val ph = -L
                val cP = cos(ph)
                val sP = sin(ph)
                java.util.Arrays.fill(counts, 0)
                val xs = globe.xs; val ys = globe.ys; val zs = globe.zs
                for (i in xs.indices) {
                    val x = xs[i]; val y = ys[i]; val z = zs[i]
                    val x1 = x * cP + z * sP
                    val z1 = z * cP - x * sP
                    val yy = y * cT - z1 * sT
                    val zz = y * sT + z1 * cT
                    if (zz <= .02f) continue
                    val b = min(4, floor(zz * 5.5f).toInt())
                    val arr = buckets[b]
                    val c = counts[b]
                    arr[c] = cx + R * x1
                    arr[c + 1] = cy - R * yy
                    counts[b] = c + 2
                }
                val base = max(.9f * d, 1.75f * uvPx)
                val nc = drawContext.canvas.nativeCanvas
                for (b in 0 until 5) {
                    if (counts[b] == 0) continue
                    val zmid = min(1f, (b + .5f) / 5.5f)
                    dotPaint.strokeWidth = 2f * base * (.5f + .5f * sqrt(zmid))
                    dotPaint.color = android.graphics.Color.argb(
                        (255f * ga * (.22f + b * .19f)).roundToInt().coerceIn(0, 255),
                        android.graphics.Color.red(pal.dot), android.graphics.Color.green(pal.dot), android.graphics.Color.blue(pal.dot)
                    )
                    nc.drawPoints(buckets[b], 0, counts[b], dotPaint)
                }
            }

            // الحافة
            drawCircle(
                color = cob.copy(alpha = .38f), radius = R, center = Offset(cx, cy),
                style = Stroke(max(1f * d, 1.4f * uvPx)), alpha = ga
            )
            drawArc(
                color = Color.White.copy(alpha = .9f), startAngle = -2.4f / R2D, sweepAngle = 2.1f / R2D,
                useCenter = false, topLeft = Offset(cx - (R - .8f * d), cy - (R - .8f * d)),
                size = Size(2 * (R - .8f * d), 2 * (R - .8f * d)),
                style = Stroke(max(1f * d, 1.4f * uvPx)), alpha = ga
            )

            // المسارات بين المدن
            val L2 = (-10f - t * 2.4f) * R2D
            val ph2 = -L2
            val cP2 = cos(ph2)
            val sP2 = sin(ph2)
            fun rot(x: Float, y: Float, z: Float, o: FloatArray) {
                val x1 = x * cP2 + z * sP2
                val z1 = z * cP2 - x * sP2
                o[0] = x1
                o[1] = y * cT - z1 * sT
                o[2] = y * sT + z1 * cT
            }
            val q = FloatArray(3)
            for (a in 0 until 3) {
                val pr = clamp01((t - 1f - a * .18f) / 1.1f)
                if (pr <= 0f) continue
                val pts = globe.arcs[a]
                val last = floor(pr * 56f).toInt()
                var prevX = 0f
                var prevY = 0f
                var hasPrev = false
                for (k in 0..last) {
                    rot(pts[k * 3], pts[k * 3 + 1], pts[k * 3 + 2], q)
                    val vis = q[2] > 0f || q[0] * q[0] + q[1] * q[1] > 1f
                    if (vis && hasPrev) {
                        drawLine(
                            cob, Offset(cx + R * prevX, cy - R * prevY), Offset(cx + R * q[0], cy - R * q[1]),
                            strokeWidth = max(1f * d, 1.15f * uvPx), alpha = ga * .8f
                        )
                    }
                    hasPrev = vis
                    prevX = q[0]; prevY = q[1]
                }
            }

            // دبابيس المدن
            val lab = if (vwDp < 768f) max(9.5f, 12.5f * up) * d else 12.5f * uvPx
            val pinR = max(3f * d, 4.6f * uvPx)
            textPaint.textSize = lab
            for (c in 0 until 3) {
                val v = globe.cities[c]
                rot(v[0], v[1], v[2], tmp)
                val al = clamp01(tmp[2] * 5f) * clamp01((t - .8f - c * .16f) / .6f)
                if (al <= 0f) continue
                val px = cx + R * tmp[0]
                val py = cy - R * tmp[1]
                drawCircle(cob, pinR, Offset(px, py), alpha = ga * al)
                drawCircle(Color.White, pinR, Offset(px, py), alpha = ga * al, style = Stroke(1.5f * d))
                textPaint.color = android.graphics.Color.argb(
                    (255f * ga * al).roundToInt().coerceIn(0, 255),
                    android.graphics.Color.red(pal.dot), android.graphics.Color.green(pal.dot), android.graphics.Color.blue(pal.dot)
                )
                drawContext.canvas.nativeCanvas.drawText(CITY_NAMES[c], px, py - (pinR + .55f * lab), textPaint)
            }
        }
    }
}

/* ---------------- الأفق الأزرق (hz) ---------------- */
@Composable
private fun KvGlow(env: Env) {
    val cob = LocalAccent.current
    val paper = LocalPal.current.paper
    Canvas(Modifier.fillMaxSize()) {
        val vh = size.height
        val vw = size.width
        val y = env.scroll.value.toFloat()
        val e = (env.wrapH - y) / vh - .47f
        val op = 1f - eqd(clamp01((-.12f - e) / .4f))
        if (op < .002f || e > 1.04f) return@Canvas
        val dd = if (e > .12f) e else -.03f + .15f * exp((e - .12f) / .15f)
        val rx = max(.75f * vw, .9f * vh)
        val ry = .72f * vh
        val cyy = dd * vh - ry
        val stops = arrayOf(
            0f to paper.copy(alpha = 0f),
            .985f to tint(cob, .92f, paper).copy(alpha = 0f),
            1f to tint(cob, .80f, paper).copy(alpha = .6f),
            1.06f to tint(cob, .52f, paper),
            1.14f to tint(cob, .2f, paper),
            1.236f to cob,
            1.32f to tint(cob, .2f, paper),
            1.42f to tint(cob, .58f, paper),
            1.53f to tint(cob, .84f, paper),
            1.65f to paper
        ).map { (it.first / 1.65f) to it.second }.toTypedArray()
        // الأفق يغطي بس غلاف الهيرو (قسم الأرقام يبقى فوقه)
        clipRect(top = 0f, bottom = max(0f, env.wrapH - y)) {
            withTransform({
                translate(vw / 2f, cyy)
                scale(1f, ry / rx, Offset.Zero)
            }) {
                val big = 12f * (vw + vh)
                drawRect(
                    brush = Brush.radialGradient(colorStops = stops, center = Offset.Zero, radius = 1.65f * rx),
                    topLeft = Offset(-big, -big), size = Size(2 * big, 2 * big), alpha = op
                )
            }
        }
    }
}

/* ---------------- قسم الأرقام ---------------- */
private fun fmtNum(fmt: Char, v: Float): String = when (fmt) {
    'p' -> String.format(Locale.US, "%.1f%%", v)
    'k' -> v.roundToInt().toString().reversed().chunked(3).joinToString("\u2009").reversed() + "+"
    else -> "${v.roundToInt()}+"
}

@Composable
private fun KvStats(env: Env, onOpen: (String) -> Unit) {
    val pal = LocalPal.current
    val vwDp = env.vwDp
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = 22.dp, top = 56.dp, bottom = 72.dp)
    ) {
        // الصورة: تنكشف من تحت، وتتصغر من 1.12 إلى 1
        val phSeen = rememberSeen(env)
        val phClip = rememberTimed(0, 1100, EaseWipe, phSeen.seen.value)
        val phScale = rememberTimed(0, 1600, EaseUp, phSeen.seen.value)
        Box(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 620.dp)
                .aspectRatio(440f / 236f)
                .then(phSeen.modifier)
                .clip(RoundedCornerShape(20.dp))
                .drawWithContent {
                    clipRect(top = size.height * (1f - phClip.value)) { this@drawWithContent.drawContent() }
                }
                .background(Color.Black)
        ) {
            Image(
                painterResource(R.drawable.kv_port), contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = mixf(1.12f, 1f, phScale.value)
                        scaleX = s; scaleY = s
                    }
            )
        }
        // الفقرة والروابط
        val introP = rememberTimed(250, 900, EaseUp, phSeen.seen.value)
        val pStyle = TextStyle(fontFamily = ARCHIVO, fontSize = spx(15f), lineHeight = spx(15f * 1.36f), color = pal.grey)
        Column(
            Modifier
                .padding(top = 28.dp)
                .widthIn(max = 520.dp)
                .fadeUp(introP, 14f)
        ) {
            BasicText(KvCopy.INTRO_1, style = pStyle)
            BasicText(KvCopy.INTRO_2, style = pStyle, modifier = Modifier.padding(top = 14.dp))
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                val lStyle = pStyle.copy(color = pal.ink, textDecoration = TextDecoration.Underline)
                BasicText(
                    "Telegram ${KvCopy.TELEGRAM_HANDLE}", style = lStyle,
                    modifier = Modifier.clickable { onOpen(KvCopy.TELEGRAM_URL) }
                )
                BasicText(
                    "TikTok ${KvCopy.TIKTOK_HANDLE}", style = lStyle,
                    modifier = Modifier.clickable { onOpen(KvCopy.TIKTOK_URL) }
                )
            }
        }
        // العنوان الكبير
        val bigSeen = rememberSeen(env)
        val bigSize = min(.155f * vwDp, 120f)
        val bigStyle = TextStyle(
            fontFamily = ANTON, fontSize = spx(bigSize), lineHeight = spx(bigSize),
            letterSpacing = .02f.em, color = pal.ink
        )
        Column(Modifier.padding(top = 48.dp).then(bigSeen.modifier)) {
            KvCopy.BIG.forEachIndexed { i, line ->
                val p = rememberTimed(i * 130L, 900, LinearEasing, bigSeen.seen.value)
                GlitchText(line.uppercase(), bigStyle, p)
            }
        }
        // الأرقام
        Column(Modifier.padding(top = 44.dp)) {
            KvCopy.STATS.forEach { st -> KvNumRow(env, st, min(.19f * vwDp, 100f)) }
        }
    }
}

@Composable
private fun KvNumRow(env: Env, st: KvCopy.Stat, nSize: Float) {
    val cob = LocalAccent.current
    val pal = LocalPal.current
    val sn = rememberSeen(env)
    val go = sn.seen.value
    val li = rememberTimed(0, 700, EaseUp, go)
    val hl = rememberTimed(60, 900, EaseWipe, go)
    val gl = rememberTimed(60, 900, LinearEasing, go)
    val cnt = rememberTimed(60, 1600, Ease3, go)
    val txt = if (st.to != null) fmtNum(st.fmt, st.to * cnt.value) else st.fixed
    Column(
        Modifier
            .fillMaxWidth()
            .then(sn.modifier)
            .fadeUp(li, 12f)
            .drawBehind {
                drawRect(pal.hair, topLeft = Offset.Zero, size = Size(size.width * hl.value, 1.dp.toPx()))
            }
            .padding(vertical = 18.dp)
    ) {
        GlitchText(
            txt,
            TextStyle(fontFamily = ANTON, fontSize = spx(nSize), lineHeight = spx(nSize), color = cob),
            gl
        )
        BasicText(
            st.caption,
            style = TextStyle(fontFamily = ARCHIVO, fontSize = spx(14f), lineHeight = spx(14f * 1.3f), color = pal.grey),
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

/* ---------------- شاشة تحميل الصفحة ---------------- */
@Composable
private fun KvLoading() {
    val cob = LocalAccent.current
    val pal = LocalPal.current
    val ctx = LocalContext.current
    val extracting = KvFrames.extracting
    val offline = KvFrames.offline
    val total = KvFrames.total
    val done = KvFrames.downloaded
    val target = if (extracting) 1f else KvFrames.progress
    val bar by animateFloatAsState(target, tween(250, easing = LinearEasing), label = "kvbar")
    val sub = when {
        extracting -> tr("جاري تجهيز الصور…", "Preparing images…")
        offline -> tr("تعذر التحميل، تأكد من الإنترنت. سيكمل التحميل تلقائياً من حيث وصل.", "Download failed, check your internet connection. It will resume automatically where it stopped.")
        total <= 0L -> tr("جاري الاتصال…", "Connecting…")
        else -> String.format(
            Locale.US, "%d%%  (%.1f / %.1f MB)",
            (KvFrames.progress * 100f).toInt(), done / 1048576f, total / 1048576f
        )
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(pal.paper)
            // نمنع اللمس يوصل للصفحة اللي تحت لين تخلص الصور
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Column(Modifier.padding(horizontal = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(
                tr("جاري تحميل الصفحة", "Loading page"),
                style = TextStyle(fontSize = spx(20f), fontWeight = FontWeight.Bold, color = pal.ink, textAlign = TextAlign.Center)
            )
            Box(
                Modifier
                    .padding(top = 18.dp)
                    .fillMaxWidth()
                    .widthIn(max = 300.dp)
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(pal.hair)
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(bar.coerceIn(0f, 1f))
                        .background(cob, RoundedCornerShape(50))
                )
            }
            BasicText(
                sub,
                style = TextStyle(fontSize = spx(13f), lineHeight = spx(13f * 1.4f), color = pal.grey, textAlign = TextAlign.Center),
                modifier = Modifier.padding(top = 12.dp)
            )
            if (offline) {
                BasicText(
                    tr("إعادة المحاولة", "Try again"),
                    style = TextStyle(
                        fontSize = spx(13f), fontWeight = FontWeight.Bold, color = Color.White, textAlign = TextAlign.Center
                    ),
                    modifier = Modifier
                        .padding(top = 18.dp)
                        .clip(RoundedCornerShape(50))
                        .background(cob)
                        .clickable { KvFrames.retry(ctx) }
                        .padding(horizontal = 24.dp, vertical = 10.dp)
                )
            }
        }
    }
}

/* ---------------- مشهد الخدمات (الشاحنة + شريط البطاقات) ---------------- */
private class KvFrame(val bmp: Bitmap, val ground: Float)

/**
 * مشهد الشاحنة بالنسخة الداكنة من الصفحة:
 *  false (الافتراضي) = نفس إطارات الفيديو الأصلية بخلفيتها البيضا بالضبط (أنقى شكل للعربة والشاحنة)
 *  true = نشيل الخلفية البيضا من الإطارات وتظهر على الخلفية الداكنة (أقل جودة بالحواف وأبطأ)
 */
private const val KV_KEY_STAGE = false

/* ---- إزالة الخلفية البيضا من الإطارات (للتجربة، يشتغل لو KV_KEY_STAGE = true) ---- */
private const val KEY_W = 1024
private const val KEY_H = 576
/** حد "الأبيض" للخلفية المتصلة بحافة الإطار */
private const val KEY_EDGE_THR = 246
/** حد "الأبيض الصافي" للجيوب المغلقة (مثل الفراغ بين الذراع والحاويات) */
private const val KEY_POCKET_THR = 247
private const val KEY_POCKET_MIN = 8

private fun minCh(p: Int): Int = min(min((p shr 16) and 255, (p shr 8) and 255), p and 255)

/** يمشي من نقطة البداية على كل البكسلات المتصلة اللي أفتح من thr، ويرجع عددها (والمجموعة بالمصفوفة q من 0) */
private fun floodFrom(px: IntArray, w: Int, h: Int, start: Int, thr: Int, vis: BooleanArray, q: IntArray): Int {
    var head = 0
    var tail = 0
    vis[start] = true
    q[tail++] = start
    while (head < tail) {
        val i = q[head++]
        val x = i % w
        val y = i / w
        if (x > 0) { val j = i - 1; if (!vis[j] && minCh(px[j]) >= thr) { vis[j] = true; q[tail++] = j } }
        if (x < w - 1) { val j = i + 1; if (!vis[j] && minCh(px[j]) >= thr) { vis[j] = true; q[tail++] = j } }
        if (y > 0) { val j = i - w; if (!vis[j] && minCh(px[j]) >= thr) { vis[j] = true; q[tail++] = j } }
        if (y < h - 1) { val j = i + w; if (!vis[j] && minCh(px[j]) >= thr) { vis[j] = true; q[tail++] = j } }
    }
    return tail
}

private fun unmix(c: Int, inv: Float, al: Float): Int = ((c - inv * 255f) / al).toInt().coerceIn(0, 255)

/**
 * يحوّل إطار الفيديو لصورة شفافة الخلفية: الأبيض المتصل بالحافة والجيوب البيضا المغلقة يصيرون شفافين،
 * وحافة العربة والشاحنة تتنظف من الهالة البيضا. باقي الألوان تبقى على أصلها.
 */
private fun keyOutBackground(src: Bitmap): KvFrame {
    val w = KEY_W
    val h = KEY_H
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(out).drawBitmap(
        src, null, android.graphics.Rect(0, 0, w, h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
    )
    val n = w * h
    val px = IntArray(n)
    out.getPixels(px, 0, w, 0, 0, w, h)

    // بداية الأرضية السودا (قبل ما نعدّل البكسلات)
    var gy = h - 1
    while (gy > 0) {
        val p = px[gy * w + 2]
        val lum = (((p shr 16) and 255) * 3 + ((p shr 8) and 255) * 6 + (p and 255)) / 10
        if (lum > 110) break
        gy--
    }
    val ground = (gy + 1).toFloat() / h

    val state = ByteArray(n)           // 1 = خلفية شفافة، 2/3 = حافة نظّفها
    val vis = BooleanArray(n)
    val q = IntArray(n)
    // 1) الأبيض المتصل بحافة الإطار
    fun edgeStart(i: Int) {
        if (!vis[i] && minCh(px[i]) >= KEY_EDGE_THR) {
            val c = floodFrom(px, w, h, i, KEY_EDGE_THR, vis, q)
            for (k in 0 until c) state[q[k]] = 1
        }
    }
    for (x in 0 until w) { edgeStart(x); edgeStart((h - 1) * w + x) }
    for (y in 0 until h) { edgeStart(y * w); edgeStart(y * w + w - 1) }
    // 2) جيوب الأبيض الصافي المغلقة (حجمها أكبر من حد أدنى عشان ما نخرّب لمعات الشاحنة الصغيرة)
    for (i in 0 until n) {
        if (!vis[i] && minCh(px[i]) >= KEY_POCKET_THR) {
            val c = floodFrom(px, w, h, i, KEY_POCKET_THR, vis, q)
            if (c >= KEY_POCKET_MIN) for (k in 0 until c) state[q[k]] = 1
        }
    }
    // 3) حافة بسمك بكسلين حول الخلفية
    for (pass in 1..2) {
        val mark = (pass + 1).toByte()
        for (i in 0 until n) {
            if (state[i].toInt() != 0) continue
            val x = i % w
            val y = i / w
            var hit = false
            if (x > 0) { val st = state[i - 1].toInt(); if (st == 1 || (pass == 2 && st == 2)) hit = true }
            if (!hit && x < w - 1) { val st = state[i + 1].toInt(); if (st == 1 || (pass == 2 && st == 2)) hit = true }
            if (!hit && y > 0) { val st = state[i - w].toInt(); if (st == 1 || (pass == 2 && st == 2)) hit = true }
            if (!hit && y < h - 1) { val st = state[i + w].toInt(); if (st == 1 || (pass == 2 && st == 2)) hit = true }
            if (hit) state[i] = mark
        }
    }
    // 4) الناتج: الخلفية شفافة، والحافة تفقد جزء الأبيض اللي مخلوط معها
    for (i in 0 until n) {
        val st = state[i].toInt()
        if (st == 1) {
            px[i] = 0
        } else if (st >= 2) {
            val p = px[i]
            val al = ((255 - minCh(p)) / 90f).coerceIn(0f, 1f)
            if (al < .02f) {
                px[i] = 0
            } else {
                val inv = 1f - al
                px[i] = ((al * 255f).toInt() shl 24) or
                    (unmix((p shr 16) and 255, inv, al) shl 16) or
                    (unmix((p shr 8) and 255, inv, al) shl 8) or
                    unmix(p and 255, inv, al)
            }
        }
    }
    out.setPixels(px, 0, w, 0, 0, w, h)
    return KvFrame(out, ground)
}

private class FrameCache(private val ctx: Context, private val keyed: Boolean) {
    private val cache = LruCache<Int, KvFrame>(40)
    val version = mutableIntStateOf(0)

    fun nearest(i: Int): KvFrame? {
        cache.get(i)?.let { return it }
        for (k in 1 until FRAMES) {
            cache.get(i - k)?.let { return it }
            cache.get(i + k)?.let { return it }
        }
        return null
    }

    suspend fun fill(center: Int, dir: Int) = withContext(Dispatchers.IO) {
        val order = ArrayList<Int>()
        order.add(center)
        for (k in 1..30) {
            val a = center + dir * k
            val b = center - dir * k
            if (a in 0 until FRAMES) order.add(a)
            if (k <= 6 && b in 0 until FRAMES) order.add(b)
        }
        for (i in order) {
            ensureActive()
            if (cache.get(i) == null) {
                decode(i)?.let {
                    cache.put(i, it)
                    version.intValue++
                }
            }
        }
    }

    /** نسبة الارتفاع اللي تبدأ منها الأرضية السودا (نمشي من تحت لفوق على حافة الإطار اليسار) */
    private fun groundFrac(b: Bitmap): Float {
        val x = 2.coerceAtMost(b.width - 1)
        var y = b.height - 1
        while (y > 0) {
            val p = b.getPixel(x, y)
            val lum = (((p shr 16) and 255) * 3 + ((p shr 8) and 255) * 6 + (p and 255)) / 10
            if (lum > 110) break
            y--
        }
        return (y + 1).toFloat() / b.height
    }

    private fun decode(i: Int): KvFrame? = try {
        val f = KvFrames.frameFile(ctx, i + 1)
        if (!f.exists()) {
            null
        } else if (keyed) {
            // النسخة الداكنة: نشيل الخلفية البيضا ونحتفظ بألوان العربة والشاحنة الأصلية
            val o = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            val src = BitmapFactory.decodeFile(f.path, o)
            if (src == null) null else {
                val r = keyOutBackground(src)
                src.recycle()
                r
            }
        } else {
            val o = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
            val b = BitmapFactory.decodeFile(f.path, o)
            if (b == null) null else KvFrame(b, groundFrac(b))
        }
    } catch (_: Throwable) {
        null
    }
}

/** ألوان نص البطاقة: أبيض يتحول لأزرق ثم يختفي، حسب موقع البطاقة على الشاشة (--s بالسكربت) */
private fun sweepStops(s: Float, cob: Color): Array<Pair<Float, Color>> {
    val p1 = s - .34f
    val p2 = s - .06f
    val p3 = s + .26f
    val clear = cob.copy(alpha = 0f)
    fun at(x: Float): Color = when {
        x <= p1 -> Color.White
        x <= p2 -> androidx.compose.ui.graphics.lerp(Color.White, cob, (x - p1) / (p2 - p1))
        x <= p3 -> androidx.compose.ui.graphics.lerp(cob, clear, (x - p2) / (p3 - p2))
        else -> clear
    }
    val xs = ArrayList<Float>()
    xs.add(0f)
    for (p in floatArrayOf(p1, p2, p3)) if (p > 0f && p < 1f) xs.add(p)
    xs.add(1f)
    xs.sort()
    return Array(xs.size) { xs[it] to at(xs[it]) }
}

private fun Modifier.sweepText(cob: Color, s: () -> Float): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.horizontalGradient(colorStops = sweepStops(s(), cob), startX = 0f, endX = size.width),
            blendMode = BlendMode.SrcIn
        )
    }

@Composable
private fun KvTrack(
    env: Env, clock: KvClock, frames: FrameCache, statusTopDp: Float, navBottomDp: Float, onOpen: (String) -> Unit
) {
    val cob = LocalAccent.current
    val pal = LocalPal.current
    // true فقط لو المشهد داكن مع إزالة الخلفية؛ غير كذا مشهد الشاحنة يبقى بخلفيته البيضا الأصلية
    val stageKeyed = pal.dark && KV_KEY_STAGE
    val density = LocalDensity.current
    val vwDp = env.vwDp
    val vhDp = env.vhDp
    val u = min(vwDp / 430f, 1.4f)
    val d = env.d
    var stripW by remember { mutableFloatStateOf(0f) }     // px
    var leadW by remember { mutableFloatStateOf(0f) }      // px
    val stripTotal = stripW + 22f * d
    val B = if (stripW > 0f) (stripTotal + .45f * env.vwPx) / env.vwPx * 1.1f else 2f
    val trackH = (1f + A_SCROLL + B) * env.vhPx
    env.trackH = trackH

    val ctx = LocalContext.current
    val antonTf = remember { ResourcesCompat.getFont(ctx, R.font.kv_anton) ?: Typeface.DEFAULT_BOLD }
    val giantPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = antonTf
            color = android.graphics.Color.rgb(0xE9, 0xE9, 0xE9)
            blendMode = android.graphics.BlendMode.DARKEN
        }
    }
    val framePaint = remember { android.graphics.Paint().apply { isFilterBitmap = true } }
    // البوستر (يظهر لحظات قبل الإطارات) بالنسخة الداكنة: نشيل بياضه بمصفوفة بسيطة
    val keyCf = remember {
        androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(keyOutWhiteMatrix()))
    }
    val poster = ImageBitmap.imageResource(R.drawable.kv_poster)

    Box(
        Modifier
            .fillMaxWidth()
            .height(with(density) { trackH.toDp() })
            .onGloballyPositioned { env.trackTop = it.positionInParent().y }
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(vhDp.dp)
                .graphicsLayer {
                    translationY = (env.scroll.value - env.trackTop).coerceIn(0f, max(0f, trackH - env.vhPx))
                }
                .clipToBounds()
        ) {
            // الفيديو (إطارات) + الخلفية + "OUR SERVICES" الكبير
            Canvas(Modifier.fillMaxSize()) {
                val vw = size.width
                val sh = size.height
                val w = 1.55f * vw
                val h = w * 9f / 16f
                val l = vw / 2f - .4f * w
                val t = .36f * sh - .448f * h
                val line = t + .9f * h
                drawRect(if (stageKeyed) pal.paper else Color.White, topLeft = Offset.Zero, size = Size(vw, min(line, sh)))
                if (line < sh) drawRect(pal.ground, topLeft = Offset(0f, line), size = Size(vw, sh - line))

                frames.version.intValue
                val fr = frames.nearest(clock.frame)
                val bmp = fr?.bmp
                // y اللي تبدأ عندها الأرضية السودا بالإطار الحالي
                val gy = t + (fr?.ground ?: POSTER_GROUND) * h
                if (bmp != null) {
                    drawIntoCanvas {
                        val nc = it.nativeCanvas
                        val dst = RectF(l, t, l + w, t + h)
                        nc.drawBitmap(bmp, null, dst, framePaint)
                    }
                } else {
                    val pSrc = androidx.compose.ui.unit.IntSize(poster.width, poster.height)
                    val pOff = androidx.compose.ui.unit.IntOffset(l.roundToInt(), t.roundToInt())
                    val pDst = androidx.compose.ui.unit.IntSize(w.roundToInt(), h.roundToInt())
                    if (stageKeyed) {
                        drawImage(
                            poster, srcOffset = androidx.compose.ui.unit.IntOffset.Zero, srcSize = pSrc,
                            dstOffset = pOff, dstSize = pDst, colorFilter = keyCf
                        )
                    } else {
                        drawImage(
                            poster, srcOffset = androidx.compose.ui.unit.IntOffset.Zero, srcSize = pSrc,
                            dstOffset = pOff, dstSize = pDst
                        )
                    }
                }

                // OUR SERVICES الرمادي الكبير، يمر مع الشريط (mix-blend: darken)
                val y = env.scroll.value.toFloat()
                val r = clamp01((y - env.trackTop - A_SCROLL * env.vhPx) / (B * env.vhPx))
                val fs = 330f * u * d
                giantPaint.textSize = fs
                // الفاتح: رمادي فاتح بـ DARKEN. الداكن: رمادي أفتح من الخلفية بـ LIGHTEN ويتقصّ عند الأرضية
                giantPaint.color = if (stageKeyed) android.graphics.Color.rgb(0x36, 0x36, 0x3D) else android.graphics.Color.rgb(0xE9, 0xE9, 0xE9)
                giantPaint.blendMode = if (stageKeyed) android.graphics.BlendMode.LIGHTEN else android.graphics.BlendMode.DARKEN
                val gw = giantPaint.measureText(KvCopy.GIANT.uppercase())
                val tx = vw - r * (gw + vw)
                val edge = .36f * sh
                val top = edge - 264f * u * d
                val fm = giantPaint.fontMetrics
                val base = top + (.8f * fs - (fm.descent - fm.ascent)) / 2f - fm.ascent
                drawIntoCanvas {
                    val nc = it.nativeCanvas
                    if (stageKeyed) {
                        nc.save(); nc.clipRect(0f, 0f, vw, gy)
                        nc.drawText(KvCopy.GIANT.uppercase(), tx, base, giantPaint)
                        nc.restore()
                    } else {
                        nc.drawText(KvCopy.GIANT.uppercase(), tx, base, giantPaint)
                    }
                }
            }

            // KM/H
            val kmhA by animateFloatAsState(if (clock.settled) 1f else 0f, tween(500, easing = EaseUp), label = "kmh")
            BasicText(
                "${if (clock.speed < 10) "0" else ""}${clock.speed} KM/H",
                style = TextStyle(
                    fontFamily = MONO, fontSize = spx(11f), lineHeight = spx(11f), letterSpacing = .06f.em, color = if (stageKeyed) pal.ink else Color(0xFF111111)
                ),
                modifier = Modifier
                    .padding(start = 20.dp, top = (22f + statusTopDp).dp)
                    .graphicsLayer { alpha = kmhA }
            )

            // الشريط: العنوان + البطاقات (يمر أفقياً بعد ما يخلص الفيديو)
            Box(Modifier.fillMaxSize().padding(top = (vhDp * .36f).dp)) {
                Row(
                    Modifier
                        .padding(top = (44f * u).dp)
                        .wrapContentWidth(Alignment.Start, unbounded = true)
                        .graphicsLayer {
                            val y = env.scroll.value.toFloat()
                            val r = clamp01((y - env.trackTop - A_SCROLL * env.vhPx) / (B * env.vhPx))
                            translationX = env.vwPx - r * (stripTotal + .45f * env.vwPx)
                        }
                        .onSizeChanged { stripW = it.width.toFloat() }
                        .padding(start = 22.dp),
                    horizontalArrangement = Arrangement.spacedBy((56f * u).dp)
                ) {
                    Column(
                        Modifier.onSizeChanged { leadW = it.width.toFloat() },
                        verticalArrangement = Arrangement.spacedBy((20f * u).dp)
                    ) {
                        Column {
                            KvCopy.SERVICES_TITLE.forEachIndexed { i, line ->
                                BasicText(
                                    line.uppercase(),
                                    style = TextStyle(
                                        fontFamily = ANTON, fontSize = spx(46f * u), lineHeight = spx(46f * u * .98f),
                                        color = if (i == 2) cob else Color.White
                                    ),
                                    maxLines = 1, softWrap = false
                                )
                            }
                        }
                        Column(Modifier.width((300f * u).dp)) {
                            val ps = TextStyle(
                                fontFamily = ARCHIVO, fontSize = spx(13f * u), lineHeight = spx(13f * u * 1.5f),
                                color = Color.White.copy(alpha = .62f)
                            )
                            BasicText(KvCopy.SERVICES_P1, style = ps)
                            BasicText(KvCopy.SERVICES_P2, style = ps, modifier = Modifier.padding(top = (13f * u).dp))
                        }
                    }
                    Row {
                        KvCopy.CARDS.forEachIndexed { i, c ->
                            val sFn = {
                                val y = env.scroll.value.toFloat()
                                val r = clamp01((y - env.trackTop - A_SCROLL * env.vhPx) / (B * env.vhPx))
                                val tx = env.vwPx - r * (stripTotal + .45f * env.vwPx)
                                val left = tx + 22f * d + leadW + 56f * u * d + i * 250f * u * d
                                ((.98f - left / env.vwPx) / .3f).coerceIn(-.4f, 1.6f)
                            }
                            KvCard(c, u, first = i == 0, s = sFn)
                        }
                    }
                }
            }

            // أزرار الحسابين: تظهر لما يستقر المشهد
            val spA by animateFloatAsState(if (clock.settled) 1f else 0f, tween(600, easing = EaseUp), label = "spill")
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = (36f * u + 104f + navBottomDp).dp)
                    .graphicsLayer {
                        alpha = spA
                        translationY = (1f - spA) * 24f * this.density
                    },
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SpillPill(u, "Telegram ${KvCopy.TELEGRAM_HANDLE}") { onOpen(KvCopy.TELEGRAM_URL) }
                SpillPill(u, "TikTok ${KvCopy.TIKTOK_HANDLE}") { onOpen(KvCopy.TIKTOK_URL) }
            }
        }
    }
}

@Composable
private fun SpillPill(u: Float, text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    BasicText(
        text.uppercase(),
        style = TextStyle(
            fontFamily = ARCHIVO, fontWeight = FontWeight.Medium, fontSize = spx(10f * u), lineHeight = spx(10f * u),
            letterSpacing = .1f.em, color = Color.White
        ),
        maxLines = 1, softWrap = false,
        modifier = Modifier
            .border(1.dp, Color.White.copy(alpha = .7f), shape)
            .graphicsLayer { clip = true; this.shape = shape }
            .clickable(onClick = onClick)
            .padding(horizontal = (22f * u).dp, vertical = (11f * u).dp)
    )
}

@Composable
private fun KvCard(c: KvCopy.Card, u: Float, first: Boolean, s: () -> Float) {
    val cob = LocalAccent.current
    Column(
        Modifier
            .width((250f * u).dp)
            .drawBehind {
                if (!first) drawRect(Color.White.copy(alpha = .12f), Offset.Zero, Size(1.dp.toPx(), size.height))
            }
            .padding(horizontal = (30f * u).dp)
    ) {
        SfIcon(c.symbol, contentDescription = null, tint = Color.White, size = (38f * u).dp)
        Column(Modifier.padding(top = (22f * u).dp).sweepText(cob, s)) {
            val hs = TextStyle(
                fontFamily = ANTON, fontSize = spx(26f * u), lineHeight = spx(26f * u * 1.05f), color = Color.White
            )
            BasicText(c.l1.uppercase(), style = hs, maxLines = 1, softWrap = false)
            BasicText(c.l2.uppercase(), style = hs, maxLines = 1, softWrap = false)
        }
        BasicText(
            c.body,
            style = TextStyle(
                fontFamily = ARCHIVO, fontSize = spx(13f * u), lineHeight = spx(13f * u * 1.5f), color = Color.White
            ),
            modifier = Modifier.padding(top = (14f * u).dp).sweepText(cob, s)
        )
    }
}
