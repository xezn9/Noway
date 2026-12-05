package com.xezn.imageresizer

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * واجهة "تواصل" بتصميم Saltwake (saltwake.html): ورقة بيج + إطار أسود مدوّر + موجات مرسومة بخط أسود
 * + سفينة تطلع على الموج + قبطان وصندوق ونخلة وشجيرات من الصور الثلاث.
 * هذا نقل مباشر لنسخة الـ portrait من السكربت (نفس الأرقام ونفس منحنيات الحركة)، والحالة النهائية p=1 هي "Rules of the crew".
 * كل الأرقام بوحدات المشهد (800 × 1500) وتتكبّر/تتصغّر حسب حجم الشاشة.
 */

private val PAPER = Color(0xFFE6E0CF)
private val LINE = Color(0xFF16130E)
private val INK = Color(0xFF201C15)
private val BAND = Color(0xFFD7D2C2)
private val BAND2 = Color(0xFFDCD7C7)
private val PILL_BG = Color(0xFFECE7D8)
private val CLOUD = Color(0xFFD3CEBE)

private val LALEZAR = FontFamily(Font(R.font.sw_lalezar))
private val GOUDY = FontFamily(Font(R.font.sw_goudy))

private const val LW = 800f
private const val LH = 1500f
private const val SHEET_W = 2048f
private const val SHEET_H = 1360f

/* ---------------- منحنيات الحركة (نفس السكربت) ---------------- */
private fun clamp01(v: Float) = if (v < 0f) 0f else if (v > 1f) 1f else v
private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
private fun seg(p: Float, a: Float, b: Float) = clamp01((p - a) / (b - a))
private fun easeIO(k: Float) = if (k < 0.5f) 4f * k * k * k else 1f - (-2f * k + 2f).pow(3) / 2f
private fun easeOut(k: Float) = 1f - (1f - k).pow(3)
private fun easeBack(k: Float) = 1f + 2.4f * (k - 1f).pow(3) + 1.4f * (k - 1f).pow(2)

/* ---------------- الموجات ---------------- */
private class Wave(
    val dy: Float, val a: Float, val k: Float, val v: Float, val ph: Float,
    val fill: Color? = null, val s0: Float = 0f, val s1: Float = 1f
)

private val BACK = listOf(
    Wave(-100f, 20f, 1.5f, 0.9f, 0f, BAND),
    Wave(-52f, 23f, 1.9f, 1.15f, 1.7f, PAPER)
)
private val SWELL = Wave(0f, 25f, 1.7f, 1.3f, 3.1f, BAND2)
private val FRONT = listOf(
    SWELL,
    Wave(26f, 18f, 2.4f, 1f, 4.4f, null, 0.06f, 0.44f),
    Wave(48f, 22f, 1.45f, 1.4f, 0.6f, PAPER),
    Wave(76f, 15f, 2.1f, 1.2f, 5.1f, null, 0.52f, 0.97f),
    Wave(104f, 24f, 1.8f, 1.25f, 2.2f, PAPER),
    Wave(130f, 14f, 2.7f, 1f, 1.1f, null, 0f, 0.62f),
    Wave(158f, 20f, 1.6f, 1.1f, 3.8f)
)

// LAY.port.wave
private const val WAVE_Y0 = 1300f
private const val WAVE_Y1 = 430f
private const val WAVE_GAP1 = 0.7f

private fun yAt(l: Wave, x: Float, t: Float, p: Float): Float {
    val base = mix(WAVE_Y0, WAVE_Y1, p) + l.dy * mix(1f, WAVE_GAP1, p)
    val a = l.a * mix(1f, 0.72f, p)
    val f = (2.0 * PI / 1100.0).toFloat() * l.k * (1f - 0.35f * p)
    return base +
        a * sin(f * x + t * l.v + l.ph) +
        a * 0.45f * sin(f * 2.3f * x - t * l.v * 0.7f + l.ph * 1.7f)
}

private val WAVE_STROKE = Stroke(width = 3.2f, cap = StrokeCap.Round)

