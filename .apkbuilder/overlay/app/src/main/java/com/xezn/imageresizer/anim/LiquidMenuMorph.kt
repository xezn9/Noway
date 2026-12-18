@file:Suppress("MagicNumber")

package com.xezn.imageresizer.anim

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.drawBackdrop
import io.github.neoruaa.glasmio.glass.render.effects.blur
import io.github.neoruaa.glasmio.glass.render.effects.lens
import io.github.neoruaa.glasmio.glass.render.effects.vibrancy
import io.github.neoruaa.glasmio.glass.render.highlight.Highlight
import io.github.neoruaa.glasmio.glass.render.shadow.Shadow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/*
 * LiquidMenuMorph.kt (نسخة المشروع - المطوّرة: ضغط متكرر قابل للمقاطعة)
 * ------------------------------------------------------------------
 * الجزء الأول (من "Timeline constants" إلى gooEffect) هو نفس ملف LiquidMenuMorph.kt المطوّر حرفياً بدون أي
 * تعديل في الأرقام أو المنحنيات أو الـ goo (الفرق الوحيد: Phase/Frame/Residual/Ghost صارت internal،
 * وحافة الزجاج بعد الدمج تبقى مخفية لأن النص ما عنده حافة وهو مغلق).
 * الانيميشن المطوّر: الضغط في أي لحظة يقلب الحركة من نفس النقطة (فتح <-> إغلاق) بدون قفزة
 * (residual يذوب بـ 50ms) والبرعم يذوب 60ms لما يرجع الفتح.
 * الجزء الثاني (Adapter) يربطه بالنص/القائمة داخل التطبيق.
 */

// ---------------------------------------------------------------------------
// Timeline constants (seconds)
// ---------------------------------------------------------------------------
private const val OPEN_T = 0.80f   // press -> fully settled
private const val CLOSE_T = 0.60f  // close start -> pill settled

private const val REF_W = 1080f
private const val CARD_W = 750f
private const val CARD_H = 1293f

// re-tap tuning (من الملف المطوّر)
private const val TAU = 0.05f             // residual decay (s)
private const val GHOST_T = 0.06f         // close -> open: the pill bud fades out in this time (s)
private const val END_FADE = 0.05f        // closing: the residual fades out before the body is removed (s)
private const val MIN_REVERSE_T = 0.118f  // opening: earlier than this the pill is still being pressed
private const val BODY_GONE_T = 0.283f    // closing: the body is removed at this time

private val BodyColor = Color(0xFF1F1F1F)
private val Yellow = Color(0xFFE2AD08)
private val ButtonColor = Color(0xFF1E1E1E)
private val RedColor = Color(0xFFFD3F42)
private val SubGray = Color(0xFF8E8E93)
private val DividerColor = Color(0xFF3C3C3C)

private val REST_PILL = floatArrayOf(216f, 156f, 517f, 288f)
private val FINAL_BODY = floatArrayOf(24f, 156f, 774f, 1449f)

// ---------------------------------------------------------------------------
// Measured keyframes.  Row layout is documented above each table.
// ---------------------------------------------------------------------------

/** OPEN card bounds: [t, left, top, right, bottom] */
private val OPEN_BOX = Track(
    arrayOf(
        // FIX: the pill itself morphs into the original droplet (208 x 237 ref px) – no separate cap.
        floatArrayOf(0.084f, 232f, 163f, 498f, 292f),   // = pressed pill (same rect as OPEN_PILL @0.084)
        floatArrayOf(0.118f, 212f, 312f, 421f, 549f),   // = original droplet, exact size (same time as the video)
        floatArrayOf(0.136f, 173f, 345f, 490f, 740f),
        floatArrayOf(0.163f, 139f, 368f, 552f, 924f),
        floatArrayOf(0.176f, 111f, 373f, 607f, 1088f),
        floatArrayOf(0.217f, 66f, 337f, 693f, 1331f),
        floatArrayOf(0.252f, 39f, 269f, 746f, 1459f),
        floatArrayOf(0.268f, 30f, 238f, 763f, 1490f),
        floatArrayOf(0.295f, 21f, 190f, 781f, 1511f),
        floatArrayOf(0.318f, 18f, 173f, 785f, 1510f),
        floatArrayOf(0.334f, 17f, 153f, 787f, 1497f),
        floatArrayOf(0.352f, 18f, 148f, 786f, 1489f),
        floatArrayOf(0.369f, 19f, 145f, 785f, 1481f),
        floatArrayOf(0.385f, 20f, 145f, 783f, 1473f),
        floatArrayOf(0.404f, 20f, 145f, 781f, 1467f),
        floatArrayOf(0.418f, 21f, 146f, 779f, 1462f),
        floatArrayOf(0.438f, 22f, 147f, 778f, 1457f),
        floatArrayOf(0.453f, 23f, 149f, 777f, 1454f),
        floatArrayOf(0.469f, 23f, 150f, 776f, 1451f),
        floatArrayOf(0.486f, 24f, 151f, 775f, 1450f),
        floatArrayOf(0.504f, 24f, 153f, 774f, 1449f),
        floatArrayOf(0.519f, 24f, 154f, 774f, 1448f),
        floatArrayOf(0.553f, 25f, 155f, 773f, 1448f),
        floatArrayOf(0.587f, 25f, 156f, 773f, 1448f),
        floatArrayOf(0.654f, 25f, 156f, 773f, 1449f),
        floatArrayOf(0.738f, 24f, 156f, 774f, 1449f),
        floatArrayOf(0.800f, 24f, 156f, 774f, 1449f),
    )
)

/** OPEN corner radius (clamped to half of the smaller side): [t, radius] */
private val OPEN_R = Track(
    arrayOf(
        floatArrayOf(0.084f, 66f),      // pill radius (half height) -> droplet
        floatArrayOf(0.118f, 400f),
        floatArrayOf(0.217f, 340f),
        floatArrayOf(0.252f, 310f),
        floatArrayOf(0.268f, 274f),
        floatArrayOf(0.295f, 202f),
        floatArrayOf(0.318f, 178f),
        floatArrayOf(0.334f, 138f),
        floatArrayOf(0.385f, 98f),
        floatArrayOf(0.453f, 90f),
        floatArrayOf(0.550f, 94f),
        floatArrayOf(0.800f, 94f),
    )
)

/** OPEN menu content: [t, blurSigma, alpha, scale] (scale is about the card centre) */
private val OPEN_CONTENT = Track(
    arrayOf(
        floatArrayOf(0.118f, 28f, 0.00f, 1.100f),
        floatArrayOf(0.136f, 26f, 0.25f, 1.100f),
        floatArrayOf(0.163f, 22f, 0.40f, 1.100f),
        floatArrayOf(0.176f, 20f, 0.45f, 1.090f),
        floatArrayOf(0.217f, 13f, 0.75f, 1.080f),
        floatArrayOf(0.252f, 8f, 0.90f, 1.080f),
        floatArrayOf(0.268f, 5.5f, 0.96f, 1.075f),
        floatArrayOf(0.295f, 3.5f, 1.00f, 1.070f),
        floatArrayOf(0.318f, 2.2f, 1.00f, 1.060f),
        floatArrayOf(0.334f, 1.0f, 1.00f, 1.035f),
        floatArrayOf(0.352f, 0f, 1.00f, 1.020f),
        floatArrayOf(0.369f, 0f, 1.00f, 1.012f),
        floatArrayOf(0.385f, 0f, 1.00f, 1.010f),
        floatArrayOf(0.418f, 0f, 1.00f, 1.007f),
        floatArrayOf(0.453f, 0f, 1.00f, 1.003f),
        floatArrayOf(0.500f, 0f, 1.00f, 1.000f),
        floatArrayOf(0.800f, 0f, 1.00f, 1.000f),
    )
)

