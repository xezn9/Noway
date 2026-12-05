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
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * انيميشن التبديل بين الداكن والفاتح (دائرة تتوسع):
 *  1) نلتقط صورة للشاشة الحالية بالضبط (PixelCopy، يلتقط حتى الزجاج والـ blur والشيدرز)
 *  2) نبدّل الثيم تحت الصورة
 *  3) الصورة القديمة تنثقب بدائرة تكبر من مكان الزر لين تغطي الشاشة، فيظهر الثيم الجديد من تحتها
 *
 * الاستعمال: LocalThemeReveal.current?.start(window, origin) { settings.updateDarkMode(v) }
 */
class ThemeRevealState {
    internal var snapshot by mutableStateOf<ImageBitmap?>(null)
        private set
    internal var origin by mutableStateOf(Offset.Zero)
        private set

    private var capturing = false

    val running: Boolean get() = snapshot != null || capturing

    /**
     * يبدّل الثيم بالانيميشن. apply هو اللي يغيّر الثيم فعلياً، ويُستدعى مرة وحدة دايماً
     * (حتى لو فشل الالتقاط، يبدّل بدون انيميشن).
     */
    fun start(window: Window, origin: Offset, apply: () -> Unit) {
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
                    this.origin = origin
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
        progress.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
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
        val o = state.origin
        // أبعد زاوية عن نقطة البداية = نصف القطر اللي يغطي الشاشة كلها
        val maxR = max(
            max(hypot(o.x, o.y), hypot(size.width - o.x, o.y)),
            max(hypot(o.x, size.height - o.y), hypot(size.width - o.x, size.height - o.y))
        )
        drawCircle(
            color = Color.Black,
            radius = maxR * progress.value,
            center = o,
            blendMode = BlendMode.Clear
        )
    }
}
