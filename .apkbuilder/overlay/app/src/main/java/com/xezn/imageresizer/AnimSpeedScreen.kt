@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.xezn.imageresizer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpC
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.pow
import kotlin.math.roundToInt

/*
 * واجهة "سرعة الانيميشن".
 *
 * الفتح: الزر نفسه يتحرك ويكبر ويتحول للواجهة (container transform):
 *   - مستطيل بنفس مكان وشكل الزر يكبر لين يغطي الشاشة، وحوافه تنفتح من كبسولة لشاشة.
 *   - محتوى الزر يخفت وتطلع الواجهة بدالها.
 *   - الشاشة اللي تحت (MainActivity) تتغبش وتصغر شوي بنفس تقدم الانيميشن (state.progress).
 *
 * التصميم: ثلاث "جوالات" مصغّرة تعرض انتقال الزر→واجهة كل واحد بسرعته (سباق حي)،
 * وتحتها لوحة بقراءة كبيرة للسرعة ومدة الانتقال وشريط سحب لاختيار السرعة.
 *
 * الاستعمال: LocalAnimSpeedScreen.current?.open(حدود الزر بإحداثيات النافذة)
 */
class AnimSpeedScreenState {
    var visible by mutableStateOf(false)
        private set
    var mounted by mutableStateOf(false)

    /** حدود الزر (إحداثيات النافذة) اللي منه تنفتح الواجهة */
    var from by mutableStateOf(Rect.Zero)
        private set
    val progress = Animatable(0f)

    fun open(bounds: Rect) {
        from = bounds
        mounted = true
        visible = true
    }

    fun close() {
        visible = false
    }
}

val LocalAnimSpeedScreen = staticCompositionLocalOf<AnimSpeedScreenState?> { null }

/** مدد الأساس (بالملي ثانية) قبل ضربها بمضروب السرعة. المعاينات المصغّرة تستعمل نفس الأرقام. */
private const val AnimOpenMs = 620
private const val AnimCloseMs = 460
private val AnimOpenEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val AnimCloseEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

/* ------------------------------------------------------------------ */
/*  رياضيات الانتقال (مشتركة بين الواجهة الحقيقية والمعاينات)          */
/* ------------------------------------------------------------------ */
private fun asMix(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun asEase(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/** المستطيل بين الزر (p=0) وكامل الشاشة (p=1): الأفقي يتبع p، والعمودي يسبقه شوي. */
private fun asMorphRect(from: Rect, w: Float, h: Float, p: Float): Rect {
    val q = p.coerceIn(0f, 1f)
    val v = 1f - (1f - q).pow(1.25f)
    return Rect(
        asMix(from.left, 0f, q),
        asMix(from.top, 0f, v),
        asMix(from.right, w, q),
        asMix(from.bottom, h, v)
    )
}

/** الحواف: كبسولة ← زوايا كبيرة بالنص ← حواف مربعة لما تغطي الشاشة */
private fun asMorphCorner(p: Float, startR: Float, midR: Float): Float {
    val q = p.coerceIn(0f, 1f)
    return if (q < 0.6f) asMix(startR, midR, q / 0.6f) else asMix(midR, 0f, asEase((q - 0.6f) / 0.4f))
}

/* ------------------------------------------------------------------ */
/*  الواجهة (Overlay)                                                   */
/* ------------------------------------------------------------------ */
@Composable
fun AnimSpeedOverlay(state: AnimSpeedScreenState, ui: UiCtx, settings: SettingsStore) {
    LaunchedEffect(state.visible) {
        if (state.visible) {
            // ننتظر كم إطار لين يستقر أول تركيب، وبعدها نشغّل التحول
            repeat(2) { withFrameNanos { } }
            state.progress.animateTo(1f, tween(AnimOpenMs, easing = AnimOpenEasing))
        } else {
            state.progress.animateTo(0f, tween(AnimCloseMs, easing = AnimCloseEasing))
            state.mounted = false
        }
    }
    if (!state.mounted) return
    BackHandler(state.visible) { state.close() }

    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    val screenBg = if (ui.dark) Color.Black else Color(0xFFF4F4F7)

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootOrigin = it.positionInWindow() }
            .drawWithContent {
                val p = state.progress.value
                val fromLocal = state.from.translate(-rootOrigin)
                // تعتيم خفيف فوق الخلفية المتغبشة
                drawRect(Color.Black.copy(alpha = (if (ui.dark) 0.42f else 0.20f) * p))
                val rect = asMorphRect(fromLocal, size.width, size.height, p)
                val cr = asMorphCorner(p, fromLocal.height / 2f, 44.dp.toPx())
                val path = Path().apply { addRoundRect(RoundRect(rect, CornerRadius(cr))) }
                // لون الحاوية: لون الزر ← لون خلفية الواجهة
                drawPath(path, lerpC(ui.cardBg, screenBg, asEase(p / 0.45f)))
                if (p >= 1f) {
                    drawContent()
                } else {
                    clipPath(path) { this@drawWithContent.drawContent() }
                }
            }
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
    ) {
        // محتوى الواجهة: يطلع بعد ما الحاوية تكبر، ويكبر شوي من مكان الزر
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val a = asEase((state.progress.value - 0.28f) / 0.5f)
                    alpha = a
                    val s = 0.92f + 0.08f * a
                    scaleX = s
                    scaleY = s
                    val c = state.from.center - rootOrigin
                    transformOrigin = TransformOrigin(
                        (c.x / size.width).coerceIn(0f, 1f), (c.y / size.height).coerceIn(0f, 1f)
                    )
                }
        ) {
            AnimSpeedContent(ui, settings, state)
        }

        // نسخة من محتوى الزر فوق الحاوية: تخفت بأول الانيميشن (وترجع بآخر الإغلاق)
        val fromLocal = state.from.translate(-rootOrigin)
        Box(
            Modifier
                // وضع مطلق (يمين/يسار ثابت): absoluteOffset داخل Box كان يتأثر باتجاه RTL ويزيح النسخة
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(
                        Constraints.fixed(
                            fromLocal.width.roundToInt().coerceAtLeast(0),
                            fromLocal.height.roundToInt().coerceAtLeast(0)
                        )
                    )
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        placeable.place(fromLocal.left.roundToInt(), fromLocal.top.roundToInt())
                    }
                }
                .graphicsLayer { alpha = 1f - asEase(state.progress.value / 0.28f) }
        ) {
            AnimSpeedRowContent(ui, settings)
        }
    }
}

