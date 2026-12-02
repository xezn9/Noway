package com.example.ui.components // غيّر الـ package حسب مشروعك

import android.os.Build
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.delay

/*
 * زر رجوع بدائرة زجاجية داكنة. الضغطة القصيرة = onBack().
 * الضغطة المطوّلة = الزر يكبر، ثم يتحول (morph) إلى كبسولة فيها اسم الصفحة اللي راح ترجعلها،
 * وتبقى الكبسولة طول ما إصبعك نازل، وبالرفع ترجع للزر.
 *
 * كل الأرقام (الأحجام، الألوان، التوقيتات) مقاسة من إطارات الفيديو (1080x2400، كثافة 3.0):
 *   - الزر 44dp، لون #1F1F1F، السهم أبيض
 *   - وقت الضغط: اللون يصير #4C4C4C خلال ~100ms، والسهم يخفت لـ 0.58 ويرجع، والزر يكبر x1.364 بـ spring (stiffness 400) فيه ارتداد خفيف
 *   - بعد 400ms (long press) السهم يخفت، وبعد ~65ms تبدأ الكبسولة (250x62dp) تنفتح بـ spring سريع (stiffness 1000، damping 0.95)،
 *     والنص يظهر من الـ blur للوضوح
 *   - الإغلاق: tween خطي 170ms، والزر يرجع لحجمه بتجاوز بسيط
 *
 * الاستخدام:
 *   LongPressBackButton(
 *       pageName = "المجلدات",
 *       onBack = { navController.popBackStack() },
 *   )
 */