/** OPEN pill (press + squash): [t, left, top, right, bottom, gray(0..255), contentAlpha, alpha] */
private val OPEN_PILL = Track(
    arrayOf(
        floatArrayOf(0.000f, 216f, 156f, 517f, 288f, 31f, 1.00f, 1f),
        floatArrayOf(0.025f, 216f, 156f, 517f, 288f, 43f, 1.00f, 1f),
        floatArrayOf(0.040f, 216f, 156f, 517f, 288f, 60f, 0.90f, 1f),
        floatArrayOf(0.066f, 216f, 156f, 517f, 288f, 87f, 0.75f, 1f),
        floatArrayOf(0.084f, 232f, 163f, 498f, 292f, 86f, 0.45f, 1f),
        floatArrayOf(0.098f, 232f, 163f, 498f, 292f, 86f, 0.00f, 1f),   // icons are gone, body takes over at 0.084
    )
)

/** CLOSE card bounds: [t, left, top, right, bottom] */
private val CLOSE_BOX = Track(
    arrayOf(
        floatArrayOf(0.000f, 24f, 156f, 774f, 1449f),
        floatArrayOf(0.016f, 29f, 203f, 764f, 1460f),
        floatArrayOf(0.032f, 42f, 276f, 739f, 1442f),
        floatArrayOf(0.066f, 61f, 332f, 704f, 1375f),
        floatArrayOf(0.082f, 81f, 364f, 664f, 1271f),
        floatArrayOf(0.100f, 126f, 370f, 578f, 1016f),
        floatArrayOf(0.132f, 167f, 330f, 498f, 769f),
        floatArrayOf(0.150f, 185f, 300f, 463f, 663f),
        floatArrayOf(0.166f, 201f, 268f, 432f, 572f),
        floatArrayOf(0.184f, 216f, 236f, 405f, 495f),
        floatArrayOf(0.216f, 238f, 200f, 364f, 381f),
        floatArrayOf(0.234f, 248f, 175f, 345f, 340f),
        floatArrayOf(0.267f, 262f, 150f, 332f, 290f),
        floatArrayOf(0.283f, 281f, 150f, 313f, 262f),   // FIX: tail is fully inside the pill before it is removed (no pop)
    )
)

/** CLOSE corner radius: [t, radius] (clamped to half of the smaller side) */
private val CLOSE_R = Track(
    arrayOf(
        floatArrayOf(0.000f, 94f),
        floatArrayOf(0.016f, 110f),
        floatArrayOf(0.032f, 150f),
        floatArrayOf(0.066f, 230f),
        floatArrayOf(0.082f, 400f),
    )
)

/** CLOSE menu content: [t, blurSigma, alpha, scale] */
private val CLOSE_CONTENT = Track(
    arrayOf(
        floatArrayOf(0.000f, 0.0f, 1.00f, 1.000f),
        floatArrayOf(0.016f, 0.5f, 1.00f, 0.985f),
        floatArrayOf(0.032f, 4.0f, 0.92f, 0.970f),
        floatArrayOf(0.066f, 9.0f, 0.60f, 0.950f),
        floatArrayOf(0.082f, 13f, 0.35f, 0.940f),
        floatArrayOf(0.100f, 16f, 0.12f, 0.930f),
        floatArrayOf(0.120f, 18f, 0.00f, 0.920f),
    )
)

/**
 * CLOSE pill blob that re-forms + overshoots: [t, left, top, right, bottom, alpha]
 * FIX: rows up to 0.267 were re-fitted against the ORIGINAL video frame by frame (goo simulation,
 * IoU ~0.97): the bud is born as a ROUND bud of 70 x 78 ref px (not a flat 97 x 55 pill) and
 * grows into the pill the same way the original does.
 */
private val CLOSE_PILL = Track(
    arrayOf(
        floatArrayOf(0.110f, 323f, 230f, 363f, 270f, 0f),
        floatArrayOf(0.118f, 308f, 209f, 378f, 287f, 1f),   // original bud size, exact
        floatArrayOf(0.132f, 308f, 209f, 378f, 287f, 1f),
        floatArrayOf(0.150f, 277f, 178f, 414f, 306f, 1f),
        floatArrayOf(0.166f, 262f, 160f, 435f, 283f, 1f),
        floatArrayOf(0.184f, 250f, 150f, 454f, 269f, 1f),
        floatArrayOf(0.216f, 234f, 137f, 482f, 261f, 1f),
        floatArrayOf(0.234f, 229f, 134f, 490f, 260f, 1f),
        floatArrayOf(0.267f, 221f, 134f, 504f, 263f, 1f),
        floatArrayOf(0.283f, 221f, 136f, 510f, 273f, 1f),
        floatArrayOf(0.300f, 219f, 138f, 514f, 270f, 1f),
        floatArrayOf(0.316f, 217f, 140f, 516f, 272f, 1f),
        floatArrayOf(0.334f, 216f, 142f, 518f, 275f, 1f),
        floatArrayOf(0.350f, 215f, 144f, 520f, 277f, 1f),
        floatArrayOf(0.367f, 215f, 146f, 520f, 280f, 1f),
        floatArrayOf(0.384f, 215f, 147f, 521f, 281f, 1f),
        floatArrayOf(0.403f, 214f, 149f, 521f, 283f, 1f),
        floatArrayOf(0.417f, 214f, 150f, 521f, 284f, 1f),
        floatArrayOf(0.503f, 215f, 155f, 520f, 288f, 1f),
        floatArrayOf(0.570f, 216f, 156f, 517f, 288f, 1f),
    )
)

/** CLOSE pill icons alpha (dots + share): [t, alpha] – measured from the original (fades in 0.17 -> 0.27) */
private val CLOSE_PILL_CONTENT = Track(
    arrayOf(
        floatArrayOf(0.000f, 0.00f),
        floatArrayOf(0.150f, 0.00f),
        floatArrayOf(0.166f, 0.20f),
        floatArrayOf(0.184f, 0.50f),
        floatArrayOf(0.216f, 0.86f),
        floatArrayOf(0.234f, 0.92f),
        floatArrayOf(0.267f, 1.00f),
        floatArrayOf(0.600f, 1.00f),
    )
)

// ---------------------------------------------------------------------------
// Frame evaluation
// ---------------------------------------------------------------------------

internal enum class Phase { Closed, Opening, Open, Closing }

internal class Frame(
    var body: FloatArray?,      // l, t, r, b (reference px)
    var bodyR: Float,
    var bodyGray: Float,        // body colour 0..255 (the pressed pill is brighter while it morphs into the droplet)
    var pill: FloatArray?,      // l, t, r, b  (also the anchor of the pill icons)
    var pillShape: Boolean,     // draw the pill rect itself? (false while it is morphing as the body)
    var pillGray: Float,
    var pillContent: Float,
    var pillAlpha: Float,
    var iconFixed: Boolean,     // closing: icons keep a FIXED x / size (like the original) and only follow the pill's y
    var menu: FloatArray?,      // sigma, alpha, scale
    var goo: Boolean,
    var rim: Float,
)

/** What the user saw at the instant of a re-tap minus the first frame of the new motion; it decays. */
internal class Residual(
    val v: FloatArray,   // l, t, r, b, radius, sigma, alpha, scale, rim
    val start: Float,    // clock value of the new motion when it started
)

