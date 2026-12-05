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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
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
 *  2) نبدّل الثيم تحت الصورة
 *  3) موجة تنزل من فوق لتحت، وكل صف نقاط يمر بثلاث مراحل: النقاط تكبر وتغطي الصورة القديمة بلون الوضع الجديد
 *     (أسود للداكن، أبيض مائل للرمادي للفاتح) لين تلتحم، تثبت لحظة، وبعدين تصغر وتختفي فيظهر الثيم الجديد تحتها
 *
 * الاستعمال: LocalThemeReveal.current?.start(window, toDark = v) { settings.updateDarkMode(v) }
 */
class ThemeRevealState {
    internal var snapshot by mutableStateOf<ImageBitmap?>(null)
        private set

    private var capturing = false

    /** لون النقاط = لون خلفية الوضع الجديد (يتحدد في start) */
    internal var coverColor by mutableStateOf(Color.Black)
        private set

    val running: Boolean get() = snapshot != null || capturing

    /**
     * يبدّل الثيم بالانيميشن. apply هو اللي يغيّر الثيم فعلياً، ويُستدعى مرة وحدة دايماً
     * (حتى لو فشل الالتقاط، يبدّل بدون انيميشن).
     */
    fun start(window: Window, toDark: Boolean, apply: () -> Unit) {
        coverColor = if (toDark) Color(0xFF000000) else Color(0xFFF4F4F7)
        if (running) {
            apply()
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
        val bmp = try {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        } catch (_: Throwable) {
            capturing = false
            apply()
            return
        }
        try {
            PixelCopy.request(window, bmp, { result ->
                capturing = false
                if (result == PixelCopy.SUCCESS) {
                    // نفس اللحظة: الصورة القديمة فوق، والثيم الجديد تحتها (يتركّبون بنفس الإطار)
                    snapshot = bmp.asImageBitmap()
                } else {
                    bmp.recycle()
                }
                apply()
            }, Handler(Looper.getMainLooper()))
        } catch (_: Throwable) {
            capturing = false
            bmp.recycle()
            apply()
        }
    }

    internal fun finish() {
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
        progress.animateTo(1f, tween(1500, easing = CubicBezierEasing(0.35f, 0f, 0.3f, 1f)))
        state.finish()
    }

    Canvas(
        Modifier
            .fillMaxSize()
            // طبقة مستقلة، عشان BlendMode.Clear يثقب الصورة بس وما يمسح اللي تحتها
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    ) {
        drawImage(
            image = snap,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(snap.width, snap.height),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
        )

        val w = size.width
        val h = size.height
        val s = 11.dp.toPx()          // المسافة بين مراكز النقاط (أصغر من قبل)
        val rowStep = s * 0.866f      // صفوف متداخلة (شبكة سداسية) عشان التحام النقاط يغطي كل شي
        val fullD = 2f * s * 0.62f    // قطر يكفي إن النقاط تلتحم وتغطي كل شي
        val band = h * 0.40f          // ارتفاع الموجة: صفوف تكبر ثم تصغر على هالمسافة
        val front = progress.value * (h + band)   // الخط اللي ينزل من فوق لتحت
        val rows = (h / rowStep).toInt() + 2

        // مرحلة الصف: 0 = ما وصلته الموجة، 1 = عدّت عليه. الصفوف العليا تبدأ وتخلص أول
        fun rowU(i: Int): Float = (front - i * rowStep) / band

        // 1) الصورة القديمة تنمسح من الأعلى للصف اللي وصل لنص مرحلته (النقاط حينها ملتحمة وتغطي المسح)
        val clearTo = floor((front - 0.5f * band) / rowStep).toInt()
        if (clearTo >= 0) {
            drawRect(
                color = Color.Black,
                topLeft = Offset.Zero,
                size = Size(w, (clearTo.coerceAtMost(rows) * rowStep + s * 0.6f).coerceAtMost(h)),
                blendMode = BlendMode.Clear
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
        val hi = min(rows, ceil(front / rowStep).toInt())
        for (i in lo..hi) {
            if (i in plateauA..plateauB) continue
            val d = fullD * dotSize(rowU(i))
            if (d < 0.5f) continue
            val y = i * rowStep
            var x = (if (i % 2 == 1) s / 2f else 0f) - s
            val pts = ArrayList<Offset>()
            while (x <= w + s) {
                pts.add(Offset(x, y))
                x += s
            }
            drawPoints(
                points = pts,
                pointMode = PointMode.Points,
                color = cover,
                strokeWidth = d,
                cap = StrokeCap.Round
            )
        }
    }
}
