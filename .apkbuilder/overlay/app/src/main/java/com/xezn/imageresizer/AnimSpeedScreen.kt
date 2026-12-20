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
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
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
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCanvasBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioSwitch
import com.xezn.imageresizer.anim.mosaicPath
import com.xezn.imageresizer.anim.seg
import com.xezn.imageresizer.anim.tabStyleEase
import com.xezn.imageresizer.anim.tabStyleMs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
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
        // العناصر تطلع وحدة وحدة بعد ما الحاوية تبدأ تنفتح (آخر عنصر يكتمل قبل نهاية الفتح)
        fun Modifier.stagger(i: Int): Modifier = this.graphicsLayer {
            val a = asEase((state.progress.value - 0.34f - i * 0.04f) / 0.32f)
            alpha = a
            translationY = (1f - a) * 26.dp.toPx()
        }

        Row(Modifier.fillMaxWidth().stagger(0), verticalAlignment = Alignment.CenterVertically) {
            Text(
                tr("الإنيميشن", "Animation"),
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
                "اختر سرعة الحركات وأسلوب التنقل بين التبويبات وحركة الشريط السفلي.",
                "Choose the animation speed, how tabs switch, and the bottom bar motion."
            ),
            color = ui.subText, fontSize = 15.sp,
            modifier = Modifier.padding(horizontal = 4.dp).stagger(1)
        )

        // ---- السرعة ----
        SectionLabel(
            ui,
            tr("السرعة", "Speed"),
            tr(
                "هيج يصير انتقال الواجهات بكل سرعة. اضغط على الجهاز أو حرّك الشريط لاختيار السرعة.",
                "This is how screen transitions look at each speed. Tap a phone or drag the slider to choose."
            ),
            Modifier.stagger(2)
        )
        Box(Modifier.stagger(3)) { SpeedStage(ui, settings, ready) }
        Box(Modifier.stagger(4)) { SpeedDial(ui, settings) }

        // ---- انيميشن التنقل بين التبويبات ----
        SectionLabel(
            ui,
            tr("التنقل بين التبويبات", "Tab transition"),
            tr(
                "الأبعاد، الحجم، الصيغة، الإعدادات. اضغط على الجهاز لاختيار الأسلوب.",
                "Dimensions, Size, Format, Settings. Tap a phone to choose the style."
            ),
            Modifier.stagger(5)
        )
        Box(Modifier.stagger(6)) { TabAnimStage(ui, settings, ready) }

        // ---- حركة الشريط السفلي (انتقلت من واجهة ثيم التطبيق) ----
        SectionLabel(
            ui,
            tr("حركة الشريط السفلي", "Bottom bar motion"),
            tr(
                "يصغّر الشريط السفلي شوي لما تنزل بالصفحة، ويرجع لحجمه الطبيعي لما تطلع.",
                "Slightly shrinks the bottom bar as you scroll down and restores it when you scroll up."
            ),
            Modifier.stagger(7)
        )
        Box(Modifier.stagger(7)) { BarShrinkSection(ui, settings) }

        Text(
            tr(
                "الاختيار ينطبق فوراً على كل حركات التطبيق.",
                "Your choice applies instantly to every animation in the app."
            ),
            color = ui.subText, fontSize = 13.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).stagger(7)
        )
    }
}

@Composable
private fun SectionLabel(ui: UiCtx, title: String, sub: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, color = ui.text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text(sub, color = ui.subText, fontSize = 14.sp)
    }
}

