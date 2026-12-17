package com.xezn.imageresizer.liquid

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ComposeShader
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.animation.PathInterpolator
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.cos

/**
 * تحويل حرفي لـ LiveBackground.java من HyperSpring إلى Kotlin (نفس الكود ونفس القيم).
 *
 * Fondo de las páginas de la app: negro puro con una rejilla de puntos muy tenue, como las webs
 * de estudios y herramientas (Vercel, Linear…). Sin colores ni degradados: el color se reserva para
 * lo que está encendido.
 *
 * التغييرات الوحيدة عن الأصل:
 *  - litColor / dotColor صارت parameters (الأصل كان CORAL وأبيض ثابتين) عشان تمشي مع لون التطبيق والوضع الفاتح.
 *  - touch() تستقبل (action, x, y) بدل MotionEvent لأن Compose ما يعطينا MotionEvent.
 *  - startDrift() / stopDrift() public بدل attachTo(View) لأن ما فيه View نربطها فيه.
 */
class LiveBackground private constructor(
    private val base: Int,
    private val dp: Float,
    dim: Int,
    private val reactive: Boolean,
    litColor: Int,
    dotColor: Int,
    /** 0 = نقاط، 1 = شبكة (مربعات)، 2 = توهج (كتل ضوء ناعمة متحركة بألوان متدرجة من لون التطبيق) */
    private val pattern: Int = 0
) : Drawable() {

    private val dots = Paint()

    /** ألوان الخلفية المتوهجة (3 درجات من لون التطبيق) + هل القاعدة داكنة */
    private val aurora: IntArray = if (pattern == PATTERN_AURORA) auroraPalette(litColor) else IntArray(0)
    private val darkBase = (dotColor and 0xFFFFFF) == 0xFFFFFF
    private val orbPaint = Paint()

    /**
     * Solo en las de portada: bajo el dedo, los puntos se encienden del color de acento en un
     * círculo que se apaga hacia fuera, y al soltar se apagan poco a poco. Es la misma rejilla de
     * puntos (más gruesos y de color) recortada por un degradado circular: un solo rectángulo.
     */
    private val lit = Paint()
    private var litDots: BitmapShader? = null
    private var gx = 0f
    private var gy = 0f
    private var glow = 0f
    private var fade: ValueAnimator? = null
    private var fadeGoal = 0f

    /** Onda de la entrada de la app: centro, radio y fuerza (0 = apagada). */
    private var wx = 0f
    private var wy = 0f
    private var wr = 0f
    private var wa = 0f
    private val wave = Paint()

    init {
        if (pattern == PATTERN_AURORA) {
            // لا نقاط ولا خطوط: الرسم كله بـ drawAurora()
        } else if (pattern == PATTERN_GRID) {
            // خلفية شبكية (ورق مربعات): بلاطة فيها خطين رفيعين (علوي ويساري) والتكرار يكمّل المربعات الصغيرة.
            // الخطوط تشتعل بلون التطبيق تحت الإصبع وبالأضواء المتحركة، مثل النقاط بالضبط.
            val cell = max(8, (20 * dp).roundToInt())
            val line = max(1, (0.55f * dp).roundToInt())
            dots.shader = BitmapShader(
                gridTile(cell, line, (dim shl 24) or (dotColor and 0xFFFFFF)),
                Shader.TileMode.REPEAT, Shader.TileMode.REPEAT
            )
            litDots = BitmapShader(
                gridTile(cell, line + 1, litColor),
                Shader.TileMode.REPEAT, Shader.TileMode.REPEAT
            )
        } else {
            // Una baldosa con un punto en medio; el shader la repite por toda la pantalla.
            val cell = max(8, (22 * dp).roundToInt())
            val b = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = (dim shl 24) or (dotColor and 0xFFFFFF)
            c.drawCircle(cell / 2f, cell / 2f, max(1f, 0.9f * dp), p)
            dots.shader = BitmapShader(b, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            run {
                val l = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888)
                p.color = litColor
                Canvas(l).drawCircle(cell / 2f, cell / 2f, max(1.5f, 1.7f * dp), p)
                litDots = BitmapShader(l, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            }
        }
    }

    /** بلاطة مربعة فيها خط أفقي بأعلاها وخط عمودي بيسارها (بدون تداخل بالزاوية عشان ما يزيد الشفافية هناك). */
    private fun gridTile(cell: Int, line: Int, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(cell, cell, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val gp = Paint()
        gp.color = color
        cv.drawRect(0f, 0f, cell.toFloat(), line.toFloat(), gp)
        cv.drawRect(0f, line.toFloat(), line.toFloat(), cell.toFloat(), gp)
        return bmp
    }

    /**
     * Se le pasan los toques de la página (coordenadas de la vista): mientras el dedo
     * está puesto, el círculo de puntos encendidos lo sigue; al soltar, se apaga.
     */
    fun touch(action: Int, x: Float, y: Float) {
        if (!reactive || !ValueAnimator.areAnimatorsEnabled()) return
        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                gx = x
                gy = y
                fadeTo(1f, 220)
                invalidateSelf()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> fadeTo(0f, 700)
            else -> {}
        }
    }

    private fun fadeTo(to: Float, ms: Long) {
        if (to == fadeGoal) return                         // ya va (o está) ahí
        fadeGoal = to
        fade?.cancel()
        val a = ValueAnimator.ofFloat(glow, to)
        a.duration = ms
        a.interpolator = POWER3_OUT
        a.addUpdateListener {
            glow = it.animatedValue as Float
            invalidateSelf()
        }
        a.start()
        fade = a
    }

    /**
     * Un anillo de puntos de color que se abre desde (x, y) hasta el radio r: la onda que
     * recorre la página al abrir la app. alpha 0 la apaga.
     */
    fun wave(x: Float, y: Float, r: Float, alpha: Float) {
        wx = x
        wy = y
        wr = r
        wa = alpha
        invalidateSelf()
    }

    // ---------------------------------------------------------------- fondo vivo

    /**
     * Páginas principales: dos luces muy suaves recorren la rejilla despacio, encendiendo los
     * puntos por donde pasan (como un foco que barre una pared de LEDs). Siguen curvas de
     * Lissajous con periodos que no encajan entre sí (31 s y 23 s), así que el dibujo no se repite
     * a la vista. Son dos círculos con el mismo shader de puntos de color que el dedo: barato.
     */
    private var ambient = false
    private var drift: ValueAnimator? = null
    private var clock = 0f                                 // segundos desde que empezó la deriva
    private val amb = Paint()

    fun startDrift() {
        if (!ambient) return
        if (!ValueAnimator.areAnimatorsEnabled()) return
        if (drift?.isRunning == true) return
        val t0 = SystemClock.uptimeMillis() - (clock * 1000).roundToInt()
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 1000
        a.repeatCount = ValueAnimator.INFINITE
        a.addUpdateListener {
            clock = (SystemClock.uptimeMillis() - t0) / 1000f
            invalidateSelf()
        }
        a.start()
        drift = a
    }

    fun stopDrift() {
        drift?.cancel()
    }

    /** Una luz: centro (x, y), radio y fuerza (0-1). */
    private fun light(canvas: Canvas, x: Float, y: Float, r: Float, a: Float) {
        val shader = litDots ?: return
        val mask = RadialGradient(
            x, y, r,
            intArrayOf(0xFF000000.toInt(), 0x66000000, 0x00000000),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        amb.shader = ComposeShader(mask, shader, PorterDuff.Mode.SRC_IN)
        amb.alpha = (255 * a).roundToInt()
        canvas.drawCircle(x, y, r, amb)
    }

    private fun drawAmbient(canvas: Canvas, b: Rect) {
        if (litDots == null || b.isEmpty) return
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        val t = clock
        val p1 = 2 * Math.PI * t / 31.0
        val p2 = 2 * Math.PI * t / 23.0
        // Luz 1: arriba, por detrás del título. Luz 2: más abajo, más pequeña y más tenue.
        val x1 = w * (0.5f + 0.38f * sin(p1).toFloat())
        val y1 = h * (0.22f + 0.12f * sin(2 * p1 + 0.7).toFloat())
        val x2 = w * (0.5f + 0.42f * cos(p2 * 1.3).toFloat())
        val y2 = h * (0.68f + 0.16f * sin(p2).toFloat())
        // Respiran despacio: nunca del todo apagadas ni fuertes (el color es para lo encendido).
        val a1 = 0.30f + 0.10f * sin(2 * Math.PI * t / 7.0).toFloat()
        val a2 = 0.20f + 0.08f * sin(2 * Math.PI * t / 9.0 + 1.3).toFloat()
        // Entran poco a poco al abrir la página.
        val inn = min(1f, t / 1.6f)
        light(canvas, x1, y1, 190f * dp, a1 * inn)
        light(canvas, x2, y2, 150f * dp, a2 * inn)
    }

    /** كتلة ضوء ناعمة: دائرة بتدرج شعاعي من لون كثيف بالمركز إلى شفاف بالأطراف (نفس RGB عشان ما تطلع حواف رمادية). */
    private fun orb(canvas: Canvas, x: Float, y: Float, r: Float, color: Int, a: Float) {
        val alpha = (255 * a.coerceIn(0f, 1f)).roundToInt()
        if (alpha <= 0) return
        val rgb = color and 0xFFFFFF
        orbPaint.shader = RadialGradient(
            x, y, r,
            intArrayOf((alpha shl 24) or rgb, (((alpha * 0.4f).roundToInt()) shl 24) or rgb, rgb),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(x, y, r, orbPaint)
    }

    /**
     * الخلفية المتوهجة: ثلاث كتل ضوء كبيرة بدرجات لون التطبيق (الأساسي + مائل لجهة + مائل للجهة الثانية)
     * تتحرك ببطء على مسارات ما تتكرر بسرعة (29 و37 و41 ثانية)، وتتنفس بالشفافية. تحت الإصبع تطلع كتلة
     * أصغر وأسطع بلون التطبيق تتبع اللمس وتنطفئ بعد الرفع.
     */
    private fun drawAurora(canvas: Canvas, b: Rect) {
        if (b.isEmpty) return
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        val t = clock
        val tau = 2.0 * Math.PI
        val inn = if (ValueAnimator.areAnimatorsEnabled()) min(1f, 0.25f + t / 1.5f) else 1f
        val k = (if (darkBase) 1f else 0.8f) * inn
        val big = max(w, h * 0.55f)
        orb(
            canvas,
            w * (0.30f + 0.28f * sin(tau * t / 29.0).toFloat()),
            h * (0.17f + 0.09f * sin(tau * t / 23.0 + 1.0).toFloat()),
            big * 0.95f, aurora[0], 0.46f * k * (1f + 0.12f * sin(tau * t / 8.0).toFloat())
        )
        orb(
            canvas,
            w * (0.78f + 0.20f * cos(tau * t / 37.0).toFloat()),
            h * (0.48f + 0.14f * sin(tau * t / 31.0).toFloat()),
            big * 0.80f, aurora[1], 0.36f * k * (1f + 0.12f * sin(tau * t / 10.0 + 2.0).toFloat())
        )
        orb(
            canvas,
            w * (0.32f + 0.30f * sin(tau * t / 41.0 + 2.0).toFloat()),
            h * (0.82f + 0.09f * cos(tau * t / 27.0).toFloat()),
            big * 0.85f, aurora[2], 0.32f * k * (1f + 0.12f * sin(tau * t / 9.0 + 4.0).toFloat())
        )
        if (glow > 0.01f) orb(canvas, gx, gy, 170f * dp, aurora[0], 0.55f * glow * (if (darkBase) 1f else 0.8f))
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        canvas.drawColor(base)
        if (pattern == PATTERN_AURORA) {
            drawAurora(canvas, b)
            return
        }
        canvas.drawRect(b, dots)
        if (ambient) drawAmbient(canvas, b)
        val shader = litDots
        if (glow > 0.01f && shader != null) {
            val r = 120f * dp
            val mask = RadialGradient(gx, gy, r, 0xFF000000.toInt(), 0x00000000, Shader.TileMode.CLAMP)
            lit.shader = ComposeShader(mask, shader, PorterDuff.Mode.SRC_IN)
            lit.alpha = (255 * glow).roundToInt()
            canvas.drawCircle(gx, gy, r, lit)
        }
        if (wa > 0.01f && wr > 1f && shader != null) {
            // Banda de ~90 dp detrás del frente de la onda: delante, nada; en el frente, coral
            // fuerte; detrás se apaga poco a poco (como una estela).
            val band = 90f * dp
            val outer = wr + 6f * dp
            val inn = max(0f, (wr - band) / outer)
            val mid = wr / outer
            val ring = RadialGradient(
                wx, wy, outer,
                intArrayOf(0x00000000, 0x00000000, 0xFF000000.toInt(), 0x00000000),
                floatArrayOf(0f, inn, mid, 1f),
                Shader.TileMode.CLAMP
            )
            wave.shader = ComposeShader(ring, shader, PorterDuff.Mode.SRC_IN)
            wave.alpha = (255 * min(1f, wa)).roundToInt()
            canvas.drawCircle(wx, wy, outer, wave)
        }
    }

    override fun setAlpha(alpha: Int) {}

    override fun setColorFilter(cf: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE

    companion object {
        /** Motion.POWER3_OUT de HyperSpring. */
        private val POWER3_OUT = PathInterpolator(0.215f, 0.61f, 0.355f, 1f)

        /** Fondo normal de las páginas. */
        fun dots(base: Int, dp: Float, litColor: Int, dotColor: Int): LiveBackground =
            LiveBackground(base, dp, 0x1A, false, litColor, dotColor)

        /** Fondo de las pantallas «de portada»: los puntos algo más marcados. */
        fun hero(base: Int, dp: Float, litColor: Int, dotColor: Int): LiveBackground =
            LiveBackground(base, dp, 0x2A, true, litColor, dotColor)

        /** Igual que [dots], pero con las luces que se mueven solas (páginas principales). */
        const val PATTERN_DOTS = 0
        const val PATTERN_GRID = 1
        const val PATTERN_AURORA = 2

        fun ambient(base: Int, dp: Float, hero: Boolean, litColor: Int, dotColor: Int, pattern: Int = PATTERN_DOTS): LiveBackground {
            val b = LiveBackground(base, dp, if (hero) 0x2A else 0x1A, true, litColor, dotColor, pattern)
            b.ambient = true
            return b
        }
    }
}

/** ثلاث درجات لون للخلفية المتوهجة من لون التطبيق: الأصلي، مائل +38°، مائل -42° (بإشباع وسطوع كافيين). */
fun auroraPalette(accent: Int): IntArray {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(accent, hsv)
    val s = hsv[1].coerceIn(0.55f, 1f)
    val v = hsv[2].coerceIn(0.85f, 1f)
    fun hue(d: Float) = android.graphics.Color.HSVToColor(floatArrayOf((hsv[0] + d + 360f) % 360f, s, v))
    return intArrayOf(hue(0f), hue(38f), hue(-42f))
}

// =====================================================================
// ربط الـ Drawable بـ Compose (هذا الجزء الوحيد الجديد)
// =====================================================================

/** ينشئ الخلفية حسب الوضع (داكن = أسود + نقاط بيضاء، فاتح = أبيض + نقاط سوداء) ويشغّل الحركة. */
@Composable
fun rememberLiveBackground(
    dark: Boolean,
    accent: Color,
    style: Int = 1,                        // نمط الخلفية: 0/1 نقاط (0 = سادة وما تنرسم)، 2 شبكية، 3 متوهجة
    paused: () -> Boolean = { false }
): LiveBackground {
    val density = LocalDensity.current.density
    val litColor = accent.toArgb()
    val pattern = when (style) {
        2 -> LiveBackground.PATTERN_GRID
        3 -> LiveBackground.PATTERN_AURORA
        else -> LiveBackground.PATTERN_DOTS
    }
    val bg = remember(dark, litColor, density, pattern) {
        LiveBackground.ambient(
            base = if (dark) 0xFF000000.toInt() else 0xFFF4F4F7.toInt(),
            dp = density,
            hero = false,                    // true = نقاط أوضح (0x2A بدل 0x1A)
            litColor = litColor,
            dotColor = if (dark) 0xFFFFFFFF.toInt() else 0xFF000000.toInt(),
            pattern = pattern
        )
    }
    // الحركة تتوقف طول انيميشن تبديل الثيم (الشاشة مغطاة بصورة، والحركة تحتها تاكل من ميزانية الإطار).
    // نقرأ الـ state داخل snapshotFlow عشان ما نعمل إعادة تركيب لـ App كله.
    val pausedNow by rememberUpdatedState(paused)
    LaunchedEffect(bg) {
        snapshotFlow { pausedNow() }.collect { p ->
            if (p) bg.stopDrift() else bg.startDrift()
        }
    }
    DisposableEffect(bg) {
        onDispose { bg.stopDrift() }
    }
    return bg
}

/** يرسم الـ Drawable ويعيد الرسم كل ما طلب invalidateSelf(). */
@Composable
fun LiveBackgroundLayer(bg: LiveBackground, modifier: Modifier = Modifier) {
    var tick by remember(bg) { mutableIntStateOf(0) }
    // Drawable يحتفظ بالـ callback بـ WeakReference، فنخليه داخل remember عشان ما يُحذف
    val callback = remember(bg) {
        object : Drawable.Callback {
            override fun invalidateDrawable(who: Drawable) {
                tick++
            }

            override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) {}
            override fun unscheduleDrawable(who: Drawable, what: Runnable) {}
        }
    }
    DisposableEffect(bg) {
        bg.callback = callback
        onDispose { bg.callback = null }
    }
    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                tick                                                   // قراءة الـ state عشان يعيد الرسم
                bg.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                drawIntoCanvas { bg.draw(it.nativeCanvas) }
            }
    )
}

/** يمرر اللمس للخلفية (بدون ما يستهلكه) عشان النقاط تشتعل تحت الإصبع. */
fun Modifier.liveBackgroundTouch(bg: LiveBackground): Modifier = this.pointerInput(bg) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val c = event.changes.firstOrNull() ?: continue
            when {
                c.pressed && !c.previousPressed -> bg.touch(MotionEvent.ACTION_DOWN, c.position.x, c.position.y)
                c.pressed -> bg.touch(MotionEvent.ACTION_MOVE, c.position.x, c.position.y)
                c.previousPressed -> bg.touch(MotionEvent.ACTION_UP, c.position.x, c.position.y)
            }
        }
    }
}