/** The pill bud that was on screen when a closing card is turned back into an opening one. */
internal class Ghost(val rect: FloatArray, val content: Float, val alpha: Float, val start: Float)

private val DEF_CLOSE_CONTENT = floatArrayOf(18f, 0f, 0.92f)
private val DEF_OPEN_CONTENT = floatArrayOf(28f, 0f, 1.10f)

private fun smooth01(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

private fun clampR(r: Float, b: FloatArray) = min(r, min(b[2] - b[0], b[3] - b[1]) / 2f)

internal fun frameFor(phase: Phase, t: Float): Frame = when (phase) {
    Phase.Closed -> Frame(null, 0f, 31f, REST_PILL, true, 31f, 1f, 1f, false, null, false, 1f)

    Phase.Open -> Frame(FINAL_BODY, 94f, 31f, null, false, 31f, 0f, 0f, false, floatArrayOf(0f, 1f, 1f), false, 1f)

    Phase.Opening -> {
        val p = OPEN_PILL.eval(t)
        // FIX: from t = 0.084 the pill IS the body (it morphs pill -> droplet), so there is no cap on top.
        val morph = t >= 0.084f
        val body = if (morph) OPEN_BOX.eval(t) else null
        Frame(
            body = body,
            bodyR = body?.let { clampR(OPEN_R.eval(t)[0], it) } ?: 0f,
            bodyGray = if (morph) 86f + (31f - 86f) * smooth01((t - 0.084f) / (0.118f - 0.084f)) else 31f,
            pill = when {
                !morph -> floatArrayOf(p[0], p[1], p[2], p[3])
                t < 0.098f -> body            // only anchors the fading icons
                else -> null
            },
            pillShape = !morph,
            pillGray = p[4],
            pillContent = p[5],
            pillAlpha = p[6],
            iconFixed = false,
            menu = if (t >= 0.118f) OPEN_CONTENT.eval(t) else null,
            goo = false,
            rim = 1f,
        )
    }

    Phase.Closing -> {
        // FIX: the tail is removed only once it is fully inside the pill (0.283) – no pop.
        val body = if (t < 0.283f) CLOSE_BOX.eval(t) else null
        val pillV = if (t >= 0.110f) CLOSE_PILL.eval(t) else null
        val goo = t in 0.09f..0.30f
        // FIX: the glass rim fades out before the merge and fades back in after it (it used to pop on/off).
        val rim = if (t < 0.283f) (1f - (t - 0.07f) / 0.03f).coerceIn(0f, 1f)
        else 0f   // كان يرجع يطلع (حواف بيضاء) بعد الدمج ثم يذوب مع الـ pill = الومضة؛ الحين يبقى مخفي
        Frame(
            body = body,
            bodyR = body?.let { clampR(CLOSE_R.eval(t)[0], it) } ?: 0f,
            bodyGray = 31f,
            pill = pillV?.let { floatArrayOf(it[0], it[1], it[2], it[3]) },
            pillShape = true,
            pillGray = 31f,
            pillContent = CLOSE_PILL_CONTENT.eval(t)[0],
            pillAlpha = pillV?.get(4) ?: 0f,
            iconFixed = true,
            menu = if (t < 0.12f) CLOSE_CONTENT.eval(t) else null,
            goo = goo,
            rim = rim,
        )
    }
}

/** Time on [track] in [lo, hi] whose card bounds are closest to [target] (l, t, r, b). */
private fun bestMatch(track: Track, lo: Float, hi: Float, target: FloatArray): Float {
    var best = lo
    var bestD = Float.MAX_VALUE
    var t = lo
    while (t <= hi) {
        val b = track.eval(t)
        var d = 0f
        for (i in 0..3) {
            val e = b[i] - target[i]
            d += e * e
        }
        if (d < bestD) {
            bestD = d
            best = t
        }
        t += 0.002f
    }
    return best
}

internal fun makeResidual(now: Frame, newPhase: Phase, t0: Float): Residual {
    val base = frameFor(newPhase, t0)
    val nb = now.body ?: floatArrayOf(0f, 0f, 0f, 0f)
    val bb = base.body ?: nb
    val closing = newPhase == Phase.Closing
    val bm = base.menu ?: (if (closing) DEF_CLOSE_CONTENT else DEF_OPEN_CONTENT)
    val nm = now.menu ?: (if (closing) DEF_OPEN_CONTENT else DEF_CLOSE_CONTENT)
    return Residual(
        floatArrayOf(
            nb[0] - bb[0], nb[1] - bb[1], nb[2] - bb[2], nb[3] - bb[3],
            now.bodyR - base.bodyR,
            nm[0] - bm[0], nm[1] - bm[1], nm[2] - bm[2],
            now.rim - base.rim,
        ),
        t0,
    )
}

/** Adds the decaying residual (re-tap continuity) and the fading pill bud to [fr]. */
internal fun applyOverlay(fr: Frame, phase: Phase, t: Float, res: Residual?, ghost: Ghost?) {
    if (res != null && (phase == Phase.Opening || phase == Phase.Closing)) {
        val end = if (phase == Phase.Closing) smooth01((BODY_GONE_T - t) / END_FADE) else 1f
        val k = exp(-(t - res.start).coerceAtLeast(0f) / TAU) * end
        val r = res.v
        fr.body?.let { b ->
            val nb = FloatArray(4) { b[it] + r[it] * k }
            fr.body = nb
            fr.bodyR = clampR(fr.bodyR + r[4] * k, nb)
        }
        val base = fr.menu ?: (if (phase == Phase.Closing) DEF_CLOSE_CONTENT else DEF_OPEN_CONTENT)
        val sigma = (base[0] + r[5] * k).coerceAtLeast(0f)
        val alpha = (base[1] + r[6] * k).coerceIn(0f, 1f)
        val scale = base[2] + r[7] * k
        fr.menu = if (alpha > 0.003f && fr.body != null) floatArrayOf(sigma, alpha, scale) else null
        fr.rim = (fr.rim + r[8] * k).coerceIn(0f, 1f)
    }
    if (ghost != null && phase == Phase.Opening) {
        val g = ((t - ghost.start) / GHOST_T).coerceIn(0f, 1f)
        if (g < 1f) {
            fr.pill = ghost.rect
            fr.pillShape = true
            fr.pillGray = 31f
            fr.pillAlpha = ghost.alpha * (1f - g)
            fr.pillContent = ghost.content * (1f - g)
            fr.iconFixed = true
            fr.goo = true
        }
    }
}

/** Strength (1 -> 0) of the decaying re-tap residual at clock time [t] (same formula as applyOverlay). */
internal fun residualK(phase: Phase, t: Float, res: Residual?): Float {
    if (res == null || (phase != Phase.Opening && phase != Phase.Closing)) return 0f
    val end = if (phase == Phase.Closing) smooth01((BODY_GONE_T - t) / END_FADE) else 1f
    return exp(-(t - res.start).coerceAtLeast(0f) / TAU) * end
}

/**
 * Monotone cubic Hermite (Fritsch-Carlson / PCHIP) over irregular time stamps.
 * Row = [t, v0, v1, ...]. Keeps the measured overshoot without adding new ones.
 */
private class Track(rows: Array<FloatArray>) {
    private val n = rows.size
    private val ch = rows[0].size - 1
    private val ts = FloatArray(n) { rows[it][0] }
    private val vs = Array(ch) { c -> FloatArray(n) { rows[it][c + 1] } }
    private val ms = Array(ch) { c -> tangents(vs[c]) }

    private fun tangents(v: FloatArray): FloatArray {
        if (n == 1) return FloatArray(1)
        val d = FloatArray(n - 1) { (v[it + 1] - v[it]) / (ts[it + 1] - ts[it]) }
        val s = FloatArray(n)
        s[0] = d[0]
        s[n - 1] = d[n - 2]
        for (i in 1 until n - 1) {
            s[i] = if (d[i - 1] * d[i] <= 0f) {
                0f
            } else {
                val h0 = ts[i] - ts[i - 1]
                val h1 = ts[i + 1] - ts[i]
                val w1 = 2f * h1 + h0
                val w2 = h1 + 2f * h0
                (w1 + w2) / (w1 / d[i - 1] + w2 / d[i])
            }
        }
        return s
    }

    fun eval(t: Float): FloatArray {
        val out = FloatArray(ch)
        if (t <= ts[0]) {
            for (c in 0 until ch) out[c] = vs[c][0]
            return out
        }
        if (t >= ts[n - 1]) {
            for (c in 0 until ch) out[c] = vs[c][n - 1]
            return out
        }
        var i = 0
        while (t > ts[i + 1]) i++
        val h = ts[i + 1] - ts[i]
        val x = (t - ts[i]) / h
        val x2 = x * x
        val x3 = x2 * x
        val h00 = 2f * x3 - 3f * x2 + 1f
        val h10 = x3 - 2f * x2 + x
        val h01 = -2f * x3 + 3f * x2
        val h11 = x3 - x2
        for (c in 0 until ch) {
            out[c] = h00 * vs[c][i] + h10 * h * ms[c][i] + h01 * vs[c][i + 1] + h11 * h * ms[c][i + 1]
        }
        return out
    }
}

private class BoxShape(
    private val l: Float, private val t: Float, private val r: Float, private val b: Float,
    private val radius: Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(l, t, r, b, CornerRadius(radius)))
}