/* ------------------------------------------------------------------ */
/*  حركة الشريط السفلي: تصغير + إخفاء التسمية + معاينة                  */
/* ------------------------------------------------------------------ */
@Composable
private fun BarShrinkSection(ui: UiCtx, settings: SettingsStore) {
    IosGroup(ui) {
        IosRow(
            ui, tr("تصغير الشريط السفلي", "Shrink bottom bar"),
            icon = R.drawable.ic_row_app, iconBg = IosColors.Green, titleMaxLines = 2
        ) {
            GlasmioControls(ui) {
                GlasmioSwitch(
                    checked = settings.barShrinkEnabled,
                    onCheckedChange = { settings.updateBarShrink(it) },
                    backdrop = rememberCanvasBackdrop(ui.cardBg)
                )
            }
        }
        IosDivider(ui)
        IosRow(
            ui, tr("اختفاء التسمية أثناء التصغير", "Hide labels while shrunk"),
            icon = R.drawable.ic_row_text, iconBg = IosColors.Blue, titleMaxLines = 2
        ) {
            GlasmioControls(ui) {
                GlasmioSwitch(
                    checked = settings.barHideLabels,
                    onCheckedChange = { settings.updateBarHideLabels(it) },
                    backdrop = rememberCanvasBackdrop(ui.cardBg)
                )
            }
        }
        IosDivider(ui)
        BarShrinkDemo(ui, Modifier.padding(16.dp), hideLabels = settings.barHideLabels)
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
/*  انيميشن التنقل بين التبويبات: الموجة (الأساسي) / انزلاق جانبي       */
/* ------------------------------------------------------------------ */
private const val TabStepMs = 2000f      // كل خطوة: صفحة ثابتة ثم انتقال للتالية
private const val TabCycleMs = 8000f     // 4 خطوات
private const val TabGoMs = 500f         // لحظة بدء الانتقال داخل الخطوة
/** التسلسل المعروض: الأبعاد ← الإعدادات ← الحجم ← الصيغة ← الأبعاد (فيه دخول من اليمين ومن اليسار) */
private val TabSeq = intArrayOf(0, 3, 1, 2)

/** مكان زر التبويب بالشريط السفلي المصغّر (نسبة من العرض): بالعربي الأبعاد يمين، وبالإنجليزي يسار */
private fun tabX(i: Int, rtl: Boolean): Float = if (rtl) 0.815f - 0.21f * i else 0.185f + 0.21f * i

/** صفحة مصغّرة لكل تبويب (تخطيط مختلف لكل وحدة حتى يبين التبديل) */
private fun DrawScope.drawMiniPage(i: Int, card: Color, text: Color, accent: Color, a: Float = 1f) {
    val w = size.width
    val h = size.height
    fun rr(c: Color, x: Float, y: Float, bw: Float, bh: Float, r: Float) =
        drawRoundRect(c, Offset(w * x, h * y), Size(w * bw, h * bh), CornerRadius(w * r))
    val cardA = card.copy(alpha = a)
    val line = text.copy(alpha = 0.22f * a)
    rr(text.copy(alpha = 0.85f * a), 0.10f, 0.07f, 0.28f + 0.06f * i, 0.034f, 0.02f)
    when (i) {
        0 -> { // الأبعاد: بطاقة بثلاث صفوف + حقلين
            rr(cardA, 0.08f, 0.16f, 0.84f, 0.34f, 0.09f)
            for (k in 0..2) {
                val y = 0.22f + k * 0.105f
                drawCircle(accent.copy(alpha = 0.85f * a), w * 0.04f, Offset(w * 0.19f, h * y))
                rr(line, 0.29f, y - 0.013f, 0.45f, 0.026f, 0.015f)
            }
            rr(cardA, 0.08f, 0.54f, 0.40f, 0.13f, 0.07f)
            rr(cardA, 0.52f, 0.54f, 0.40f, 0.13f, 0.07f)
        }
        1 -> { // الحجم: صورة + سلايدرين
            rr(accent.copy(alpha = 0.35f * a), 0.08f, 0.16f, 0.84f, 0.30f, 0.09f)
            drawCircle(accent.copy(alpha = 0.9f * a), w * 0.07f, Offset(w * 0.5f, h * 0.31f))
            for (k in 0..1) {
                val y = 0.53f + k * 0.09f
                rr(cardA, 0.08f, y, 0.84f, 0.045f, 0.02f)
                drawCircle(accent.copy(alpha = a), w * 0.035f, Offset(w * (0.3f + 0.3f * k), h * (y + 0.0225f)))
            }
        }
        2 -> { // الصيغة: ثلاث شرائح + بطاقة
            for (k in 0..2) {
                rr(if (k == 1) accent.copy(alpha = 0.9f * a) else cardA, 0.08f + 0.29f * k, 0.16f, 0.26f, 0.12f, 0.06f)
            }
            rr(cardA, 0.08f, 0.34f, 0.84f, 0.30f, 0.09f)
            for (k in 0..2) rr(line, 0.16f, 0.40f + k * 0.075f, 0.62f - 0.1f * k, 0.026f, 0.015f)
        }
        else -> { // الإعدادات: أيقونة + قائمة ملونة
            drawCircle(accent.copy(alpha = 0.9f * a), w * 0.08f, Offset(w * 0.5f, h * 0.21f))
            rr(cardA, 0.08f, 0.34f, 0.84f, 0.42f, 0.09f)
            val cols = listOf(IosColors.Orange, IosColors.Blue, IosColors.Green, IosColors.Purple)
            for (k in 0..3) {
                val y = 0.385f + k * 0.1f
                rr(cols[k].copy(alpha = a), 0.14f, y, 0.09f, 0.055f, 0.025f)
                rr(line, 0.28f, y + 0.015f, 0.5f - 0.05f * k, 0.026f, 0.015f)
            }
        }
    }
}

private fun DrawScope.drawMiniTabBar(sel: Int, rtl: Boolean, accent: Color, card: Color, text: Color) {
    val w = size.width
    val h = size.height
    drawRoundRect(card, Offset(w * 0.08f, h * 0.88f), Size(w * 0.84f, h * 0.09f), CornerRadius(h * 0.045f))
    for (i in 0..3) {
        val cx = w * tabX(i, rtl)
        val cy = h * 0.925f
        if (i == sel) {
            drawRoundRect(accent, Offset(cx - w * 0.085f, cy - h * 0.032f), Size(w * 0.17f, h * 0.064f), CornerRadius(h * 0.032f))
        } else {
            drawCircle(text.copy(alpha = 0.35f), w * 0.022f, Offset(cx, cy))
        }
    }
}

/** معاينة التنقل بين التبويبات عند الزمن t من الدورة المشتركة: نفس مدد ومنحنيات الانتقال الحقيقي × مضروب السرعة */
private fun DrawScope.drawTabPreview(
    style: Int, t: Float, f: Float, rtl: Boolean, accent: Color, card: Color, text: Color
) {
    val w = size.width
    val h = size.height
    val step = (t / TabStepMs).toInt().coerceIn(0, 3)
    val local = t - step * TabStepMs
    val cur = TabSeq[step]
    val next = TabSeq[(step + 1) % 4]
    val dur = tabStyleMs(style) * f
    val x = ((local - TabGoMs) / dur).coerceIn(0f, 1f)
    val p = tabStyleEase(style).transform(x)
    // اتجاه الدخول يتبع مؤشر الشريط: المؤشر يروح يسار ← تطلع من اليمين (+1)، يروح يمين ← من اليسار (-1)
    val dir = if (tabX(next, rtl) < tabX(cur, rtl)) 1f else -1f
    when {
        local < TabGoMs -> drawMiniPage(cur, card, text, accent)
        x >= 1f -> drawMiniPage(next, card, text, accent)
        style == 2 -> {
            // مكعب: وجهان يدوران حول الخط الفاصل (تقريب بتضييق العرض مع ميلان بسيط بالارتفاع)
            val seam = if (dir > 0f) w * (1f - p) else w * p
            val cNew = cos(Math.toRadians(90.0 * (1f - p)).toFloat().toDouble()).toFloat()
            val cOld = cos(Math.toRadians(90.0 * p).toFloat().toDouble()).toFloat()
            translate(left = -dir * w * p) {
                scale(cOld, 0.9f + 0.1f * cOld, pivot = Offset(seam, h / 2f)) {
                    drawMiniPage(cur, card, text, accent, a = 1f - 0.65f * p)
                }
            }
            translate(left = dir * w * (1f - p)) {
                scale(cNew, 0.9f + 0.1f * cNew, pivot = Offset(seam, h / 2f)) {
                    drawMiniPage(next, card, text, accent, a = 0.35f + 0.65f * p)
                }
            }
        }
        style == 3 -> {
            // عمق: القديمة تبتعد وتخفت، والجديدة تقرب من الأمام وتتوضح
            translate(left = -dir * w * 0.12f * p) {
                scale(1f - 0.10f * p, pivot = Offset(w / 2f, h / 2f)) {
                    drawMiniPage(cur, card, text, accent, a = 1f - seg(p, 0f, 0.7f))
                }
            }
            translate(left = dir * w * 0.12f * (1f - p)) {
                scale(1.10f - 0.10f * p, pivot = Offset(w / 2f, h / 2f)) {
                    drawMiniPage(next, card, text, accent, a = seg(p, 0.08f, 0.75f))
                }
            }
        }
        style == 4 -> {
            // قلب: الصفحة تنقلب بمكانها (نص الحركة للقديمة ونصها للجديدة)، نقرّبها بتضييق العرض
            val first = p < 0.5f
            val ang = if (first) 180.0 * p else 180.0 * (1f - p)
            val cs = cos(Math.toRadians(ang)).toFloat().coerceAtLeast(0f)
            val dip = 1f - 0.08f * kotlin.math.sin(Math.PI * p).toFloat()
            scale(cs * dip, (0.9f + 0.1f * cs) * dip, pivot = Offset(w / 2f, h / 2f)) {
                drawMiniPage(if (first) cur else next, card, text, accent)
            }
        }
        style == 5 -> {
            // فسيفساء: مربعات تنكشف بالتتابع قطرياً من جهة المؤشر
            val inPath = mosaicPath(dir, p, w, h, false)
            val outPath = mosaicPath(dir, p, w, h, true)
            clipPath(outPath) {
                scale(1f - 0.05f * p, pivot = Offset(w / 2f, h / 2f)) {
                    drawMiniPage(cur, card, text, accent, a = 1f - 0.4f * p)
                }
            }
            clipPath(inPath) {
                scale(1.08f - 0.08f * p, pivot = Offset(w / 2f, h / 2f)) {
                    drawMiniPage(next, card, text, accent)
                }
            }
        }
        style == 1 -> {
            val nx = dir * w * (1f - p)
            val l = if (dir > 0f) 0f else w * p
            val r = if (dir > 0f) w * (1f - p) else w
            clipRect(l, 0f, r, h) {
                translate(left = -dir * w * 0.25f * p) {
                    scale(1f - 0.06f * p, pivot = Offset(w / 2f, h / 2f)) {
                        drawMiniPage(cur, card, text, accent, a = 1f - 0.6f * p)
                    }
                }
            }
            translate(left = nx) { drawMiniPage(next, card, text, accent) }
        }
        else -> {
            // موجة دائرية تنتشر من زر التبويب
            val c = Offset(w * tabX(next, rtl), h * 0.925f)
            val startR = w * 0.06f
            val maxR = hypot(max(c.x, w - c.x), max(c.y, h - c.y)) + w * 0.1f
            val rad = startR + (maxR - startR) * p
            val circle = Path().apply { addOval(Rect(c, rad)) }
            clipPath(circle, ClipOp.Difference) {
                scale(1f - 0.08f * p, pivot = c) { drawMiniPage(cur, card, text, accent, a = 1f - 0.55f * p) }
            }
            clipPath(circle) {
                scale(1.04f - 0.04f * p, pivot = c) { drawMiniPage(next, card, text, accent) }
            }
            drawCircle(accent.copy(alpha = 0.8f * (1f - p)), rad, c, style = Stroke(w * 0.012f))
        }
    }
    drawMiniTabBar(if (local >= TabGoMs) next else cur, rtl, accent, card, text)
}

@Composable
private fun TabAnimStage(ui: UiCtx, settings: SettingsStore, ready: Boolean) {
    // ساعة وحدة للخيارين: يبدأون ويتبدلون بنفس اللحظة بعد ما تكتمل الواجهة
    val clock = remember { mutableStateOf(0f) }
    LaunchedEffect(ready) {
        clock.value = 0f
        if (ready) {
            var start = -1L
            while (true) {
                withFrameNanos { n ->
                    if (start < 0L) start = n
                    clock.value = ((n - start) / 1_000_000f) % TabCycleMs
                }
            }
        }
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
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
                tr("معاينة التنقل", "Navigation preview"),
                color = ui.subText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold
            )
        }
        val options = listOf(
            Triple(0, tr("الموجة", "Ripple"), tr("الأساسي · تنتشر من زر التبويب", "Default · spreads from the tab")),
            Triple(1, tr("انزلاق جانبي", "Side slide"), tr("تتبع مؤشر الشريط · المؤشر يسار تطلع من اليمين، والمؤشر يمين تطلع من اليسار", "Follows the bar indicator · indicator left: enters from the right, indicator right: enters from the left")),
            Triple(2, tr("مكعب", "3D cube"), tr("الصفحات تدور كوجوه مكعب باتجاه المؤشر", "Pages turn like cube faces toward the indicator")),
            Triple(3, tr("عمق", "Depth"), tr("الصفحة تقرب وتتوضح بتركيز وغبش ناعم", "Pages pull into focus with a soft blur")),
            Triple(4, tr("قلب", "Flip"), tr("الصفحة تنقلب بمكانها وتنكشف الجديدة من ظهرها", "The page flips in place and the new one appears on its back")),
            Triple(5, tr("فسيفساء", "Mosaic"), tr("مربعات صغيرة تنكشف بالتتابع من جهة المؤشر", "Small tiles reveal one after another from the indicator's side"))
        )
        for (rowOpts in options.chunked(2)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                for ((id, title, caption) in rowOpts) {
                    Box(Modifier.weight(1f)) {
                        TabAnimOption(
                            ui, style = id, selected = settings.tabAnim == id, clock = clock,
                            speed = settings.animSpeed, rtl = rtl,
                            title = title, caption = caption
                        ) { settings.updateTabAnim(id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TabAnimOption(
    ui: UiCtx,
    style: Int,
    selected: Boolean,
    clock: State<Float>,
    speed: AnimSpeed,
    rtl: Boolean,
    title: String,
    caption: String,
    onClick: () -> Unit
) {
    val sel by animateFloatAsState(if (selected) 1f else 0f, tween(320), label = "tabOptSel")
    val phoneShape = RoundedCornerShape(20.dp)
    val screenBg = if (ui.dark) Color.Black else Color(0xFFF4F4F7)
    val card = ui.cardBg
    val f = speed.factor
    Column(
        Modifier
            .graphicsLayer {
                alpha = 0.55f + 0.45f * sel
                val s = 0.96f + 0.04f * sel
                scaleX = s
                scaleY = s
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.62f)
                .clip(phoneShape)
                .background(screenBg)
                .border(2.dp, lerpC(ui.text.copy(alpha = 0.16f), ui.accent, sel), phoneShape)
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawTabPreview(style, clock.value, f, rtl, ui.accent, card, ui.text)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(title, color = lerpC(ui.text, ui.accent, sel), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(caption, color = ui.subText, fontSize = 12.sp, textAlign = TextAlign.Center)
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
        Text(tr("الإنيميشن", "Animation"), color = ui.text, fontSize = 17.sp, maxLines = 1)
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