private fun DrawScope.drawWaves(
    path: Path, layers: List<Wave>, t: Float, p: Float, x0: Float, x1: Float, bottom: Float
) {
    for (l in layers) {
        val a = x0 + l.s0 * (x1 - x0)
        val b = x0 + l.s1 * (x1 - x0)
        path.rewind()
        var x = a
        var first = true
        while (true) {
            val xx = if (x > b) b else x
            val y = yAt(l, xx, t, p)
            if (first) {
                path.moveTo(xx, y)
                first = false
            } else {
                path.lineTo(xx, y)
            }
            if (xx >= b) break
            x += 22f
        }
        val fill = l.fill
        if (fill != null) {
            path.lineTo(b, bottom)
            path.lineTo(a, bottom)
            path.close()
            drawPath(path, fill)
        }
        drawPath(path, LINE, style = WAVE_STROKE)
    }
}

/* ---------------- رسم صورة من الشيت مع دوران حول نقطة ---------------- */
private fun DrawScope.sprite(
    img: ImageBitmap,
    sheetW: Float, sheetH: Float,
    bx: Float, by: Float, bw: Float, bh: Float,
    left: Float, top: Float, width: Float,
    tx: Float = 0f, ty: Float = 0f, rot: Float = 0f,
    pivX: Float = 0.5f, pivY: Float = 1f,
    clipPoly: Path? = null
) {
    val kx = img.width / sheetW
    val ky = img.height / sheetH
    val srcX = (bx * kx).roundToInt()
    val srcY = (by * ky).roundToInt()
    val srcW = (bw * kx).roundToInt().coerceAtLeast(1)
    val srcH = (bh * ky).roundToInt().coerceAtLeast(1)
    val height = width * bh / bw
    withTransform({
        translate(tx, ty)
        if (rot != 0f) rotate(rot, Offset(left + width * pivX, top + height * pivY))
        translate(left, top)
        scale(width / srcW, height / srcH, Offset.Zero)
    }) {
        if (clipPoly != null) {
            clipPath(clipPoly) {
                drawImage(
                    img, IntOffset(srcX, srcY), IntSize(srcW, srcH),
                    IntOffset.Zero, IntSize(srcW, srcH), filterQuality = FilterQuality.Medium
                )
            }
        } else {
            drawImage(
                img, IntOffset(srcX, srcY), IntSize(srcW, srcH),
                IntOffset.Zero, IntSize(srcW, srcH), filterQuality = FilterQuality.Medium
            )
        }
    }
}

/* ظل سعف النخل اللي يتحرك فوق الشاشة (canvas#shade) */
private val FRONDS = arrayOf(
    floatArrayOf(-10f, 26f, 38f, -8f, 8f),
    floatArrayOf(-8f, 46f, 58f, -2f, 5f),
    floatArrayOf(-10f, 62f, 74f, 6f, 4f),
    floatArrayOf(14f, 78f, 96f, 16f, 4f),
    floatArrayOf(40f, 82f, 118f, 22f, 3f),
    floatArrayOf(78f, 80f, 140f, 34f, 5f),
    floatArrayOf(-12f, 74f, 22f, 56f, 6f)
)

private fun makeShade(): ImageBitmap {
    val bmp = android.graphics.Bitmap.createBitmap(64, 36, android.graphics.Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(bmp)
    c.scale(0.5f, 0.5f)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeCap = android.graphics.Paint.Cap.ROUND
        color = android.graphics.Color.argb(235, 100, 94, 78)
    }
    for (f in FRONDS) {
        paint.strokeWidth = f[4]
        val path = android.graphics.Path()
        path.moveTo(f[0], f[1])
        path.quadTo((f[0] + f[2]) / 2f + 6f, (f[1] + f[3]) / 2f + 8f, f[2], f[3])
        c.drawPath(path, paint)
    }
    return bmp.asImageBitmap()
}

