package com.xezn.imageresizer

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlin.math.max

/*
 * موجة الجزيرة: لما تنضغط الجزيرة (CameraDrop.kt) تطلع منها موجة مائية: حزمة أمواج (عدة قمم وقيعان) تنتشر بشكل دوائر
 * من الجزيرة للخارج، وكل المحتوى يتموّج معها مثل سطح ماء انرمت عليه قطرة، وتخف تدريجياً لين تهدأ.
 * فيها لمعة/ظل خفيف على القمم والقيعان حتى تبين مثل الماء. بدون أي حلقة ملونة.
 *
 * الحالة (progress/center) تكتبها الجزيرة، والـ Modifier هذا ينحط على حاوية محتوى التطبيق.
 * يحتاج Android 13+ (AGSL)؛ قبلها ما فيه موجة (الجزيرة تنبض بس).
 */
object IslandWave {
    /** 0 = ما فيه موجة، (0..1) = الموجة شغالة. */
    var progress by mutableFloatStateOf(0f)

    /** مركز الموجة (مركز الجزيرة) بإحداثيات الشاشة. */
    var center by mutableStateOf(Offset.Zero)

    /** نصف قطر البداية (نصف قطر الجزيرة) بالبكسل. */
    var startR by mutableFloatStateOf(0f)
}

private const val ISLAND_WAVE_SHADER = """
uniform shader content;
uniform float2 center;
uniform float radius;
uniform float sigma;
uniform float k;
uniform float amount;
half4 main(float2 p) {
  float2 d = p - center;
  float dist = max(length(d), 1.0);
  float x = dist - radius;
  // غلاف الحزمة: الأمواج قوية حول مقدمة الموجة وتخف قدامها وورايها
  float env = exp(-(x * x) / (2.0 * sigma * sigma));
  float ph = x * k;
  float disp = amount * env * sin(ph);
  half4 c = content.eval(p - (d / dist) * disp);
  // ظل/لمعة خفيفة حسب ميل الموجة (مثل ضوء على سطح الماء)
  float shade = 0.09 * env * cos(ph) * min(amount / 1.0, 1.0);
  c.rgb = min(c.rgb * half(1.0 + shade), c.aaa);
  return c;
}
"""

@Composable
fun Modifier.islandWave(): Modifier {
    val shader = remember {
        if (Build.VERSION.SDK_INT >= 33) runCatching { RuntimeShader(ISLAND_WAVE_SHADER) }.getOrNull() else null
    } ?: return this
    return this.graphicsLayer {
        val t = IslandWave.progress
        if (t <= 0f || t >= 1f) {
            renderEffect = null
            return@graphicsLayer
        }
        val c = IslandWave.center
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val sigma = 120.dp.toPx()
        // الحزمة تطلع كلها من الشاشة بالنهاية (نضيف 3 سيغما)
        val maxR = hypot(max(c.x, w - c.x), max(c.y, h - c.y)) + sigma * 3f
        val startR = IslandWave.startR
        val r = startR + (maxR - startR) * t
        val ramp = (t / 0.06f).coerceAtMost(1f)      // بداية ناعمة بدون قفزة
        val force = 1f - t * t                         // قوية أغلب الطريق وتهدأ بالنهاية
        shader.setFloatUniform("center", c.x, c.y)
        shader.setFloatUniform("radius", r)
        shader.setFloatUniform("sigma", sigma)
        shader.setFloatUniform("k", (2.0 * Math.PI / 130.dp.toPx()).toFloat())   // طول الموجة ~130dp
        shader.setFloatUniform("amount", 15.dp.toPx() * force * ramp)
        renderEffect = android.graphics.RenderEffect
            .createRuntimeShaderEffect(shader, "content")
            .asComposeRenderEffect()
    }
}
