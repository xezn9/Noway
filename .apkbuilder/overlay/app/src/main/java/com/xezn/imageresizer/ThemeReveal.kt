package com.xezn.imageresizer

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * انيميشن التبديل بين الداكن والفاتح (موجة نقاط من الأعلى للأسفل):
 *  1) نلتقط صورة للشاشة الحالية بالضبط (PixelCopy، يلتقط حتى الزجاج والـ blur والشيدرز)
 *  2) نعرض الصورة فوق كل شي، وبعد ما تنرسم أول مرة نبدّل الثيم تحتها (إطار مستقل عن الالتقاط)
 *  3) ننتظر كم إطار لين تخلص إعادة التركيب الثقيلة، وبعدها بس نشغّل الموجة (عشان الهتكة ما تاكل من وقت الانيميشن)
 *  4) موجة تنزل من فوق لتحت، وكل صف نقاط يمر بثلاث مراحل: النقاط تكبر وتغطي الصورة القديمة بلون الوضع الجديد
 *     لين تلتحم، تثبت لحظة، وبعدين تصغر وتختفي فيظهر الثيم الجديد تحتها
 *
 * تحسينات الأداء عن النسخة السابقة:
 *  - ما عاد في طبقة Offscreen بحجم الشاشة ولا BlendMode.Clear: الصورة القديمة تنرسم بس من خط المسح لتحت.
 *  - النقاط تنرسم بـ FloatArray + Paint واحد يُعاد استعماله (كان ينشئ ArrayList<Offset> لكل صف بكل إطار = ضغط على الـ GC).
 *  - تبديل الثيم (إعادة تركيب كل الواجهة) ما عاد يصير بنفس إطار الالتقاط.
 *
 * الاستعمال: LocalThemeReveal.current?.start(window, toDark = v) { settings.updateDarkMode(v) }
 */
class ThemeRevealState {
    internal var snapshot by mutableStateOf<ImageBitmap?>(null)
        private set

    private var capturing = false

    /** تبديل الثيم المؤجل: يُنفَّذ مرة وحدة، وآخر طلب يفوز لو الزر انضغط أكثر من مرة */
    private var pending: (() -> Unit)? = null

    /** لون النقاط = لون خلفية الوضع الجديد (يتحدد في start) */
    internal var coverColor by mutableStateOf(Color.Black)
        private set

    val running: Boolean get() = snapshot != null || capturing

    /** الصورة القديمة معروضة فوق الشاشة (الخلفية المتحركة تتوقف طول هالفترة) */
    val overlayVisible: Boolean get() = snapshot != null

    /**
     * يبدّل الثيم بالانيميشن. apply هو اللي يغيّر الثيم فعلياً، ويُستدعى مرة وحدة دايماً
     * (حتى لو فشل الالتقاط، يبدّل بدون انيميشن).
     */
    fun start(window: Window, toDark: Boolean, apply: () -> Unit) {
        coverColor = if (toDark) Color(0xFF000000) else Color(0xFFF4F4F7)
        if (running) {
            // لسا ما بُدّل الثيم (ينتظر الالتقاط أو أول إطار): آخر طلب يحل محل القديم، وإلا نبدّل مباشرة
            if (pending != null) pending = apply else apply()
            return
        }
        val decor = window.decorView
        val w = decor.width
        val h = decor.height
        if (w <= 0 || h <= 0) {
            apply()
            return
        }
        capturing = true
        pending = apply
        val bmp = try {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        } catch (_: Throwable) {
            capturing = false
            flush()
            return
        }
        try {
            PixelCopy.request(window, bmp, { result ->
                capturing = false
                if (result == PixelCopy.SUCCESS) {
                    // الصورة القديمة تظهر فوق؛ الـ overlay هو اللي يبدّل الثيم بعد أول إطار يرسمها
                    snapshot = bmp.asImageBitmap()
                } else {
                    bmp.recycle()
                    flush()
                }
            }, Handler(Looper.getMainLooper()))
        } catch (_: Throwable) {
            capturing = false
            bmp.recycle()
            flush()
        }
    }

    /** ينفّذ تبديل الثيم المؤجل (لو موجود) */
    internal fun flush() {
        val p = pending
        pending = null
        p?.invoke()
    }

    internal fun finish() {
        flush()
        snapshot = null
    }
}

val LocalThemeReveal = staticCompositionLocalOf<ThemeRevealState?> { null }