/* ---------------- الزر (pill) بستايل Saltwake ---------------- */
@Composable
private fun SaltPill(
    S: Float,
    p: State<Float>,
    from: Float,
    to: Float,
    ticks: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val press by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "pill-press"
    )
    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val k = seg(p.value, from, to)
                alpha = k
                val sc = mix(0.7f, 1f, easeBack(k))
                scaleX = sc
                scaleY = sc
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { if (p.value > 0.9f) onClick() }
                )
            }
            .graphicsLayer { translationY = press * 3f * S }
            .drawBehind {
                val w = size.width
                val h = size.height
                val r = h / 2f
                val off = mix(7f, 4f, press) * S
                val bw = 3f * S
                // الخط الثاني تحت الزر (box-shadow المزدوج)
                drawRoundRect(
                    LINE, Offset(-2f * S, off - 2f * S), Size(w + 4f * S, h + 4f * S),
                    CornerRadius(r + 2f * S)
                )
                drawRoundRect(
                    PAPER, Offset(1f * S, off + 1f * S), Size(w - 2f * S, h - 2f * S),
                    CornerRadius(r - 1f * S)
                )
                // الزر نفسه
                drawRoundRect(PILL_BG, Offset.Zero, size, CornerRadius(r))
                drawRoundRect(
                    LINE, Offset(bw / 2f, bw / 2f), Size(w - bw, h - bw),
                    CornerRadius(r - bw / 2f), style = Stroke(bw)
                )
                if (ticks) {
                    fun tick(lx: Float, ty: Float, tw: Float, deg: Float) {
                        val l = lx * S
                        val tp = ty * S
                        val ww = tw * S
                        val th = 4f * S
                        withTransform({ rotate(deg, Offset(l + ww / 2f, tp + th / 2f)) }) {
                            drawRoundRect(LINE, Offset(l, tp), Size(ww, th), CornerRadius(th / 2f))
                        }
                    }
                    tick(-30f, -15f, 22f, 24f)
                    tick(-16f, -23f, 13f, 58f)
                    tick(w / S + 8f, -15f, 22f, -30f)
                }
            }
    ) {
        content()
    }
}