@Composable
private fun AnimSpeedContent(ui: UiCtx, settings: SettingsStore, state: AnimSpeedScreenState) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // المعاينات تبدأ كلها بنفس اللحظة: بعد ما تكتمل الواجهة
        val ready by remember { derivedStateOf { state.progress.value >= 1f } }
        // العناصر تطلع وحدة وحدة بعد ما الحاوية تبدأ تنفتح
        fun Modifier.stagger(i: Int): Modifier = this.graphicsLayer {
            val a = asEase((state.progress.value - 0.38f - i * 0.07f) / 0.42f)
            alpha = a
            translationY = (1f - a) * 26.dp.toPx()
        }

        Row(Modifier.fillMaxWidth().stagger(0), verticalAlignment = Alignment.CenterVertically) {
            Text(
                tr("سرعة الانيميشن", "Animation speed"),
                color = ui.text, fontSize = 30.sp, fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.weight(1f))
            DoneCloseButton(
                done = false,
                closeColor = if (ui.dark) Color(0xFF2C2C2E) else Color(0xFFE3E3E8),
                doneColor = ui.accent,
                onDoneColor = Color.White,
                onCloseColor = ui.text
            ) { state.close() }
        }
        Text(
            tr(
                "هيج يصير انتقال الواجهات بكل سرعة. اضغط على الجهاز أو حرّك الشريط لاختيار السرعة.",
                "This is how screen transitions look at each speed. Tap a phone or drag the slider to choose."
            ),
            color = ui.subText, fontSize = 15.sp,
            modifier = Modifier.padding(horizontal = 4.dp).stagger(1)
        )
        Box(Modifier.stagger(2)) { SpeedStage(ui, settings, ready) }
        Box(Modifier.stagger(3)) { SpeedDial(ui, settings) }
        Text(
            tr(
                "الاختيار ينطبق فوراً على كل حركات التطبيق.",
                "Your choice applies instantly to every animation in the app."
            ),
            color = ui.subText, fontSize = 13.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).stagger(4)
        )
    }
}