/** Blur -> alpha threshold = metaball ("gooey") merge between the card and the pill. */
@RequiresApi(Build.VERSION_CODES.S)
private fun gooEffect(blurPx: Float): RenderEffect {
    val blur = android.graphics.RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.DECAL)
    val m = ColorMatrix(
        floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            // threshold = 0.5 -> an isolated shape keeps its exact size (the old 9/22 threshold swelled it by ~2px
            // and it "jumped" back when the filter was switched off = the little shake of the button)
            0f, 0f, 0f, 22f, -11f * 255f,
        )
    )
    return android.graphics.RenderEffect
        .createColorFilterEffect(ColorMatrixColorFilter(m), blur)
        .asComposeRenderEffect()
}

// ===========================================================================
// ===========================================================================
//  التكييف (Adapter): نفس الانيميشن بالضبط، لكن بدل الشاشة الكاملة حق الفيديو
//  صار "النص" (القيمة + السهمين) هو الـ pill، ويتحوّل لقطرة ثم لقائمة، وعند
//  الإغلاق ترجع القائمة وتذوب داخل النص مثل الأصل (gooey merge).
//
//  - كل الـ keyframes والتوقيتات والـ PCHIP والـ goo فوق ما انلمست.
//  - الشي الوحيد الجديد: تحويل إحداثيات الفيديو (REST_PILL -> FINAL_BODY)
//    إلى (حدود النص -> حدود القائمة) على كل حافة، فيطلع نفس الشكل بنفس الـ overshoot.
//
//  الاستخدام:
//    1) لفّ التطبيق كله بـ LiquidMenuHost { ... }  (في MainActivity)
//    2) داخل أي صف: LocalLiquidMenu.current?.open(LiquidMenuRequest(...))
// ===========================================================================
// ===========================================================================

/** طلب فتح قائمة: وين النص (بإحداثيات root)، والخيارات، والمحتوى اللي يتحول لقائمة. */
class LiquidMenuRequest(
    val key: Any,
    /** حدود النص + السهمين بإحداثيات root (بدون هوامش) */
    val anchor: Rect,
    val options: () -> List<String> = { emptyList() },
    val selected: () -> Int = { -1 },
    val onSelect: (Int) -> Unit = {},
    /** نفس مظهر النص في الصف بالضبط، يُرسم فوق الـ pill ويذوب مع الحركة */
    val anchorContent: @Composable () -> Unit,
    /**
     * قائمة بمحتوى مخصص (شبكة ألوان، سلايدرات...) بدل قائمة النصوص: [contentSize] حجم القائمة النهائي،
     * و[content] يرسم محتواها (يستقبل دالة الإغلاق). نفس انيميشن LiquidMenuMorph بالضبط.
     */
    val contentSize: DpSize? = null,
    val content: (@Composable (close: () -> Unit) -> Unit)? = null,
    /** سرعة هذي القائمة: أكبر = أبطأ (الافتراضي نفس سرعة باقي القوائم). */
    val timeScale: Float = TIME_SCALE,
    /**
     * زر كامل (بخلفيته) يتحول لقائمة: [anchorContent] يملأ حدود [anchor] كلها بدل نص صغير يلصق بطرف الصف،
     * وهامش الـ pill = [anchorInset] (صفر للزر الكامل عشان الـ pill يطابق الزر بالضبط).
     */
    val anchorFill: Boolean = false,
    val anchorInset: DpSize = DpSize(10.dp, 6.dp),
    /** لون خلفية الزر الكامل: الـ pill والقائمة يستخدمون نفس اللون حتى ما يبين أي فرق وقت التحول. null = لون القوائم العادي. */
    val anchorColor: Color? = null,
    /** القائمة بنفس عرض الزر (بدل عرض أطول خيار). */
    val matchAnchorWidth: Boolean = false,
) {
    /** عدد العناصر اللي تظهر بالتتابع: المحتوى المخصص يطلع ككتلة وحدة. */
    internal val itemCount: Int get() = if (content != null) 1 else options().size
}

/**
 * سرعة التشغيل: 1.0 = سرعة الفيديو الأصلية. أكبر = أبطأ (الأرقام داخل الـ keyframes ما تتغير،
 * بس الوقت الحقيقي اللي يمشي فيه الـ clock يتمدد).
 */
private const val TIME_SCALE = 1.5f

/**
 * كثافة لون القوائم الزجاجية (كل القوائم). نفس لون القائمة القديم بالضبط:
 * 1 = صلب تماماً، وكلما قلّلته تبين الخلفية أكثر من ورا الزجاج.
 */
private const val GLASS_TINT = 0.68f

/** الخيارات الظاهرة وقت قلب الإغلاق إلى فتح: تبدأ من شفافيتها الحالية وتذوب باتجاه حركة الظهور العادية. */
internal class ItemCarry(val c: Float, val start: Float)

class LiquidMenuState(private val scope: CoroutineScope) {
    internal val clock = Animatable(0f)
    internal var phase by mutableStateOf(Phase.Closed)
    internal var request by mutableStateOf<LiquidMenuRequest?>(null)

    // ضغط متكرر (من الملف المطوّر)
    internal var residual by mutableStateOf<Residual?>(null)
    internal var ghost by mutableStateOf<Ghost?>(null)
    /** فتح -> إغلاق: تقدم ظهور كل خيار لحظة الضغطة (يبقى ثابت أثناء الإغلاق). */
    internal var frozenItems by mutableStateOf<FloatArray?>(null)
    /** إغلاق -> فتح: الخيارات ما تقفز، تكمل من شفافيتها الحالية. */
    internal var itemCarry by mutableStateOf<ItemCarry?>(null)
    /** وقت الإغلاق اللي بدأت منه حركة مقلوبة من الفتح (البرعم يطلع بنعومة بعده). */
    internal var fadeFrom by mutableStateOf<Float?>(null)
    private var job: Job? = null