@Composable
fun LongPressBackButton(
    pageName: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    pillWidth: Dp = DefaultPillWidth,
) {
    var phase by remember { mutableStateOf(BackPhase.Idle) }
    val currentOnBack by rememberUpdatedState(onBack)

    // بين اكتشاف الضغط المطول وبداية فتح الكبسولة فاصل قصير (السهم يخفت أول).
    LaunchedEffect(phase) {
        if (phase == BackPhase.Armed) {
            delay(ArmDelayMs)
            phase = BackPhase.Expanded
        }
    }

    // كل القيم تتبع phase واحد. نخلي الـ State كما هي (بدون by) حتى تنقرأ داخل draw/graphicsLayer فقط
    // وما يصير recomposition كل فريم.
    val transition = updateTransition(targetState = phase, label = "backButton")

    val buttonScale = transition.animateFloat(
        label = "buttonScale",
        transitionSpec = {
            when {
                initialState.isOpen && targetState == BackPhase.Idle -> keyframes<Float> {
                    // ملاحظة: الـ easing بالـ keyframes ينطبق على المقطع اللي "يبدأ" من نفس الـ keyframe (مو اللي ينتهي عنده):
                    //   0→200 ثابت | 200→285 FastOutSlowIn (ينزل لـ 0.955) | 285→380 FastOutSlowIn (يرجع لـ 1)
                    durationMillis = 380
                    PressedScale at 0
                    PressedScale at 200 using FastOutSlowInEasing
                    0.955f at 285 using FastOutSlowInEasing
                    1f at 380
                }
                else -> spring<Float>(dampingRatio = 0.65f, stiffness = 400f)
            }
        },
    ) { target -> if (target == BackPhase.Idle) 1f else PressedScale }

    val fillColor = transition.animateColor(
        label = "fillColor",
        transitionSpec = {
            if (targetState == BackPhase.Pressed) {
                tween<Color>(durationMillis = 100, easing = LinearOutSlowInEasing)
            } else {
                tween<Color>(durationMillis = 120)
            }
        },
    ) { target ->
        when (target) {
            BackPhase.Pressed, BackPhase.Armed -> PressedColor
            BackPhase.Idle, BackPhase.Expanded -> RestColor
        }
    }

    val chevronAlpha = transition.animateFloat(
        label = "chevronAlpha",
        transitionSpec = {
            when {
                initialState == BackPhase.Idle && targetState == BackPhase.Pressed -> keyframes<Float> {
                    // 0→60 LinearOutSlowIn (من 0.58 لـ 1) | 60→100 ثابت
                    durationMillis = 100
                    0.58f at 0 using LinearOutSlowInEasing
                    1f at 60
                }
                initialState == BackPhase.Expanded && targetState == BackPhase.Idle ->
                    tween<Float>(durationMillis = 270, easing = LinearOutSlowInEasing)
                targetState == BackPhase.Armed -> tween<Float>(durationMillis = 60)
                else -> tween<Float>(durationMillis = 120)
            }
        },
    ) { target ->
        when (target) {
            BackPhase.Idle, BackPhase.Pressed -> 1f
            BackPhase.Armed -> 0.35f
            BackPhase.Expanded -> 0f
        }
    }

    // 0 = دائرة الزر، 1 = الكبسولة كاملة.
    val morph = transition.animateFloat(
        label = "morph",
        transitionSpec = {
            if (targetState == BackPhase.Expanded) {
                spring<Float>(dampingRatio = 0.95f, stiffness = 1000f)
            } else {
                tween<Float>(durationMillis = 170, easing = LinearEasing)
            }
        },
    ) { target -> if (target == BackPhase.Expanded) 1f else 0f }

    // شفافية الشكل الداكن للكبسولة (يبقى لين آخر الإغلاق حتى يذوب بالزر).
    val pillAlpha = transition.animateFloat(
        label = "pillAlpha",
        transitionSpec = {
            if (initialState == BackPhase.Expanded && targetState == BackPhase.Idle) {
                tween<Float>(durationMillis = 70, delayMillis = 190)
            } else {
                tween<Float>(durationMillis = 40)
            }
        },
    ) { target -> if (target.isOpen) 1f else 0f }

    val chevronPath = remember { Path() }

    Box(
        modifier = modifier
            .size(ButtonSize)
            .semantics {
                role = Role.Button
                if (contentDescription != null) this.contentDescription = contentDescription
                onClick { currentOnBack(); true }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        phase = BackPhase.Pressed
                        tryAwaitRelease()
                        phase = BackPhase.Idle
                    },
                    onLongPress = { phase = BackPhase.Armed },
                    onTap = { currentOnBack() },
                )
            },
    ) {
        // طبقة الرسم أكبر من الزر (الكبسولة تطلع برّا حدوده) ونحطها بـ layout مخصص حتى ما تأثر على مكان الزر.
        Box(
            modifier = Modifier
                .layout { measurable, _ ->
                    val overlayW = (pillWidth + OverlayStartMargin + OverlayEndMargin + PillStartOverhang).roundToPx()
                    val overlayH = OverlayHeight.roundToPx()
                    val placeable = measurable.measure(Constraints.fixed(overlayW, overlayH))
                    val button = ButtonSize.roundToPx()
                    val startMargin = (OverlayStartMargin + PillStartOverhang).roundToPx()
                    layout(button, button) {
                        val x = if (layoutDirection == LayoutDirection.Rtl) {
                            button - (overlayW - startMargin)
                        } else {
                            -startMargin
                        }
                        placeable.place(x, -OverlayTopMargin.roundToPx())
                    }
                }
                .clearAndSetSemantics { },
        ) {
            // طبقة الأشكال: الكبسولة + دائرة الزر + السهم. الـ blur هنا يعطي إحساس الـ "gooey" وقت التحول.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val blur = morphBlurDp(morph.value).dp.toPx()
                        renderEffect = if (blur > 0.5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            BlurEffect(blur, blur, TileMode.Decal)
                        } else {
                            null
                        }
                    }
                    .drawBehind {
                        val p = morph.value.coerceIn(0f, 1f)
                        val bump = bump(p)
                        val rtl = layoutDirection == LayoutDirection.Rtl
                        val startMargin = (OverlayStartMargin + PillStartOverhang).toPx()
                        val topMargin = OverlayTopMargin.toPx()
                        val button = ButtonSize.toPx()

                        // x فيزيائي من "مسافة u" مقاسة من حافة بداية الزر باتجاه النهاية.
                        fun leftOf(u: Float, width: Float): Float =
                            if (rtl) size.width - startMargin - u - width else startMargin + u

                        // ---- الكبسولة (الشكل الداكن) ----
                        val pa = pillAlpha.value
                        if (pa > 0.001f) {
                            val pressedDiameter = button * PressedScale
                            val w = lerp(pressedDiameter, pillWidth.toPx(), p)
                            val bulge = bulge(p)
                            val h = lerp(pressedDiameter, PillHeight.toPx(), p) + 20.dp.toPx() * bulge
                            val top = topMargin + lerp(-8.7.dp.toPx(), 0f, p) + 14.dp.toPx() * bulge
                            val kick = (15f * sqrt(1f - p) + 3f * bump).dp.toPx()
                            val u = -PillStartOverhang.toPx() + kick
                            val left = leftOf(u, w)
                            val radius = CornerRadius(minOf(w, h) / 2f)
                            if (w > 0f && h > 0f && left.isFinite() && top.isFinite() && h.isFinite()) {
                            drawRoundRect(
                                color = RestColor,
                                topLeft = Offset(left, top),
                                size = Size(w, h),
                                cornerRadius = radius,
                                alpha = pa,
                            )
                            drawRoundRect(
                                brush = Brush.verticalGradient(
                                    colors = RimColors,
                                    startY = top,
                                    endY = top + h,
                                ),
                                topLeft = Offset(left, top),
                                size = Size(w, h),
                                cornerRadius = radius,
                                alpha = pa,
                                style = Stroke(width = 1.dp.toPx()),
                            )
                            }
                        }

                        // ---- دائرة الزر (تذوب وقت الفتح وترجع وقت الإغلاق) ----
                        val s = buttonScale.value
                        val cx = if (rtl) size.width - startMargin - button / 2f else startMargin + button / 2f
                        val cy = topMargin + button / 2f
                        val circleAlpha = 1f - smoothstep(0f, 0.45f, p)
                        val r = (button / 2f * s).coerceAtLeast(1f)
                        drawCircle(
                            color = fillColor.value,
                            radius = r,
                            center = Offset(cx, cy),
                            alpha = circleAlpha,
                        )
                        drawCircle(
                            brush = Brush.verticalGradient(
                                colors = RimColors,
                                startY = cy - r,
                                endY = cy + r,
                            ),
                            radius = r - 0.5.dp.toPx(),
                            center = Offset(cx, cy),
                            alpha = circleAlpha,
                            style = Stroke(width = 1.dp.toPx()),
                        )

                        // ---- السهم (يشير ناحية البداية: يمين بالـ RTL، يسار بالـ LTR) ----
                        val ca = chevronAlpha.value
                        if (ca > 0.001f) {
                            val dir = if (rtl) 1f else -1f
                            val armW = 6.8.dp.toPx() * s
                            val armH = 14.5.dp.toPx() * s
                            val optical = 1.7.dp.toPx() * s * dir
                            val tipX = cx + optical + dir * armW / 2f
                            val backX = cx + optical - dir * armW / 2f
                            chevronPath.reset()
                            chevronPath.moveTo(backX, cy - armH / 2f)
                            chevronPath.lineTo(tipX, cy)
                            chevronPath.lineTo(backX, cy + armH / 2f)
                            drawPath(
                                path = chevronPath,
                                color = Color.White,
                                alpha = ca,
                                style = Stroke(
                                    width = 3.5.dp.toPx() * s,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                        }
                    },
            )

            // النص: يظهر من الـ blur للوضوح مع انفتاح الكبسولة، ومكانه ثابت نسبةً للزر (مو نسبةً لمركز الكبسولة).
            BasicText(
                text = pageName,
                style = TextStyle(color = LabelColor, fontSize = 15.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .layout { measurable, constraints ->
                        val maxTextWidth = (pillWidth - LabelStartInset - LabelEndInset).roundToPx()
                        val text = measurable.measure(Constraints(maxWidth = maxTextWidth))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            val startMargin = (OverlayStartMargin + PillStartOverhang).roundToPx()
                            val inset = LabelStartInset.roundToPx()
                            val x = if (layoutDirection == LayoutDirection.Rtl) {
                                constraints.maxWidth - startMargin - inset - text.width
                            } else {
                                startMargin + inset
                            }
                            val y = OverlayTopMargin.roundToPx() + LabelCenterY.roundToPx() - text.height / 2
                            text.place(x, y)
                        }
                    }
                    .graphicsLayer {
                        val p = morph.value.coerceIn(0f, 1f)
                        val blur = (10f * (1f - smoothstep(0.65f, 0.95f, p))).dp.toPx()
                        alpha = smoothstep(0.6f, 0.85f, p)
                        renderEffect = if (blur > 0.5f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            BlurEffect(blur, blur, TileMode.Decal)
                        } else {
                            null
                        }
                    },
            )
        }
    }
}

