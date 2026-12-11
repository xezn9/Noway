package com.xezn.imageresizer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import io.github.neoruaa.glasmio.core.GlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.core.LocalGlassColors
import io.github.neoruaa.glasmio.core.defaultGlassColors
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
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
import io.github.neoruaa.glasmio.glass.render.Backdrop
import io.github.neoruaa.glasmio.glass.render.drawBackdrop
import io.github.neoruaa.glasmio.glass.render.effects.blur
import io.github.neoruaa.glasmio.glass.render.effects.lens
import io.github.neoruaa.glasmio.glass.render.effects.vibrancy
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle

/** خلفية كل الصفحة، تستعملها القوائم المنبثقة (تنرسم بنافذة منفصلة) */
val LocalPageBackdrop = staticCompositionLocalOf<Backdrop?> { null }

class UiCtx(
    val backdrop: Backdrop,
    val dark: Boolean,
    val accent: Color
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

/** يطبق إعدادات المستخدم (الشفافية والضبابية) على مكونات Glasmio */
@Composable
fun ProvideUserGlass(dark: Boolean, accent: Color, content: @Composable () -> Unit) {
    val glass = LocalGlass.current
    val base = defaultGlassColors(dark, accent)
    val k = glass.tintScale
    val colors = base.copy(
        container = base.container.copy(alpha = (base.container.alpha * k).coerceIn(0.12f, 1f)),
        prominentContainer = base.prominentContainer.copy(
            alpha = (base.prominentContainer.alpha * k).coerceIn(0.12f, 1f)
        )
    )
    CompositionLocalProvider(
        LocalGlassColors provides colors,
        // الافتراضي 1/3 يعطي 0.5 (القيمة الأصلية للمكتبة)
        LocalGlassAppearance provides GlassAppearance(glassDiffusion = (glass.blur * 1.5f).coerceIn(0f, 1f)),
        content = content
    )
}

/** زر Liquid Glass من Glasmio (بتوهج وحركة الضغط مالتها) */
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
    ProvideUserGlass(ui.dark, tint) {
        GlassSurface(
            modifier = modifier
                .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
                .height(54.dp),
            backdrop = ui.backdrop,
            shape = Capsule(),
            emphasis = GlassEmphasis.Prominent,
            enabled = enabled,
            refractionHeight = 12.dp * glass.lensScale,
            refractionAmount = 24.dp * glass.lensScale,
            onClick = onClick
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
