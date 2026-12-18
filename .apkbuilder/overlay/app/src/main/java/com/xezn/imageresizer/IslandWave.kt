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
 * موجة الجزيرة: لما تنضغط الجزيرة (CameraDrop.kt) تطلع منها موجة زجاجية تمر على الصفحة كلها: حافة الموجة تنحني
 * مثل زجاج سميك وتدفع المحتوى للخارج وتهدأ بالنهاية (نفس عدسة موجة التبديل بين التبويبات TabReveal).
 * بدون أي حلقة أو لون: التأثير انحناء + لمعة بيضاء خفيفة فقط.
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
uniform float width;
uniform float reach;
uniform float amount;
half4 main(float2 p) {
  float2 d = p - center;
  float dist = max(length(d), 1.0);
  float e = radius - dist;
  float disp = 0.0;
  float k = 0.0;
  if (e >= 0.0) {
    if (e < width) {
      k = 1.0 - e / width;
      disp = amount * k * k;
    }
  } else {
    float x = (-e) / reach;
    if (x < 5.0) disp = amount * exp(-0.9 * x);
  }
  if (disp <= 0.0) return content.eval(p);
  half4 c = content.eval(p - (d / dist) * disp);
  float shine = 0.22 * k * k * k;
  c.rgb = min(c.rgb + half3(shine) * c.a, c.aaa);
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
        val maxR = hypot(max(c.x, w - c.x), max(c.y, h - c.y)) + 60.dp.toPx()
        val startR = IslandWave.startR
        val r = startR + (maxR - startR) * t
        val force = 1f - t * t * t * t        // قوية أغلب الطريق وتهدأ بالنهاية
        shader.setFloatUniform("center", c.x, c.y)
        shader.setFloatUniform("radius", r)
        shader.setFloatUniform("width", 52.dp.toPx())
        shader.setFloatUniform("reach", 66.dp.toPx())
        shader.setFloatUniform("amount", 36.dp.toPx() * force)
        renderEffect = android.graphics.RenderEffect
            .createRuntimeShaderEffect(shader, "content")
            .asComposeRenderEffect()
    }
}