private enum class BackPhase {
    /** الزر بحالته العادية. */
    Idle,

    /** الإصبع نازل (قبل ما تنتهي مهلة الضغط المطول). */
    Pressed,

    /** انكتشف الضغط المطول؛ السهم يخفت وتبدأ الكبسولة تظهر. */
    Armed,

    /** الكبسولة مفتوحة وتبقى لين رفع الإصبع. */
    Expanded;

    val isOpen: Boolean get() = this == Armed || this == Expanded
}

// ---------- القياسات (من الفيديو، كثافة 3.0) ----------
private val DefaultPillWidth = 250.dp
private val ButtonSize = 44.dp
private val PillHeight = 62.dp
private val PillStartOverhang = 8.dp
private const val PressedScale = 1.364f
private const val ArmDelayMs = 65L

private val RestColor = Color(0xFF1F1F1F)
private val PressedColor = Color(0xFF4C4C4C)
private val LabelColor = Color(0xFFF2F2F2)
private val RimColors = listOf(
    Color.White.copy(alpha = 0.30f),
    Color.White.copy(alpha = 0.05f),
    Color.White.copy(alpha = 0.14f),
)

// النص: بداية النص 21dp من حافة بداية الزر، ومركزه العمودي 30.2dp تحت أعلى الزر.
private val LabelStartInset = 21.dp
private val LabelEndInset = 16.dp
private val LabelCenterY = 30.2.dp

// مساحة رسم الـ overlay (حتى ما ينقص الـ blur والـ bulge).
private val OverlayStartMargin = 16.dp
private val OverlayEndMargin = 24.dp
private val OverlayTopMargin = 24.dp
private val OverlayHeight = 160.dp

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** انتفاخ الشكل بنص التحول (الكبسولة تصير أطول لحظياً وتنزل لتحت ثم ترجع). */
private fun bump(p: Float): Float = sin(PI.toFloat() * p.coerceIn(0f, 1f)).coerceAtLeast(0f).pow(0.7f)

/** انتفاخ الارتفاع/الإزاحة العمودية (مقاس من الفيديو): يتأخر بالذروة شوي عن bump (p^1.5). */
private fun bulge(p: Float): Float =
    sin(PI.toFloat() * p.coerceIn(0f, 1f).pow(1.5f)).coerceAtLeast(0f)

/** الـ blur للشكل: يطلع بأول التحول ويختفي قبل ما تكتمل الكبسولة. */
private fun morphBlurDp(p: Float): Float =
    6f * smoothstep(0f, 0.12f, p) * (1f - smoothstep(0.35f, 0.9f, p))
