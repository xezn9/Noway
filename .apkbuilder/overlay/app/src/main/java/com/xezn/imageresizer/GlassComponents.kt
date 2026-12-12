package com.xezn.imageresizer

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import io.github.neoruaa.glasmio.glass.render.drawBackdrop as glasmioDrawBackdrop
import io.github.neoruaa.glasmio.glass.render.effects.blur as glasmioBlur
import io.github.neoruaa.glasmio.glass.render.effects.lens as glasmioLens
import io.github.neoruaa.glasmio.glass.render.effects.vibrancy as glasmioVibrancy
import io.github.neoruaa.glasmio.glass.render.highlight.Highlight
import androidx.compose.ui.graphics.compositeOver
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.LocalGlasmioDisplayCutoutFixEnabled
import io.github.neoruaa.glasmio.core.glasmioColorScheme
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface

class UiCtx(
    val backdrop: Backdrop,
    val dark: Boolean,
    val accent: Color,
    /** خلفية زجاج Glasmio (الخلفية فقط) */
    val glassBg: io.github.neoruaa.glasmio.glass.render.Backdrop
) {
    val text: Color get() = if (dark) Color.White else Color(0xFF101828)
    val subText: Color get() = if (dark) Color(0xFFB6BFD6) else Color(0xFF475467)
    val fieldBg: Color get() = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
    val glassSurface: Color get() = if (dark) Color(0xFF121212).copy(0.4f) else Color(0xFFFAFAFA).copy(0.4f)
}

/** بطاقة Liquid Glass حقيقية (blur + lens + highlight + shadow من مكتبة backdrop) */
fun Modifier.glassCard(ui: UiCtx, radius: Dp = 26.dp): Modifier = this
    .drawBackdrop(
        backdrop = ui.backdrop,
        shape = { RoundedRectangle(radius) },
        effects = {
            vibrancy()
            blur(8f.dp.toPx())
            lens(16f.dp.toPx(), 32f.dp.toPx())
        },
        onDrawSurface = { drawRect(ui.glassSurface) }
    )

/** زر Liquid Glass من Glasmio (GlassSurface بمادته الأصلية وحركة الضغط)، بنفس لون الزر القديم. */
@Composable
fun GlassButton(
    text: String,
    ui: UiCtx,
    modifier: Modifier = Modifier,
    tint: Color = ui.accent,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val glass = LocalGlass.current
    // اللون القديم كان tint شفاف فوق الخلفية، فنحسب نفس الناتج ونعطيه للزجاج
    val color = tint.copy(alpha = (0.75f * glass.tintScale).coerceIn(0.12f, 1f))
        .compositeOver(if (ui.dark) Color.Black else Color.White)

    CompositionLocalProvider(LocalGlasmioDisplayCutoutFixEnabled provides false) {
        GlasmioTheme(
            isDark = ui.dark,
            colorScheme = remember(ui.dark, ui.accent) { glasmioColorScheme(ui.dark, ui.accent) }
        ) {
            GlasmioBackdropProvider(ui.glassBg) {
                GlassSurface(
                    modifier = modifier
                        .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
                        .height(54.dp),
                    backdrop = ui.glassBg,
                    shape = Capsule(),
                    navigationSurfaceColor = color,
                    emphasis = GlassEmphasis.Prominent,
                    enabled = enabled,
                    // سلايدرات الضبابية والانكسار بالإعدادات تبقى تشتغل
                    frostRadius = 6.dp * glass.blur,
                    refractionHeight = 12.dp * glass.lensScale,
                    refractionAmount = 24.dp * glass.lensScale,
                    onClick = onClick,
                ) {
                    Text(
                        text = text,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                }
            }
        }
    }
}

/** بطاقة Liquid Glass من Glasmio بنفس لون البطاقة القديم (تتأثر بسلايدرات الإعدادات). */
@Composable
fun Modifier.glasmioCard(ui: UiCtx, radius: Dp): Modifier {
    val glass = LocalGlass.current
    val shape = RoundedCornerShape(radius)
    return this
        .glasmioDrawBackdrop(
            backdrop = ui.glassBg,
            shape = { shape },
            effects = {
                glasmioVibrancy()
                val bl = glass.blurDp.dp.toPx()
                if (bl > 0.3f) glasmioBlur(bl)
                val ls = glass.lensScale
                if (ls > 0.02f) glasmioLens(16.dp.toPx() * ls, 32.dp.toPx() * ls)
            },
            highlight = { Highlight(alpha = 0.8f) },
            shadow = null,
            onDrawSurface = {
                drawRect(ui.cardBg.copy(alpha = (glass.surfaceAlpha * 2.1f).coerceIn(0.15f, 1f)))
            }
        )
        // نقص المحتوى على حدود البطاقة (الصفوف وتأثير الضغط ما يطلعون برا)
        .clip(shape)
}

/** تبديل بين خيارات: مسار زجاجي + مؤشر زجاجي ملوّن */
@Composable
fun Segmented(
    ui: UiCtx,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawBackdrop(
                backdrop = ui.backdrop,
                shape = { Capsule() },
                effects = {
                    vibrancy()
                    blur(8f.dp.toPx())
                    lens(10f.dp.toPx(), 20f.dp.toPx())
                },
                onDrawSurface = { drawRect(ui.fieldBg) }
            )
            .padding(4.dp)
    ) {
        options.forEachIndexed { i, label ->
            val sel = i == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (sel) Modifier.drawBackdrop(
                            backdrop = ui.backdrop,
                            shape = { Capsule() },
                            effects = {
                                vibrancy()
                                lens(8f.dp.toPx(), 16f.dp.toPx())
                            },
                            onDrawSurface = { drawRect(ui.accent.copy(alpha = 0.85f)) }
                        ) else Modifier
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelect(i) }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (sel) Color.White else ui.text,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}


/**
 * تغبيش تدريجي بأعلى الشاشة (مثل HyperSpring): أي شي يمر تحت شريط الحالة يتغبّش،
 * والتأثير يقوى عند الحافة العليا ويختفي تدريجياً لتحت، بدون أي حد ظاهر.
 * طبقتين: ضبابية قوية تختفي بسرعة + ضبابية خفيفة تمتد أبعد، فيطلع الانتقال ناعم.
 */
@Composable
fun TopProgressiveBlur(backdrop: Backdrop, modifier: Modifier = Modifier) {
    val height = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 40.dp
    Box(modifier.fillMaxWidth().height(height)) {
        BlurFadeLayer(backdrop, blurDp = 20f, solidUntil = 0.10f, fadeEnd = 0.65f)
        BlurFadeLayer(backdrop, blurDp = 7f, solidUntil = 0.30f, fadeEnd = 1f)
    }
}

@Composable
private fun BlurFadeLayer(backdrop: Backdrop, blurDp: Float, solidUntil: Float, fadeEnd: Float) {
    val stops = buildList {
        add(0f to Color.Black)
        add(solidUntil to Color.Black)
        add(fadeEnd to Color.Transparent)
        if (fadeEnd < 1f) add(1f to Color.Transparent)
    }.toTypedArray()
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                // القناع: يحافظ على الأعلى ويمسح الأسفل تدريجياً
                drawRect(Brush.verticalGradient(*stops), blendMode = BlendMode.DstIn)
            }
            .drawBackdrop(
                backdrop = backdrop,
                shape = { RectangleShape },
                effects = { blur(blurDp.dp.toPx()) },
                highlight = null,
                shadow = null
            )
    )
}