internal fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** 0 → 1 بسلاسة (smoothstep) */
private fun smooth01(k: Float): Float {
    val t = k.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * حجم النقطة (من 0 إلى 1) حسب مرحلة الصف u (0 = وصلته الموجة، 1 = خلصت منه):
 * تكبر في أول 40%، تثبت كاملة (ملتحمة) بين 40% و60%، وتصغر في آخر 40%.
 */
private fun dotSize(u: Float): Float = when {
    u <= 0f || u >= 1f -> 0f
    u < 0.4f -> smooth01(u / 0.4f)
    u <= 0.6f -> 1f
    else -> smooth01((1f - u) / 0.4f)
}

/** تُرسم فوق كل شي (حتى الشريط السفلي) طول مدة الانيميشن فقط */
@Composable
fun ThemeRevealOverlay(state: ThemeRevealState) {
    val snap = state.snapshot ?: return
    val cover = state.coverColor
    val progress = remember(snap) { Animatable(0f) }
    LaunchedEffect(snap) {
        // 1) أول إطار يرسم الصورة القديمة فقط (مطابقة للشاشة، فما يبين أي تغيير)
        withFrameNanos { }
        // 2) هسه نبدّل الثيم تحت الصورة. هذا الإطار ثقيل (إعادة تركيب كل الواجهة)
        state.flush()
        // 3) ننتظر لين يستقر الأداء قبل ما نشغّل ساعة الانيميشن، وإلا الموجة تقفز لقدام بعد الهتكة
        repeat(3) { withFrameNanos { } }
        progress.animateTo(1f, tween(1500, easing = CubicBezierEasing(0.35f, 0f, 0.3f, 1f)))
        state.finish()
    }

    // Paint واحد ومصفوفة نقاط وحدة تنعاد كل إطار (بدون تخصيص ذاكرة داخل الرسم)
    val dotPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
        }
    }
    val pts = remember { FloatArray(4096) }

    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val wi = w.roundToInt()
        val hi = h.roundToInt()
        val s = 11.dp.toPx()          // المسافة بين مراكز النقاط
        val rowStep = s * 0.866f      // صفوف متداخلة (شبكة سداسية) عشان التحام النقاط يغطي كل شي
        val fullD = 2f * s * 0.62f    // قطر يكفي إن النقاط تلتحم وتغطي كل شي
        val band = h * 0.40f          // ارتفاع الموجة: صفوف تكبر ثم تصغر على هالمسافة
        val front = progress.value * (h + band)   // الخط اللي ينزل من فوق لتحت
        val rows = (h / rowStep).toInt() + 2

        // مرحلة الصف: 0 = ما وصلته الموجة، 1 = عدّت عليه. الصفوف العليا تبدأ وتخلص أول
        fun rowU(i: Int): Float = (front - i * rowStep) / band

        // 1) الصورة القديمة تنرسم بس تحت خط المسح (النقاط فوق الخط ملتحمة وتغطي المسح).
        //    نفس نتيجة Clear القديمة بس بدون طبقة Offscreen بحجم الشاشة.
        val clearTo = floor((front - 0.5f * band) / rowStep).toInt()
        val clearH = if (clearTo >= 0) {
            (clearTo.coerceAtMost(rows) * rowStep + s * 0.6f).coerceAtMost(h)
        } else 0f
        val y0 = clearH.roundToInt().coerceIn(0, hi)
        if (y0 < hi) {
            val k = snap.height.toFloat() / h
            val srcY = (y0 * k).roundToInt().coerceIn(0, snap.height - 1)
            drawImage(
                image = snap,
                srcOffset = IntOffset(0, srcY),
                srcSize = IntSize(snap.width, snap.height - srcY),
                dstOffset = IntOffset(0, y0),
                dstSize = IntSize(wi, hi - y0),
                filterQuality = FilterQuality.None
            )
        }

        // 2) الصفوف اللي نقاطها بأقصى حجم (ملتحمة) = مستطيل واحد بلون الوضع الجديد (أسرع من آلاف النقاط)
        val plateauA = max(0, ceil((front - 0.6f * band) / rowStep).toInt())
        val plateauB = min(rows, floor((front - 0.4f * band) / rowStep).toInt())
        if (plateauB >= plateauA) {
            drawRect(
                color = cover,
                topLeft = Offset(0f, plateauA * rowStep),
                size = Size(w, (plateauB - plateauA) * rowStep)
            )
        }

        // 3) باقي الصفوف: نقاط بلون الوضع الجديد، تكبر قبل الالتحام وتصغر بعده
        val lo = max(0, floor((front - band) / rowStep).toInt())
        val hiRow = min(rows, ceil(front / rowStep).toInt())
        dotPaint.color = cover.toArgb()
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            for (i in lo..hiRow) {
                if (i in plateauA..plateauB) continue
                val d = fullD * dotSize(rowU(i))
                if (d < 0.5f) continue
                val y = i * rowStep
                var x = (if (i % 2 == 1) s / 2f else 0f) - s
                var n = 0
                while (x <= w + s && n + 2 <= pts.size) {
                    pts[n] = x
                    pts[n + 1] = y
                    n += 2
                    x += s
                }
                dotPaint.strokeWidth = d
                nc.drawPoints(pts, 0, n, dotPaint)
            }
        }
    }
}