/* ------------------------------------------------------------------ */
/*  المسرح: ثلاث جوالات مصغّرة تتسابق                                  */
/* ------------------------------------------------------------------ */
@Composable
private fun SpeedStage(ui: UiCtx, settings: SettingsStore, ready: Boolean) {
    // ساعة وحدة لكل الجوالات: كل جوال يحسب تقدمه منها بمضروب سرعته، فالبداية دايماً بنفس اللحظة
    val clock = remember { mutableStateOf(0f) }
    LaunchedEffect(ready) {
        clock.value = 0f
        if (ready) {
            var start = -1L
            while (true) {
                withFrameNanos { n ->
                    if (start < 0L) start = n
                    clock.value = ((n - start) / 1_000_000f) % MiniCycleMs
                }
            }
        }
    }
    val shape = RoundedCornerShape(30.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ui.cardBg)
            .background(
                Brush.verticalGradient(
                    listOf(ui.accent.copy(alpha = if (ui.dark) 0.22f else 0.14f), Color.Transparent)
                )
            )
            .padding(horizontal = 14.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(ui.accent))
            Spacer(Modifier.width(8.dp))
            Text(
                tr("معاينة الانتقال", "Transition preview"),
                color = ui.subText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AnimSpeed.values().forEach { speed ->
                Box(Modifier.weight(1f)) {
                    MiniPhone(ui, speed, selected = settings.animSpeed == speed, clock = clock) { settings.updateAnimSpeed(speed) }
                }
            }
        }
    }
}

private fun miniPill(w: Float, h: Float): Rect = Rect(w * 0.08f, h * 0.63f, w * 0.92f, h * 0.63f + h * 0.095f)

/** خلفية التطبيق المصغّر (تتغبش لما الزر ينفتح) */
private fun DrawScope.drawMiniApp(card: Color, line: Color, accent: Color) {
    val w = size.width
    val h = size.height
    drawRoundRect(line, Offset(w * 0.10f, h * 0.075f), Size(w * 0.40f, h * 0.036f), CornerRadius(h * 0.018f))
    drawRoundRect(card, Offset(w * 0.08f, h * 0.16f), Size(w * 0.84f, h * 0.38f), CornerRadius(w * 0.09f))
    for (i in 0..2) {
        val y = h * (0.20f + i * 0.115f)
        drawCircle(accent.copy(alpha = 0.85f), w * 0.04f, Offset(w * 0.19f, y + h * 0.03f))
        drawRoundRect(line, Offset(w * 0.29f, y + h * 0.02f), Size(w * 0.45f, h * 0.026f), CornerRadius(h * 0.013f))
    }
    drawRoundRect(card, Offset(w * 0.12f, h * 0.87f), Size(w * 0.76f, h * 0.085f), CornerRadius(h * 0.0425f))
}

/** الزر المصغّر وهو يتحول لواجهة كاملة (نفس معادلات الانتقال الحقيقي) */
private fun DrawScope.drawMiniMorph(p: Float, accent: Color, screenBg: Color, card: Color, text: Color) {
    val w = size.width
    val h = size.height
    val pill = miniPill(w, h)
    if (p > 0f) drawRect(Color.Black.copy(alpha = 0.32f * p))
    val rect = asMorphRect(pill, w, h, p)
    val cr = asMorphCorner(p, pill.height / 2f, w * 0.20f)
    val path = Path().apply { addRoundRect(RoundRect(rect, CornerRadius(cr))) }
    drawPath(path, lerpC(accent, screenBg, asEase(p / 0.5f)))
    // خط داخل الكبسولة يخفت بأول الحركة
    val la = 1f - (p / 0.25f).coerceIn(0f, 1f)
    if (la > 0f) {
        drawRoundRect(
            Color.White.copy(alpha = 0.9f * la),
            Offset(rect.left + rect.width * 0.14f, rect.center.y - h * 0.011f),
            Size(rect.width * 0.4f, h * 0.022f),
            CornerRadius(h * 0.011f)
        )
    }
    // محتوى الواجهة المصغّرة
    val a = asEase((p - 0.40f) / 0.45f)
    if (a > 0f) {
        clipPath(path) {
            drawRoundRect(text.copy(alpha = 0.9f * a), Offset(w * 0.10f, h * 0.075f), Size(w * 0.40f, h * 0.036f), CornerRadius(h * 0.018f))
            for (i in 0..2) {
                val y = h * (0.17f + i * 0.2f)
                drawRoundRect(card.copy(alpha = a), Offset(w * 0.08f, y), Size(w * 0.84f, h * 0.16f), CornerRadius(w * 0.09f))
                if (i == 1) {
                    drawRoundRect(
                        accent.copy(alpha = a), Offset(w * 0.08f, y), Size(w * 0.84f, h * 0.16f),
                        CornerRadius(w * 0.09f), style = Stroke(width = w * 0.018f)
                    )
                }
                drawCircle(accent.copy(alpha = 0.85f * a), w * 0.04f, Offset(w * 0.19f, y + h * 0.08f))
                drawRoundRect(text.copy(alpha = 0.25f * a), Offset(w * 0.29f, y + h * 0.067f), Size(w * 0.45f, h * 0.026f), CornerRadius(h * 0.013f))
            }
        }
    }
}