    /** true لما ما فيه قائمة مفتوحة ولا انيميشن شغال (يُقرأ داخل التركيب فيتحدث تلقائياً). */
    val isClosed: Boolean get() = phase == Phase.Closed

    /** مفتاح الصف اللي قائمته شغالة الحين (الصف يخفي نصه الحقيقي وقت الحركة). */
    val activeKey: Any? get() = if (phase == Phase.Closed || !overlayDrawn) null else request?.key

    /**
     * الـ overlay يحتاج فريمين قبل ما يرسم أول مرة (قياس الشاشة). قبل، النص الحقيقي كان يختفي فوراً
     * ويظل الصف فاضي لين يطلع الـ overlay = الاختفاء والرجوع السريع. الحين النص الحقيقي يبقى
     * لين الـ overlay يرسم أول فريم (وفوقه نفس النص بنفس المكان) وبعدها بس ينخفي.
     */
    internal var overlayDrawn by mutableStateOf(false)

    /** تقدم ظهور الخيار i (مع الحمل من قلب الإغلاق إلى فتح). */
    internal fun itemP(t: Float, i: Int, n: Int): Float {
        val p = emergeP(t, i, n)
        val c = itemCarry ?: return p
        return max(p, c.c * exp(-(t - c.start).coerceAtLeast(0f) / TAU))
    }

    /** الفريم الظاهر الحين (المسار + residual الضغط المتكرر + البرعم). */
    private fun currentFrame(): Frame {
        val f = frameFor(phase, clock.value)
        applyOverlay(f, phase, clock.value, residual, ghost)
        return f
    }

    fun open(r: LiquidMenuRequest) {
        if (phase != Phase.Closed) return
        overlayDrawn = false
        request = r
        start(Phase.Opening, 0f, null, null, null, null, null)
    }

    /** إغلاق (رجوع / اختيار خيار): من الوضع المفتوح عادي، ولو انضغط وقت الفتح يقلب الحركة من نفس اللحظة. */
    fun close() {
        if (phase == Phase.Open || phase == Phase.Opening) tap(true)
    }

    /**
     * ضغطة وحدة، تشتغل بكل الحالات حتى وسط الانيميشن (نفس منطق الملف المطوّر).
     * [onPill]: الضغطة على النص/الزر نفسه (مطلوبة بس وقت الإغلاق؛ وقت الفتح أي مكان يقلبه).
     */
    internal fun tap(onPill: Boolean) {
        when (phase) {
            Phase.Closed -> Unit
            Phase.Open -> start(Phase.Closing, 0f, null, null, null, null, null)
            Phase.Opening -> {
                val t = clock.value
                if (t < MIN_REVERSE_T) return              // الزر لسا ينضغط
                val now = currentFrame()
                val nb = now.body ?: return
                val tc = bestMatch(CLOSE_BOX, 0f, BODY_GONE_T, nb)
                val n = request?.itemCount ?: 0
                val frozen = FloatArray(n) { itemP(t, it, n) }
                start(Phase.Closing, tc, makeResidual(now, Phase.Closing, tc), null, frozen, null, tc)
            }
            Phase.Closing -> {
                if (!onPill) return
                val now = currentFrame()
                val nb = now.body
                if (nb == null) {
                    // باقي بس النص (يستقر): فتح جديد عادي
                    start(Phase.Opening, 0f, null, null, null, null, null)
                } else {
                    val to = bestMatch(OPEN_BOX, MIN_REVERSE_T, 0.30f, nb)
                    val p = now.pill
                    val bud = if (p != null && now.pillAlpha > 0.01f) Ghost(p.copyOf(), now.pillContent, now.pillAlpha, to) else null
                    val m = now.menu
                    val carry = if (m != null) ItemCarry(min(m[1], 1f - kotlin.math.sqrt((m[0] / 16f).coerceIn(0f, 1f))).coerceIn(0f, 1f), to) else null
                    start(Phase.Opening, to, makeResidual(now, Phase.Opening, to), bud, null, carry, null)
                }
            }
        }
    }

    /** يشغّل [newPhase] من وقت الـ clock [t0]. أي انيميشن شغال ينلغي. */
    private fun start(
        newPhase: Phase, t0: Float, res: Residual?, gh: Ghost?,
        frozen: FloatArray?, carry: ItemCarry?, fadeStart: Float?,
    ) {
        job?.cancel()
        job = scope.launch {
            clock.snapTo(t0)                       // reset first, then switch phase (no stale frame)
            residual = res
            ghost = gh
            frozenItems = frozen
            itemCarry = carry
            fadeFrom = fadeStart
            phase = newPhase
            val total = if (newPhase == Phase.Opening) OPEN_T else CLOSE_T
            val ms = ((total - t0) * 1000f * (request?.timeScale ?: TIME_SCALE)).toInt()
            if (ms > 0) clock.animateTo(total, tween(ms, easing = LinearEasing))
            phase = if (newPhase == Phase.Opening) Phase.Open else Phase.Closed
            residual = null
            ghost = null
            frozenItems = null
            itemCarry = null
            fadeFrom = null
            if (newPhase == Phase.Closing) request = null
        }
    }
}

val LocalLiquidMenu = staticCompositionLocalOf<LiquidMenuState?> { null }