/* ---------------- الشاشة ---------------- */
@Composable
fun SaltwakeContact(revealBase: Int, onOpen: (String) -> Unit) {
    val ship = ImageBitmap.imageResource(R.drawable.sw_ship)
    val captain = ImageBitmap.imageResource(R.drawable.sw_captain)
    val plants = ImageBitmap.imageResource(R.drawable.sw_plants)
    val shade = remember { makeShade() }
    val cloudPath = remember {
        PathParser()
            .parsePathString("M0 79c14-3 26-3 38-10-4-16 10-30 30-26 6-22 42-34 62-16 16-12 42-6 50 14 10-2 18 2 22 8 24 22 66 26 98 30z")
            .toPath()
    }
    val wavePath = remember { Path() }

    // t = الوقت بالثواني (للموج)، p = تقدّم المشهد من 0 (سفينة كبيرة) إلى 1 (القبطان والنص)
    val tState = remember { mutableFloatStateOf(0f) }
    val pState = remember { mutableFloatStateOf(0f) }
    // وضع الحركة: 0 = حركة الدخول (بالوقت)، 1 = الإصبع يسحب (p يتبع الإصبع مباشرة)، 2 = نابض يوصّل p للقرصان/السفينة بعد رفع الإصبع، 3 = استقرار
    // motion[0] = الوضع، motion[1] = سرعة p (وحدة/ثانية) وقت النابض
    val motion: FloatArray = remember { floatArrayOf(0f, 0f) }
    val target: FloatArray = remember { floatArrayOf(1f) }
    // المسافة (px) اللي لازم يسحبها الإصبع حتى يروح p من 0 إلى 1 (تنحسب من ارتفاع الشاشة)
    val range: FloatArray = remember { floatArrayOf(1000f) }

    val dragState = rememberDraggableState { dy ->
        // سحب لأعلى (dy سالب) = p يزيد = القرصان، سحب لأسفل = p ينقص = السفينة
        motion[0] = 1f
        pState.floatValue = (pState.floatValue - dy / range[0]).coerceIn(0f, 1f)
    }

    LaunchedEffect(Unit) {
        delay(revealBase.toLong())
        var start = -1L
        var last = -1L
        while (true) {
            androidx.compose.runtime.withFrameNanos { now ->
                if (start < 0L) {
                    start = now
                    last = now
                }
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 1f / 30f)
                last = now
                val ms = (now - start) / 1_000_000f
                tState.floatValue = ms / 1000f
                when (motion[0].toInt()) {
                    0 -> pState.floatValue = easeIO(seg(ms, 0f, 2100f))
                    2 -> {
                        // نابض شبه حرج: يكمّل بسرعة الإصبع ويستقر على الهدف
                        val k = 140f
                        val c = 2f * sqrt(k) * 0.85f
                        var p = pState.floatValue
                        var v = motion[1]
                        var rem = dt
                        while (rem > 0f) {
                            val h = if (rem < 1f / 240f) rem else 1f / 240f
                            v += (k * (target[0] - p) - c * v) * h
                            p += v * h
                            rem -= h
                        }
                        p = p.coerceIn(0f, 1f)
                        if (abs(p - target[0]) < 0.0005f && abs(v) < 0.01f) {
                            p = target[0]
                            v = 0f
                            motion[0] = 3f
                        }
                        motion[1] = v
                        pState.floatValue = p
                    }
                }
            }
        }
    }

    // قص النخلة: polygon(0 0,100% 0,100% 61%,46% 61%,46% 100%,0 100%)
    val palmClip = remember(plants) {
        val w = (910f * plants.width / SHEET_W).roundToInt().toFloat()
        val h = (1284f * plants.height / SHEET_H).roundToInt().toFloat()
        Path().apply {
            moveTo(0f, 0f)
            lineTo(w, 0f)
            lineTo(w, h * 0.61f)
            lineTo(w * 0.46f, h * 0.61f)
            lineTo(w * 0.46f, h)
            lineTo(0f, h)
            close()
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(PAPER)
            .draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                onDragStarted = {
                    motion[0] = 1f
                    motion[1] = 0f
                },
                onDragStopped = { velocity ->
                    // السرعة تنحوّل لوحدة p/ثانية، وبعدها نتوقع وين راح يوصل ونختار أقرب هدف
                    val vp = (-velocity / range[0]).coerceIn(-6f, 6f)
                    target[0] = if (pState.floatValue + vp * 0.18f > 0.5f) 1f else 0f
                    motion[1] = vp
                    motion[0] = 2f
                }
            )
    ) {
        val density = LocalDensity.current
        val dp1 = density.density
        val W = constraints.maxWidth.toFloat()
        val H = constraints.maxHeight.toFloat()
        range[0] = H * 0.8f

        // الإطار الأسود: يترك شريط الحالة فوق، والشريط السفلي يبقى داخله
        val fl = 10f * dp1
        val fr = W - 10f * dp1
        val ft = WindowInsets.statusBars.getTop(density) + 4f * dp1
        val fb = H - (WindowInsets.navigationBars.getBottom(density) + 8f * dp1)
        val fw = fr - fl
        val fh = fb - ft
        val radius = 30f * dp1
        val borderW = 5f * dp1

        val S = min(fw / LW, fh / LH)
        val DW = fw / S
        val DH = fh / S
        val DX = (DW - LW) / 2f
        val DY = (DH - LH) / 2f

        val frameClip = remember(fl, ft, fr, fb) {
            Path().apply { addRoundRect(RoundRect(fl, ft, fr, fb, CornerRadius(radius, radius))) }
        }

        // المشهد
        Canvas(Modifier.fillMaxSize()) {
            val t = tState.floatValue
            val p = pState.floatValue
            clipPath(frameClip) {
                withTransform({
                    translate(fl + DX * S, ft + DY * S)
                    scale(S, S, Offset.Zero)
                }) {
                    val x0 = -DX - 20f
                    val x1 = LW + DX + 20f
                    val bottom = LH + DY + 40f

                    // غيمة
                    val cloudAlpha = 1f - seg(p, 0.3f, 0.7f)
                    if (cloudAlpha > 0.01f) {
                        val m = LW + 700f
                        val cx = (((LW * 0.72f - t * 16f) % m) + m) % m - 400f
                        withTransform({ translate(cx, 110f) }) {
                            drawPath(cloudPath, CLOUD, alpha = cloudAlpha)
                        }
                    }

                    drawWaves(wavePath, BACK, t, p, x0, x1, bottom)

                    // السفينة تركب الموج
                    val sw = mix(620f, 150f, p)
                    val sx = mix(420f, 640f, p)
                    val sh = sw * ship.height / ship.width
                    val wy = yAt(SWELL, sx, t, p)
                    val slope = (yAt(SWELL, sx + 90f, t, p) - yAt(SWELL, sx - 90f, t, p)) / 180f
                    val shipRot = Math.toDegrees(atan(slope).toDouble()).toFloat() * 0.75f
                    sprite(
                        ship, ship.width.toFloat(), ship.height.toFloat(),
                        0f, 0f, ship.width.toFloat(), ship.height.toFloat(),
                        left = sx - sw / 2f, top = wy + sw * 0.05f - sh, width = sw,
                        rot = shipRot, pivX = 0.5f, pivY = 1f
                    )

                    drawWaves(wavePath, FRONT, t, p, x0, x1, bottom)

                    // النخلة والقبطان والصندوق والشجيرات
                    val e = easeIO(seg(p, 0.04f, 0.92f))
                    sprite(
                        plants, SHEET_W, SHEET_H, 19f, 32f, 910f, 1284f,
                        left = -150f, top = -60f, width = 560f,
                        tx = mix(-560f - 80f, 0f, e), ty = mix(-170f, 0f, e),
                        rot = sin(t * 0.8f) * 0.7f, pivX = 0.22f, pivY = 1f,
                        clipPoly = palmClip
                    )
                    sprite(
                        captain, SHEET_W, SHEET_H, 34f, 153f, 1246f, 1074f,
                        left = 20f, top = 440f, width = 600f,
                        tx = mix(-600f - 160f, 0f, e),
                        rot = sin(t * 1.1f) * 0.5f * p, pivX = 0.45f, pivY = 1f
                    )
                    sprite(
                        captain, SHEET_W, SHEET_H, 1475f, 830f, 446f, 392f,
                        left = 560f, top = 830f, width = 190f,
                        tx = mix(-190f - 720f, 0f, e), ty = mix(120f, 0f, e)
                    )
                    val b = easeOut(seg(p, 0.5f, 1f))
                    sprite(
                        plants, SHEET_W, SHEET_H, 515f, 820f, 860f, 496f,
                        left = -40f, top = 1330f, width = 520f, ty = mix(340f, 0f, b)
                    )
                    sprite(
                        plants, SHEET_W, SHEET_H, 1528f, 908f, 499f, 405f,
                        left = 570f, top = 1340f, width = 260f, ty = mix(300f, 0f, b)
                    )
                }
            }
        }

        // النص والأزرار
        fun dpU(v: Float): Dp = with(density) { (v * S).toDp() }
        fun spU(v: Float): TextUnit = with(density) { (v * S).toSp() }

        // الكتلة تنثبت من تحت: فوق الشريط السفلي مباشرة (ارتفاعه ~84dp) مع فراغ يكفي ظل الزر
        val navBottom = WindowInsets.navigationBars.getBottom(density).toFloat()
        val leftPx = fl + (DX + 64f) * S
        val rightPx = W - (fl + (DX + 744f) * S)

        Column(
            Modifier
                .fillMaxSize()
                .absolutePadding(
                    left = with(density) { leftPx.toDp() },
                    right = with(density) { rightPx.toDp() },
                    bottom = with(density) { (navBottom + 112f * dp1).toDp() }
                ),
            verticalArrangement = Arrangement.Bottom
        ) {
            Text(
                "تواصل",
                style = TextStyle(
                    fontFamily = LALEZAR, fontSize = spU(100f), lineHeight = spU(108f),
                    color = INK, textAlign = TextAlign.Start
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val hk = seg(pState.floatValue, 0.42f, 0.82f)
                        alpha = hk * hk
                        translationY = mix(70f, 0f, easeOut(hk)) * S
                    }
            )
            Spacer(Modifier.height(dpU(8f)))
            Text(
                "تابعني على حساباتي",
                style = TextStyle(
                    fontFamily = LALEZAR, fontSize = spU(30f), lineHeight = spU(44f),
                    color = INK.copy(alpha = 0.78f), textAlign = TextAlign.Start
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val pk = seg(pState.floatValue, 0.76f, 0.92f)
                        alpha = pk
                        translationY = mix(16f, 0f, pk) * S
                    }
            )
            Spacer(Modifier.height(dpU(30f)))

            ContactPill(
                S = S, p = pState, from = 0.86f, to = 0.97f, ticks = true,
                iconRes = R.drawable.ic_tab_contact, label = "تيليجرام", handle = "@xezn9",
                onClick = { onOpen("https://t.me/xezn9") }
            )
            Spacer(Modifier.height(dpU(34f)))
            ContactPill(
                S = S, p = pState, from = 0.90f, to = 1f, ticks = false,
                iconRes = R.drawable.ic_row_note, label = "تيك توك", handle = "@xezn99",
                onClick = { onOpen("https://www.tiktok.com/@xezn99") }
            )
        }

        // ظل السعف + الإطار الأسود فوق كل شي
        Canvas(Modifier.fillMaxSize()) {
            val t = tState.floatValue
            clipPath(frameClip) {
                val rw = fw * 1.24f
                val rh = fh * 1.24f
                val cx = fl + fw / 2f
                val cy = ft + fh / 2f
                withTransform({
                    translate(sin(t * 0.35f) * 0.022f * rw, cos(t * 0.27f) * 0.016f * rh)
                    rotate(sin(t * 0.22f) * 0.8f, Offset(cx, cy))
                }) {
                    drawImage(
                        shade,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(shade.width, shade.height),
                        dstOffset = IntOffset((cx - rw / 2f).roundToInt(), (cy - rh / 2f).roundToInt()),
                        dstSize = IntSize(rw.roundToInt(), rh.roundToInt()),
                        alpha = 0.26f,
                        filterQuality = FilterQuality.High
                    )
                }
            }
            drawRoundRect(
                LINE,
                topLeft = Offset(fl + borderW / 2f, ft + borderW / 2f),
                size = Size(fw - borderW, fh - borderW),
                cornerRadius = CornerRadius(radius - borderW / 2f),
                style = Stroke(width = borderW)
            )
        }
    }
}

@Composable
private fun ContactPill(
    S: Float,
    p: State<Float>,
    from: Float,
    to: Float,
    ticks: Boolean,
    iconRes: Int,
    label: String,
    handle: String,
    onClick: () -> Unit
) {
    val density = LocalDensity.current
    fun dpU(v: Float): Dp = with(density) { (v * S).toDp() }
    fun spU(v: Float): TextUnit = with(density) { (v * S).toSp() }

    SaltPill(S, p, from, to, ticks, onClick) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = dpU(40f), vertical = dpU(18f)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(dpU(16f))
            ) {
                Image(
                    painterResource(iconRes), contentDescription = null,
                    colorFilter = ColorFilter.tint(INK),
                    modifier = Modifier.size(dpU(40f))
                )
                Text(
                    label,
                    style = TextStyle(fontFamily = LALEZAR, fontSize = spU(38f), lineHeight = spU(46f), color = INK)
                )
            }
            // LRM قبل الـ @ حتى يبقى @xezn9 وما ينقلب إلى xezn9@ داخل نص عربي
            Text(
                "\u200E$handle",
                style = TextStyle(fontFamily = GOUDY, fontSize = spU(34f), lineHeight = spU(46f), color = INK)
            )
        }
    }
}