/** طول الدورة المشتركة بين الجوالات المصغّرة */
private const val MiniCycleMs = 3600f

/** تقدم الانتقال (0..1) عند الزمن t من الدورة المشتركة، لجوال بمضروب سرعة f. */
private fun miniProgress(t: Float, f: Float): Float {
    val o = AnimOpenMs * f
    val c = AnimCloseMs * f
    return when {
        t < 450f -> 0f
        t < 450f + o -> AnimOpenEasing.transform((t - 450f) / o)
        t < 2350f -> 1f
        t < 2350f + c -> 1f - AnimCloseEasing.transform((t - 2350f) / c)
        else -> 0f
    }
}

@Composable
private fun MiniPhone(ui: UiCtx, speed: AnimSpeed, selected: Boolean, clock: State<Float>, onClick: () -> Unit) {
    val f = speed.factor
    val sel by animateFloatAsState(if (selected) 1f else 0f, tween(320), label = "miniSel")
    val caption = when (speed) {
        AnimSpeed.Fast -> tr("أسرع", "Faster")
        AnimSpeed.Normal -> tr("الافتراضي", "Default")
        AnimSpeed.Slow -> tr("أبطأ", "Slower")
    }
    val phoneShape = RoundedCornerShape(20.dp)
    val screenBg = if (ui.dark) Color.Black else Color(0xFFF4F4F7)
    val card = ui.cardBg
    val line = ui.text.copy(alpha = 0.16f)

    Column(
        Modifier
            .graphicsLayer {
                alpha = 0.55f + 0.45f * sel
                val s = 0.95f + 0.05f * sel
                scaleX = s
                scaleY = s
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.56f)
                .clip(phoneShape)
                .background(screenBg)
                .border(2.dp, lerpC(ui.text.copy(alpha = 0.16f), ui.accent, sel), phoneShape)
        ) {
            // خلفية التطبيق: تتغبش وتصغر شوي مع فتح الواجهة (نفس تأثير الحقيقي)
            Canvas(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val pv = miniProgress(clock.value, f)
                        val r = pv * 5.dp.toPx()
                        renderEffect = if (r > 0.5f) BlurEffect(r, r, TileMode.Clamp) else null
                        val s = 1f - 0.03f * pv
                        scaleX = s
                        scaleY = s
                    }
            ) { drawMiniApp(card, line, ui.accent) }
            // الزر وهو يتحول لواجهة
            Canvas(Modifier.fillMaxSize()) { drawMiniMorph(miniProgress(clock.value, f), ui.accent, screenBg, card, ui.text) }
        }
        Spacer(Modifier.height(10.dp))
        Text(speed.label, color = lerpC(ui.text, ui.accent, sel), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(caption, color = ui.subText, fontSize = 12.sp)
    }
}

