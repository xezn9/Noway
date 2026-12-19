@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.xezn.imageresizer

import androidx.compose.animation.core.Animatable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import kotlin.math.hypot
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween as rawTween
import androidx.compose.animation.core.spring as rawSpring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay as rawDelay
import kotlinx.coroutines.launch

/*
 * واجهة "سرعة الانيميشن": شاشة كاملة (مثل واجهة "ثيم التطبيق") تنفتح بدائرة تكبر من الزر.
 * فيها بطاقة لكل سرعة (0.5x / 1x / 1.2x) وكل بطاقة تشغّل معاينة حية بنفس سرعتها،
 * فتقارن بعينك قبل ما تختار. الضغط على بطاقة يختار السرعة ويطبقها فوراً.
 *
 * الاستعمال: LocalAnimSpeedScreen.current?.open(نقطة الفتح)
 */
class AnimSpeedScreenState {
    var visible by mutableStateOf(false)
        private set
    var mounted by mutableStateOf(false)
    var origin = Offset.Zero
        private set
    val progress = Animatable(0f)

    fun open(from: Offset) {
        origin = from
        mounted = true
        visible = true
    }

    fun close() {
        visible = false
    }
}

val LocalAnimSpeedScreen = staticCompositionLocalOf<AnimSpeedScreenState?> { null }

private val AnimOpenEasing = CubicBezierEasing(0.33f, 0f, 0.15f, 1f)
private val AnimCloseEasing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

@Composable
fun AnimSpeedOverlay(state: AnimSpeedScreenState, ui: UiCtx, settings: SettingsStore) {
    LaunchedEffect(state.visible) {
        if (state.visible) {
            // ننتظر كم إطار لين يستقر أول تركيب، وبعدها نشغّل الدائرة
            repeat(3) { withFrameNanos { } }
            state.progress.animateTo(1f, tween(700, easing = AnimOpenEasing))
        } else {
            state.progress.animateTo(0f, tween(450, easing = AnimCloseEasing))
            state.mounted = false
        }
    }
    if (!state.mounted) return
    BackHandler(state.visible) { state.close() }

    var rootOrigin by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootOrigin = it.positionInWindow() }
            .graphicsLayer {
                // الواجهة تكبر شوي مع الدائرة (من نقطة اللمسة)
                val p = state.progress.value
                val o = state.origin - rootOrigin
                val sc = 0.94f + 0.06f * p
                scaleX = sc
                scaleY = sc
                transformOrigin = TransformOrigin(
                    (o.x / size.width).coerceIn(0f, 1f), (o.y / size.height).coerceIn(0f, 1f)
                )
            }
            .drawWithContent {
                val p = state.progress.value
                if (p >= 1f) {
                    drawContent()
                } else {
                    val o = state.origin - rootOrigin
                    val far = maxOf(
                        hypot(o.x, o.y),
                        hypot(size.width - o.x, o.y),
                        hypot(o.x, size.height - o.y),
                        hypot(size.width - o.x, size.height - o.y)
                    )
                    val path = Path().apply { addOval(Rect(o, far * p)) }
                    clipPath(path) { this@drawWithContent.drawContent() }
                }
            }
            .background(if (ui.dark) Color.Black else Color(0xFFF4F4F7))
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
    ) {
        // لمسة لون التطبيق من فوق
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(ui.accent.copy(alpha = 0.35f), Color.Transparent), endY = 900f))
        )
        AnimSpeedContent(ui, settings, state)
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
        // العناصر تطلع وحدة وحدة بعد ما الدائرة تبدأ تنفتح
        fun Modifier.stagger(i: Int): Modifier = this.graphicsLayer {
            val a = ((state.progress.value - 0.25f - i * 0.1f) / 0.45f).coerceIn(0f, 1f)
            alpha = a
            translationY = (1f - a) * 24.dp.toPx()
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
                "هيج راح تصير الحركات بكل سرعة. اضغط على البطاقة لاختيار السرعة.",
                "This is how animations will look at each speed. Tap a card to choose it."
            ),
            color = ui.subText, fontSize = 15.sp,
            modifier = Modifier.padding(horizontal = 4.dp).stagger(1)
        )
        AnimSpeed.values().forEachIndexed { i, speed ->
            Box(Modifier.stagger(i + 2)) {
                SpeedCard(ui, speed, selected = settings.animSpeed == speed) { settings.updateAnimSpeed(speed) }
            }
        }
    }
}