/** يلف التطبيق: يوفّر LocalLiquidMenu ويرسم القائمة فوق كل شي (حتى الشريط السفلي). */
@Composable
fun LiquidMenuHost(
    dark: Boolean,
    accent: Color,
    textColor: Color,
    modifier: Modifier = Modifier,
    /** خلفية Glasmio اللي تنعكس بزجاج كل القوائم (خيارات + محتوى مخصص). null = قوائم صلبة. */
    glassBackdrop: Backdrop? = null,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val state = remember { LiquidMenuState(scope) }
    BackHandler(enabled = state.phase == Phase.Open) { state.close() }

    CompositionLocalProvider(LocalLiquidMenu provides state) {
        Box(modifier) {
            content()
            val req = state.request
            if (req != null && state.phase != Phase.Closed) {
                MorphOverlay(state, req, dark, accent, textColor, glassBackdrop)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Geometry: video reference px  ->  real px (anchor text -> menu card)
// ---------------------------------------------------------------------------

private class MenuGeo(
    val a: FloatArray,       // الـ pill (النص + هوامش) l,t,r,b
    val m: FloatArray,       // القائمة النهائية l,t,r,b
    val mDown: FloatArray,   // نفس القائمة لو انفتحت لتحت (الحساب كله يتم لتحت، وبعدها ننعكس لو فوق)
    val up: Boolean,
    val w: Float,
    val h: Float,
    val finalRadius: Float,
    /**
     * LTR (الإنجليزية): الفيديو الأصلي مرسوم والـ pill على اليسار والقائمة تمتد لليمين. لما يكون النص على اليمين
     * (اتجاه LTR) نرسم نفس الحركة معكوسة أفقياً حول مركز الـ pill، فيتقلص الـ pill باتجاه اليمين بدل اليسار.
     */
    val flip: Boolean = false,
) {
    private val cxA = (a[0] + a[2]) / 2f
    /** القائمة النهائية بعالم الحساب (معكوسة أفقياً لو flip). */
    private val md: FloatArray =
        if (flip) floatArrayOf(2f * cxA - mDown[2], mDown[1], 2f * cxA - mDown[0], mDown[3]) else mDown
    private val kx = (a[2] - a[0]) / (REST_PILL[2] - REST_PILL[0])
    private val ky = (a[3] - a[1]) / (REST_PILL[3] - REST_PILL[1])
    private val mk = (mDown[3] - mDown[1]) / (FINAL_BODY[3] - FINAL_BODY[1])
    private val cy = (a[1] + a[3]) / 2f

    /** كل حافة: داخل الـ pill تتحرك بمقياس الـ pill، وبعدها تنزلق من حافة النص إلى حافة القائمة (مع الـ overshoot). */
    fun map(r: FloatArray): FloatArray {
        val pl = (REST_PILL[0] - r[0]) / (REST_PILL[0] - FINAL_BODY[0])
        val pr = (r[2] - REST_PILL[2]) / (FINAL_BODY[2] - REST_PILL[2])
        val pb = (r[3] - REST_PILL[3]) / (FINAL_BODY[3] - REST_PILL[3])
        val l = if (pl < 0f) a[0] + (r[0] - REST_PILL[0]) * kx else a[0] + (md[0] - a[0]) * pl
        val rr = if (pr < 0f) a[2] + (r[2] - REST_PILL[2]) * kx else a[2] + (md[2] - a[2]) * pr
        val b = if (pb < 0f) a[3] + (r[3] - REST_PILL[3]) * ky else a[3] + (md[3] - a[3]) * pb
        val cpb = pb.coerceIn(0f, 1f)
        val sy = ky + (mk - ky) * cpb
        val t = a[1] + (md[1] - a[1]) * cpb + (r[1] - REST_PILL[1]) * sy
        val outL = if (flip) 2f * cxA - rr else l
        val outR = if (flip) 2f * cxA - l else rr
        return if (up) floatArrayOf(outL, 2f * cy - b, outR, 2f * cy - t) else floatArrayOf(outL, t, outR, b)
    }

    /** نصف القطر: نفس منحنى الفيديو، مقيس على حجم القائمة الحقيقي ومقصوص على نصف أصغر ضلع. */
    fun radius(raw: Float, r: FloatArray): Float =
        min(raw * finalRadius / FINAL_R, min(r[2] - r[0], r[3] - r[1]) / 2f)
}

private const val FINAL_R = 94f   // نصف قطر البطاقة النهائي في الفيديو

// ---------------------------------------------------------------------------
// Overlay
// ---------------------------------------------------------------------------

@Composable
private fun MorphOverlay(
    state: LiquidMenuState,
    req: LiquidMenuRequest,
    dark: Boolean,
    accent: Color,
    textColor: Color,
    glassBackdrop: Backdrop?,
) {
    val density = LocalDensity.current
    // التطبيق RTL، لكن كل حسابات الـ overlay بإحداثيات مطلقة (left/top بالبكسل). في RTL الـ Box يبدأ من اليمين
    // فيتزحزح كل شي، عشان كذا نرسم الـ overlay بـ LTR ونرجّع اتجاه التطبيق للنصوص بس.
    val contentDir = LocalLayoutDirection.current
    val measurer = rememberTextMeasurer()
    val noRipple = remember { MutableInteractionSource() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var screen by remember { mutableStateOf(IntSize.Zero) }

    // الزر الكامل له لون خلفية خاص: القائمة والـ pill ياخذون نفس لونه (ما يبين أي فرق لون وقت التحول)
    val menuColor = req.anchorColor ?: if (dark) Color(0xFF212126) else Color(0xFFF1F1F6)
    val rimColor = if (dark) Color.White else Color.Black

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .onSizeChanged { screen = it }
    ) {
        if (screen == IntSize.Zero) return@Box
        SideEffect { if (!state.overlayDrawn) state.overlayDrawn = true }

        val options = req.options()
        val geo = remember(req, screen, options, origin, contentDir) {
            with(density) {
                val rowH = ROW_H.dp.toPx()
                val vPad = V_PAD.dp.toPx()
                val hPad = H_PAD.dp.toPx()
                val margin = 12.dp.toPx()
                val style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold)
                val cs = req.contentSize
                val w: Float
                val h: Float
                // النص بإحداثيات الـ overlay + هامش عشان الـ pill يكون أكبر شوي من النص (الزر الكامل: بدون هامش)
                val b = req.anchor.translate(-origin.x, -origin.y)
                val insX = req.anchorInset.width.toPx()
                val insY = req.anchorInset.height.toPx()
                val a = floatArrayOf(b.left - insX, b.top - insY, b.right + insX, b.bottom + insY)
                if (req.content != null && cs != null) {
                    // محتوى مخصص: الحجم يجي من الطلب (والعرض ما يتعدى الشاشة)
                    w = min(cs.width.toPx(), screen.width - 2f * margin)
                    h = cs.height.toPx()
                } else {
                    val widest = options.maxOfOrNull { measurer.measure(it, style).size.width } ?: 0
                    w = if (req.matchAnchorWidth) max(a[2] - a[0], 150.dp.toPx()) else max(widest + 2f * hPad, 150.dp.toPx())
                    h = options.size * rowH + 2f * vPad
                }

                // أفقياً: القائمة تطلع من جهة النص (يسار الشاشة -> تمتد يمين، والعكس)
                var l = if ((a[0] + a[2]) / 2f < screen.width / 2f) a[0] else a[2] - w
                l = l.coerceIn(margin, max(margin, screen.width - margin - w))

                // عمودياً: القائمة تبدأ من مكان النص نفسه (مثل الأصل: الـ pill هو أعلى البطاقة) وتمتد تحت،
                // وإذا ما كفى المكان تمتد فوق
                val up = a[1] + h > screen.height - margin && a[3] - h > margin
                val top = if (up) a[3] - h else a[1]
                val m = floatArrayOf(l, top, l + w, top + h)
                val cyA = (a[1] + a[3]) / 2f
                val mDown = if (up) floatArrayOf(m[0], 2f * cyA - m[3], m[2], 2f * cyA - m[1]) else m
                MenuGeo(a, m, mDown, up, w, h, finalRadius = 40.dp.toPx(), flip = contentDir == LayoutDirection.Ltr)   // كان 22: أكبر = حواف أكثر دائرية (ينقص تلقائياً لنص أصغر ضلع)
            }
        }

        val t = state.clock.value
        val res = state.residual
        // المسار + residual الضغط المتكرر + البرعم (كلها بإحداثيات الفيديو، وgeo.map يحوّلها بعدين)
        val fr = frameFor(state.phase, t).also { applyOverlay(it, state.phase, t, res, state.ghost) }
        val u = screen.width / REF_W
        val gooScale = ((geo.a[3] - geo.a[1]) / (REST_PILL[3] - REST_PILL[1])).coerceIn(0.4f, 1f)
        val goo = remember(u, gooScale) { if (Build.VERSION.SDK_INT >= 31) gooEffect(9f * u * gooScale) else null }

        val bodyRaw = fr.body?.let { geo.map(it) }
        val pill = fr.pill?.let { geo.map(it) }
        val rawR0 = when (state.phase) {
            Phase.Opening -> OPEN_R.eval(t)[0]
            Phase.Closing -> CLOSE_R.eval(t)[0]
            else -> FINAL_R
        }
        // نصف القطر: منحنى المسار + residual (يذوب بـ TAU) بدل المزج القديم
        val rawR = rawR0 + (res?.v?.get(4) ?: 0f) * residualK(state.phase, t, res)
        val body = bodyRaw
        val bodyR = body?.let { geo.radius(rawR, it) } ?: 0f

        // الضغطة: الـ pill يلمع شوي ثم القطرة تهدأ للون القائمة (نفس منحنى الرمادي حق الفيديو)
        val pressed = lerp(menuColor, rimColor, 0.14f)
        val bodyColor = lerp(menuColor, pressed, ((fr.bodyGray - 31f) / (86f - 31f)).coerceIn(0f, 1f))
        val pillColor = lerp(menuColor, pressed, ((fr.pillGray - 31f) / (87f - 31f)).coerceIn(0f, 1f))
        // النص ما عنده خلفية دائمة: الـ pill يطلع بنعومة أول الفتح ويذوب بعد ما يستقر وقت الإغلاق
        // الزر الكامل (anchorColor) الـ pill حقه يبقى ظاهر بالكامل طول الحركة: الزر الحقيقي مخفي تحته
        // ويرجع نفس الشكل بالضبط لما تنتهي الحركة، فما نذوّبه.
        val solidAnchor = req.anchorColor != null
        val pillFade = when (state.phase) {
            Phase.Opening -> if (solidAnchor) 1f else smooth01(t / 0.03f)
            Phase.Closing -> (if (solidAnchor) 1f else 1f - smooth01((t - 0.40f) / 0.17f)) *
                (state.fadeFrom?.let { smooth01((t - it) / 0.03f) } ?: 1f)   // البرعم يطلع بنعومة بعد المقاطعة
            else -> 1f
        }
        val rimV = fr.rim

        // 0) يمنع اللمس يوصل للصفحة تحت. فتح: أي ضغطة تقلبه لإغلاق. مفتوح: أي ضغطة تسكّر.
        //    إغلاق: الضغطة على النص نفسه (أكبر منه شوي عشان الضغط السريع ما يفوّته) تقلبه لفتح.
        val pillHit = with(density) {
            Rect(geo.a[0] - 16.dp.toPx(), geo.a[1] - 12.dp.toPx(), geo.a[2] + 16.dp.toPx(), geo.a[3] + 12.dp.toPx())
        }
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(geo) { detectTapGestures { p -> state.tap(pillHit.contains(p)) } }
        )

        // كل القوائم زجاج Glasmio: قوائم الخيارات (الصيغة، اسم الملف، مكان الحفظ، الوحدة) + قوائم المحتوى المخصص (الألوان)
        val glass = glassBackdrop
        // وقت الإغلاق: الزجاج يتحول للون الصلب قبل ما يبدأ دمج الـ goo (الدمج ما يشتغل على لون شفاف)
        val glassK = when {
            glass == null -> 0f
            state.phase == Phase.Closing -> 1f - smooth01((t - 0.04f) / 0.05f)
            else -> 1f
        }

        // جسم القائمة الزجاجي (Liquid Glass من Glasmio): يتحرك مع نفس حدود الانيميشن
        if (glass != null && body != null && glassK > 0.01f) {
            val bodyShape = RoundedCornerShape(bodyR)
            Box(
                Modifier
                    .absoluteOffset { IntOffset(body[0].roundToInt(), body[1].roundToInt()) }
                    .size(
                        with(density) { (body[2] - body[0]).coerceAtLeast(0f).toDp() },
                        with(density) { (body[3] - body[1]).coerceAtLeast(0f).toDp() },
                    )
                    .drawBackdrop(
                        backdrop = glass,
                        shape = { bodyShape },
                        effects = {
                            vibrancy(1.5f)
                            blur(10.dp.toPx())
                            val edge = min(20.dp.toPx(), size.minDimension / 2f)
                            lens(edge, edge * 2f)
                        },
                        highlight = { Highlight(alpha = 0.7f * glassK) },
                        shadow = { Shadow(radius = 24.dp, color = Color.Black.copy(alpha = 0.35f), alpha = glassK) },
                        onDrawSurface = { drawRect(bodyColor.copy(alpha = GLASS_TINT)) },
                    )
            )
        }

        // 1) الـ pill + جسم القائمة (الـ goo يدمجهم وقت الإغلاق)
        Canvas(
            Modifier.fillMaxSize().graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                if (fr.goo) renderEffect = goo
            }
        ) {
            pill?.takeIf { fr.pillShape }?.let { p ->
                val w = p[2] - p[0]
                val h = p[3] - p[1]
                drawRoundRect(
                    pillColor.copy(alpha = fr.pillAlpha * pillFade),
                    Offset(p[0], p[1]), Size(w, h), CornerRadius(min(w, h) / 2f),
                )
            }
            body?.takeIf { glassK < 0.99f }?.let { b ->
                drawRoundRect(
                    bodyColor.copy(alpha = 1f - glassK),
                    Offset(b[0], b[1]), Size(b[2] - b[0], b[3] - b[1]), CornerRadius(bodyR),
                )
            }
        }

        // 2) النص نفسه (القيمة + السهمين): يتحرك مع الـ pill ويذوب، وعند الإغلاق يرجع بنفس الحجم الثابت
        if (pill != null && fr.pillContent > 0.01f) {
            val aw = geo.a[2] - geo.a[0]
            val ah = geo.a[3] - geo.a[1]
            val cx = if (fr.iconFixed) (geo.a[0] + geo.a[2]) / 2f else (pill[0] + pill[2]) / 2f
            val cy = (pill[1] + pill[3]) / 2f
            val k = if (fr.iconFixed) 0.7f + 0.3f * fr.pillContent else ((pill[2] - pill[0]) / aw).coerceAtLeast(0f)
            Box(
                Modifier
                    .absoluteOffset { IntOffset((cx - aw / 2f).roundToInt(), (cy - ah / 2f).roundToInt()) }
                    .size(with(density) { aw.toDp() }, with(density) { ah.toDp() })
                    .graphicsLayer {
                        scaleX = k
                        scaleY = k
                        alpha = (fr.pillContent * fr.pillAlpha).coerceIn(0f, 1f)
                    },
                contentAlignment = Alignment.Center
            ) {
                if (req.anchorFill) {
                    // زر كامل: المحتوى يملأ حدود الزر بالضبط (نفس تخطيط الزر الحقيقي، فما فيه أي قفزة عند التسليم)
                    Box(Modifier.fillMaxSize()) {
                        CompositionLocalProvider(LocalLayoutDirection provides contentDir) { req.anchorContent() }
                    }
                } else {
                    // النص يلصق بنفس الطرف اللي يلصق فيه نص الصف الحقيقي (الطرف الأخير من الصف: يسار في RTL)، مو بالوسط.
                    // قبل كان بالوسط: لما يتغير الاختيار يتغير عرض النص (الاسم الأصلي / اسم مخصص) فيجلس النص بمكان غير مكان
                    // النص الحقيقي، وعند تسليم الحركة للصف الحقيقي يقفز النص مرة يمين ومرة يسار. unbounded = عشان النص
                    // الأعرض ما ينقص ولا ينكسر سطرين داخل مربع بعرض النص القديم. الـ 10.dp = نفس هامش الـ pill في geo.a.
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .wrapContentWidth(
                                if (contentDir == LayoutDirection.Rtl) Alignment.Start else Alignment.End,
                                unbounded = true
                            )
                            .padding(horizontal = 10.dp)
                    ) { CompositionLocalProvider(LocalLayoutDirection provides contentDir) { req.anchorContent() } }
                }
            }
        }

        // 3) محتوى القائمة (الخيارات): يطلع من البلور داخل الجسم، مقصوص على شكله
        val menu = fr.menu
        if (menu != null && body != null && state.phase != Phase.Open) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    clip = true
                    shape = BoxShape(body[0], body[1], body[2], body[3], bodyR)
                }
            ) {
                val cx = (body[0] + body[2]) / 2f
                val cy = (body[1] + body[3]) / 2f
                val blurK = geo.w / CARD_W
                val opening = state.phase == Phase.Opening
                // Hyper Emerge (PushMorph): كل خيار يطلع لحاله بعد اللي قبله، من النص نفسه:
                // صغير وضبابي ومزاح باتجاه النص، وينزلق لمكانه وهو يتحدد (680ms SETTLE، تأخير 38ms بين الخيارات)
                val frozen = state.frozenItems
                val itemCount = req.itemCount
                val customBlock = req.content != null
                val fx: ((Int) -> ItemFx)? = if (opening || frozen != null) { i ->
                    val p = if (opening) state.itemP(t, i, itemCount) else frozen!!.getOrElse(i) { 1f }
                    val rowCy = if (customBlock) cy
                    else cy - geo.h / 2f + with(density) { V_PAD.dp.toPx() + ROW_H.dp.toPx() * (i + 0.5f) }
                    val maxDy = with(density) { 180.dp.toPx() }
                    ItemFx(
                        p,
                        ((geo.a[0] + geo.a[2]) / 2f - cx) * 0.25f * (1f - p),
                        (((geo.a[1] + geo.a[3]) / 2f - rowCy) * 0.45f).coerceIn(-maxDy, maxDy) * (1f - p),
                    )
                } else null
                Box(
                    Modifier
                        .absoluteOffset { IntOffset((cx - geo.w / 2f).roundToInt(), (cy - geo.h / 2f).roundToInt()) }
                        .size(with(density) { geo.w.toDp() }, with(density) { geo.h.toDp() })
                        .graphicsLayer {
                            if (!opening) {   // الإغلاق: نفس بلور/شفافية الأصل للكتلة كلها
                                scaleX = menu[2]
                                scaleY = menu[2]
                                alpha = menu[1]
                                if (menu[0] > 0.3f && Build.VERSION.SDK_INT >= 31) {
                                    renderEffect = BlurEffect(menu[0] * blurK, menu[0] * blurK, TileMode.Decal)
                                }
                            }
                        }
                ) {
                    MenuItems(req, textColor, accent, noRipple, contentDir, fx = fx, onPick = {}, onClose = {})
                }
            }
        }

        // 4) حافة الزجاج الرفيعة
        if (rimV > 0.01f) {
            Canvas(Modifier.fillMaxSize()) {
                fun rim(b: FloatArray, r: Float, a: Float) {
                    drawRoundRect(
                        Brush.verticalGradient(
                            listOf(rimColor.copy(alpha = 0.20f * a), rimColor.copy(alpha = 0.05f * a)),
                            startY = b[1], endY = b[3],
                        ),
                        Offset(b[0], b[1]), Size(b[2] - b[0], b[3] - b[1]), CornerRadius(r),
                        style = Stroke(1.2.dp.toPx()),
                    )
                }
                pill?.takeIf { fr.pillShape && !solidAnchor }?.let { p -> rim(p, min(p[2] - p[0], p[3] - p[1]) / 2f, fr.pillAlpha * rimV * pillFade) }
                body?.let { b -> rim(b, bodyR, rimV * (1f - glassK)) }
            }
        }

        // 5) وقت ما تستقر القائمة: نسخة قابلة للضغط فوق الحاجز (الصفوف تاخذ ضغطتها بنفسها)
        if (state.phase == Phase.Open) {
            Box(
                Modifier
                    .absoluteOffset { IntOffset(geo.m[0].roundToInt(), geo.m[1].roundToInt()) }
                    .size(with(density) { geo.w.toDp() }, with(density) { geo.h.toDp() })
                    .graphicsLayer {
                        clip = true
                        shape = BoxShape(0f, 0f, geo.w, geo.h, geo.finalRadius)
                    }
            ) {
                MenuItems(
                    req, textColor, accent, noRipple, contentDir,
                    onPick = { i ->
                        req.onSelect(i)
                        state.close()
                    },
                    onClose = { state.close() }
                )
            }
        }
    }
    }
}

