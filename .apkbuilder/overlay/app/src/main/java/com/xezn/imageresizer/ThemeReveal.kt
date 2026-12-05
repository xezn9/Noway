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
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * انيميشن التبديل بين الداكن والفاتح (تلاشي بنقاط من الأعلى للأسفل):
 *  1) نلتقط صورة للشاشة الحالية بالضبط (PixelCopy، يلتقط حتى الزجاج والـ blur والشيدرز)
 *  2) نبدّل الثيم تحت الصورة
 *  3) خط يمشي من فوق لتحت، وعليه تنفتح ثقوب دائرية (نقاط) بشبكة متداخلة، تكبر لين تلتحم،
 *     فالصورة القديمة تتلاشى نقاط نقاط ويظهر الثيم الجديد من تحتها
 *
 * الاستعمال: LocalThemeReveal.current?.start(window) { settings.updateDarkMode(v) }
 */
class ThemeRevealState {
    internal var snapshot by mutableStateOf<ImageBitmap?>(null)
        private set

    private var capturing = false

    val running: Boolean get() = snapshot != null || capturing

    /**
     * يبدّل الثيم بالانيميشن. apply هو اللي يغيّر الثيم فعلياً، ويُستدعى مرة وحدة دايماً
     * (حتى لو فشل الالتقاط، يبدّل بدون انيميشن).
     */
    fun start(window: Window, apply: () -> Unit) {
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

/** تُرسم فوق كل شي (حتى الشريط السفلي) طول مدة الانيميشن فقط */
@Composable
fun ThemeRevealOverlay(state: ThemeRevealState) {
    val snap = state.snapshot ?: return
    val progress = remember(snap) { Animatable(0f) }
    LaunchedEffect(snap) {
        progress.animateTo(1f, tween(1100, easing = CubicBezierEasing(0.45f, 0f, 0.25f, 1f)))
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
        val s = 15.dp.toPx()          // المسافة بين مراكز النقاط
        val rowStep = s * 0.866f      // صفوف متداخلة (شبكة سداسية) عشان التحام النقاط يغطي كل شي
        val fullR = s * 0.62f         // نصف قطر يكفي إن النقاط تلتحم وتمسح الصورة تماماً
        val band = h * 0.45f          // عرض منطقة الانتقال: النقاط تكبر تدريجياً على هالمسافة
        val front = progress.value * (h + band)   // الخط اللي ينزل من فوق لتحت
        val rows = (h / rowStep).toInt() + 2

        // درجة كل صف: 0 = ما بدأ، 1 = اكتمل. تقل كل ما نزلنا، فالصفوف العليا تكتمل أول
        fun rowT(i: Int): Float = ((front - i * rowStep) / band).coerceIn(0f, 1f)

        var firstPartial = rows
        for (i in 0 until rows) {
            if (rowT(i) < 1f) {
                firstPartial = i
                break
            }
        }
        // الصفوف المكتملة تنمسح بمستطيل واحد (أسرع من آلاف النقاط)
        val clearRows = max(0, firstPartial - 2)
        if (clearRows > 0) {
            drawRect(
                color = Color.Black,
                topLeft = Offset.Zero,
                size = Size(w, clearRows * rowStep),
                blendMode = BlendMode.Clear
            )
        }
        // باقي الصفوف: نقاط بحجم يكبر حسب درجة الصف
        for (i in clearRows until rows) {
            val t = rowT(i)
            if (t <= 0f) break
            val smooth = t * t * (3f - 2f * t)
            val d = 2f * fullR * smooth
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
                color = Color.Black,
                strokeWidth = d,
                cap = StrokeCap.Round,
                blendMode = BlendMode.Clear
            )
        }
    }
}