@Composable
private fun SpeedCard(ui: UiCtx, speed: AnimSpeed, selected: Boolean, onClick: () -> Unit) {
    val caption = when (speed) {
        AnimSpeed.Fast -> tr("أسرع", "Faster")
        AnimSpeed.Normal -> tr("الافتراضي", "Default")
        AnimSpeed.Slow -> tr("أبطأ", "Slower")
    }
    val shape = RoundedCornerShape(26.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(ui.cardBg)
            .border(2.dp, if (selected) ui.accent else Color.Transparent, shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(speed.label, color = ui.text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(caption, color = ui.subText, fontSize = 14.sp)
            }
            // علامة الاختيار
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (selected) ui.accent else ui.fieldBg),
                contentAlignment = Alignment.Center
            ) {
                if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(Color.White))
            }
        }
        SpeedPreview(ui, speed.factor)
    }
}

/**
 * معاينة حية: كرة تتحرك بسبرنغ (فيها ارتداد)، وشريط يمتلي بـ tween.
 * نستخدم نسخ المكتبة الأصلية (rawTween / rawSpring) ونضرب بمضروب البطاقة بنفسنا،
 * لأن tween و spring حق التطبيق تقرأ السرعة المختارة حالياً، والمعاينة لازم تعرض كل سرعة بنفس الوقت.
 */
@Composable
private fun SpeedPreview(ui: UiCtx, f: Float) {
    val ballPos = remember { Animatable(0f) }
    val barFill = remember { Animatable(0f) }

    LaunchedEffect(f) {
        while (true) {
            // رايح: الكرة بسبرنغ (فيها ارتداد) والشريط يمتلي
            ballPos.snapTo(0f)
            barFill.snapTo(0f)
            coroutineScope {
                launch { ballPos.animateTo(1f, rawSpring(dampingRatio = 0.62f, stiffness = 130f / (f * f))) }
                launch { barFill.animateTo(1f, rawTween((900 * f).roundToInt(), easing = FastOutSlowInEasing)) }
            }
            rawDelay((650 * f).toLong())
            // راجع
            coroutineScope {
                launch { ballPos.animateTo(0f, rawTween((700 * f).roundToInt(), easing = FastOutSlowInEasing)) }
                launch { barFill.animateTo(0f, rawTween((500 * f).roundToInt(), easing = FastOutSlowInEasing)) }
            }
            rawDelay((450 * f).toLong())
        }
    }

    val ballSize = 30.dp
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // مسار الكرة (مع هامش جانبي حتى ارتداد السبرنغ يبقى داخل البطاقة)
        BoxTrack(ui, height = 36.dp) { trackWidth ->
            val travel = trackWidth - ballSize - 14.dp
            Box(
                Modifier
                    .padding(start = 4.dp)
                    .offset(x = travel * ballPos.value)
                    .align(Alignment.CenterStart)
                    .size(ballSize)
                    .clip(CircleShape)
                    .background(ui.accent)
            )
        }
        // شريط التعبئة
        Box(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(CircleShape)
                .background(ui.fieldBg)
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = barFill.value.coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(if (rtl) 1f else 0f, 0.5f)
                    }
                    .background(ui.accent, CircleShape)
            )
        }
    }
}

/** مسار أفقي بخلفية خفيفة؛ يعطي المحتوى عرض المسار الفعلي. */
@Composable
private fun BoxTrack(
    ui: UiCtx,
    height: Dp,
    content: @Composable androidx.compose.foundation.layout.BoxScope.(trackWidth: Dp) -> Unit
) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .background(ui.fieldBg)
    ) {
        this.content(maxWidth)
    }
}

/**
 * زر "سرعة الانيميشن" (منفصل مثل زر اللغة): يفتح الواجهة بدائرة تكبر من مكان الزر.
 */
@Composable
fun AnimSpeedButton(ui: UiCtx, settings: SettingsStore, modifier: Modifier = Modifier) {
    val screen = LocalAnimSpeedScreen.current
    var center by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .onGloballyPositioned { center = it.boundsInWindow().center }
            .clip(RoundedCornerShape(percent = 50))
            .background(ui.cardBg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                screen?.open(center)
            }
    ) {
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
}