/* ------------------------------------------------------------------ */
/*  اللوحة: قراءة السرعة + المدة + شريط الاختيار                       */
/* ------------------------------------------------------------------ */
@Composable
private fun SpeedDial(ui: UiCtx, settings: SettingsStore) {
    val speed = settings.animSpeed
    val ms = (AnimOpenMs * speed.factor).roundToInt()
    val msAnim by animateIntAsState(ms, tween(450), label = "speedMs")
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .background(ui.cardBg)
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(tr("السرعة الحالية", "Current speed"), color = ui.subText, fontSize = 13.sp)
                Crossfade(targetState = speed, animationSpec = tween(250), label = "speedBig") { s ->
                    Text(s.label, color = ui.text, fontSize = 46.sp, fontWeight = FontWeight.Bold)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(tr("مدة الانتقال", "Transition time"), color = ui.subText, fontSize = 13.sp)
                Text(
                    "$msAnim ms", color = ui.accent, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    style = TextStyle(textDirection = TextDirection.Ltr)
                )
            }
        }
        SpeedRail(ui, settings)
        Row(Modifier.fillMaxWidth()) {
            AnimSpeed.values().forEach { s ->
                val cap = when (s) {
                    AnimSpeed.Fast -> tr("أسرع", "Faster")
                    AnimSpeed.Normal -> tr("الافتراضي", "Default")
                    AnimSpeed.Slow -> tr("أبطأ", "Slower")
                }
                Text(
                    cap, color = ui.subText, fontSize = 12.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun onAccentColor(c: Color): Color =
    if (0.299f * c.red + 0.587f * c.green + 0.114f * c.blue > 0.65f) Color(0xFF101828) else Color.White

/** شريط بثلاث محطات: يتحرك المؤشر بسبرنغ، وتقدر تضغط أو تسحب. */
@Composable
private fun SpeedRail(ui: UiCtx, settings: SettingsStore) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val all = AnimSpeed.values()
    val selIdx = settings.animSpeed.ordinal
    // كل شي داخل الشريط بإحداثيات مطلقة (يسار→يمين)، ونحول للترتيب حسب لغة التطبيق
    val selAbs = if (rtl) 2 - selIdx else selIdx
    val thumb = remember { Animatable(selAbs.toFloat()) }
    LaunchedEffect(selAbs) {
        thumb.animateTo(selAbs.toFloat(), spring(dampingRatio = 0.72f, stiffness = 320f))
    }
    val onAccent = onAccentColor(ui.accent)

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(CircleShape)
                .background(ui.fieldBg)
                .pointerInput(rtl) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        fun pick(x: Float) {
                            val abs = ((x / size.width) * 3f).toInt().coerceIn(0, 2)
                            val idx = if (rtl) 2 - abs else abs
                            if (settings.animSpeed.ordinal != idx) settings.updateAnimSpeed(all[idx])
                        }
                        pick(down.position.x)
                        horizontalDrag(down.id) { change ->
                            pick(change.position.x)
                            change.consume()
                        }
                    }
                }
        ) {
            val slotW = maxWidth / 3
            // المؤشر
            Box(
                Modifier
                    .absoluteOffset { IntOffset((thumb.value * slotW.toPx()).roundToInt(), 0) }
                    .width(slotW)
                    .fillMaxHeight()
                    .padding(5.dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(ui.accent, ui.accent.copy(alpha = 0.78f))))
            )
            // الأرقام فوق المؤشر
            Row(Modifier.fillMaxSize()) {
                for (abs in 0..2) {
                    val idx = if (rtl) 2 - abs else abs
                    val on = idx == selIdx
                    val col by animateColorAsState(if (on) onAccent else ui.text, tween(250), label = "railCol")
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Text(all[idx].label, color = col, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ */
/*  الزر في الإعدادات                                                    */
/* ------------------------------------------------------------------ */
@Composable
private fun AnimSpeedRowContent(ui: UiCtx, settings: SettingsStore) {
    Row(
        Modifier.fillMaxSize().padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IosIcon(R.drawable.ic_row_speed, IosColors.Orange)
        Spacer(Modifier.width(12.dp))
        Text(tr("سرعة الانيميشن", "Animation speed"), color = ui.text, fontSize = 17.sp, maxLines = 1)
        Spacer(Modifier.weight(1f))
        Text(settings.animSpeed.label, color = ui.subText, fontSize = 17.sp, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        IosChevron(ui)
    }
}

/**
 * زر "سرعة الانيميشن" (منفصل مثل زر اللغة): هو نفسه يتحرك ويكبر ويتحول للواجهة.
 */
@Composable
fun AnimSpeedButton(ui: UiCtx, settings: SettingsStore, modifier: Modifier = Modifier) {
    val screen = LocalAnimSpeedScreen.current
    // نحتفظ بالإحداثيات ونقرأ الحدود لحظة الضغط (أدق من آخر onGloballyPositioned لو كان في سحب/حركة)
    val coords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .onGloballyPositioned { coords[0] = it }
            .clip(RoundedCornerShape(percent = 50))
            .background(ui.cardBg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                val c = coords[0]
                if (c != null && c.isAttached) screen?.open(c.boundsInWindow())
            }
    ) {
        AnimSpeedRowContent(ui, settings)
    }
}