private const val EMERGE_START = 0.118f    // لحظة تشكّل القطرة (نفس توقيت ظهور المحتوى في الأصل)
private const val EMERGE_STAGGER = 0.012f  // كان 0.038 (Hyper) بس مع خيارين الثاني كان يبين متأخر وبطيء، فصغّرناه

/** تقدم ظهور الخيار i (من n) عند وقت الفتح t. */
private fun emergeP(t: Float, i: Int, n: Int): Float {
    val dur = (OPEN_T - EMERGE_START - EMERGE_STAGGER * (n - 1)).coerceAtMost(0.68f)
    val a = EMERGE_START + EMERGE_STAGGER * i
    return SETTLE.transform(seg(t, a, a + dur))
}

/** حالة خيار واحد وقت الظهور: التقدم 0..1 وإزاحته باتجاه النص. */
private class ItemFx(val p: Float, val dx: Float, val dy: Float)

private const val ROW_H = 52
private const val V_PAD = 6
private const val H_PAD = 18

@Composable
private fun MenuItems(
    req: LiquidMenuRequest,
    textColor: Color,
    accent: Color,
    src: MutableInteractionSource,
    dir: LayoutDirection,
    fx: ((Int) -> ItemFx)? = null,
    onPick: (Int) -> Unit,
    onClose: () -> Unit = {},
) {
    val options = req.options()
    val selected = req.selected()
    val custom = req.content
    if (custom != null) {
        // محتوى مخصص: كتلة وحدة تطلع بنفس حركة الخيارات (Hyper Emerge) وتاخذ لمستها بنفسها
        CompositionLocalProvider(LocalLayoutDirection provides dir) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val f = fx?.invoke(0)
                        if (f != null) {
                            alpha = min(1f, f.p * 1.8f)
                            translationX = f.dx
                            translationY = f.dy
                            val sc = 0.84f + 0.16f * f.p
                            scaleX = sc
                            scaleY = sc
                            val q = 1f - f.p
                            renderEffect = blurEffect(16.dp.toPx() * q * q)
                        }
                    }
                    // الفراغات داخل القائمة ما تسكّرها: اللمسة تنبلع هنا (السلايدرات والألوان لها لمستها)
                    .pointerInput(Unit) { detectTapGestures { } }
            ) { custom(onClose) }
        }
        return
    }
    CompositionLocalProvider(LocalLayoutDirection provides dir) {
    Column(Modifier.fillMaxSize().padding(vertical = V_PAD.dp)) {
        options.forEachIndexed { i, label ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(ROW_H.dp)
                    .graphicsLayer {
                        val f = fx?.invoke(i)
                        if (f != null) {
                            alpha = min(1f, f.p * 1.8f)
                            translationX = f.dx
                            translationY = f.dy
                            val sc = 0.84f + 0.16f * f.p
                            scaleX = sc
                            scaleY = sc
                            // البلور يختفي أسرع (تربيع) عشان ما يظل ذيل ضبابي على النص، خصوصاً الخيار الثاني
                            val q = 1f - f.p
                            renderEffect = blurEffect(16.dp.toPx() * q * q)
                        }
                    }
                    .clickable(interactionSource = src, indication = null) { onPick(i) }
                    .padding(horizontal = H_PAD.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    label,
                    color = if (i == selected) accent else textColor,
                    fontSize = 17.sp,
                    fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
    }
}
