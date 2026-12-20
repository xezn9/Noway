package com.xezn.imageresizer

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

/*
 * إطار آيفون 16 Pro Max (مرسوم بالكود، مأخوذ من أبعاد مكتبة telephone: viewBox 415x843)
 * الشاشة: يمين/يسار 3.4%، فوق/تحت 1.32%، وزاويتها 12.2% من العرض.
 * content يستلم u = وحدة واحدة من الـ 415 (تقريباً 1pt حقيقية بالآيفون) عشان نصمم بنفس أبعاد الآيفون.
 */
@Composable
fun IPhoneFrame(modifier: Modifier = Modifier, content: @Composable BoxScope.(u: Dp) -> Unit) {
    val realDir = LocalLayoutDirection.current
    // الإطار نفسه دايماً LTR (وإلا ينزاح الشاشة يمين بالتطبيق العربي)، ومحتوى الشاشة يرجع لاتجاه التطبيق
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    BoxWithConstraints(modifier.aspectRatio(415f / 843f)) {
        val w = maxWidth
        val h = maxHeight
        val u = w / 415f

        // الجسم: تيتانيوم + الأزرار الجانبية + الإطار الأسود
        Canvas(Modifier.fillMaxSize()) {
            val s = size.width / 415f
            val btn = Color(0xFFCFC9BC)
            fun button(x: Float, y: Float, bw: Float, bh: Float) {
                drawRoundRect(btn, Offset(x * s, y * s), Size(bw * s, bh * s), CornerRadius(2f * s))
            }
            button(0f, 149f, 5f, 31f)
            button(0f, 209f, 5f, 56f)
            button(0f, 282f, 5f, 56f)
            button(410f, 246f, 5f, 99f)

            drawRoundRect(
                brush = Brush.linearGradient(
                    listOf(Color(0xFFF6F2EA), Color(0xFFCBC5B8), Color(0xFFF0ECE3), Color(0xFFB9B3A6)),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                ),
                topLeft = Offset(3f * s, 0f),
                size = Size(409f * s, 843f * s),
                cornerRadius = CornerRadius(52f * s)
            )
            drawRoundRect(
                Color(0xFF524B40).copy(alpha = 0.55f), Offset(3.5f * s, 0.5f * s), Size(408f * s, 842f * s),
                CornerRadius(51.5f * s), style = Stroke(1f * s)
            )
            drawRoundRect(
                Color(0xFFC3C3C3), Offset(4.5f * s, 1.5f * s), Size(406f * s, 840f * s),
                CornerRadius(50.5f * s), style = Stroke(2f * s)
            )
        }

        // الشاشة
        Box(
            Modifier
                .absoluteOffset(w * 0.0108f, h * 0.0036f)
                .size(w * 0.9783f, h * 0.9929f)
                .clip(RoundedCornerShape(w * 0.118f))
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides realDir) { content(u) }
        }

        // الجزيرة الديناميكية فوق كل شي
        Canvas(Modifier.fillMaxSize()) {
            val s = size.width / 415f
            drawRoundRect(
                Color(0xFF030303), Offset(152f * s, 24f * s), Size(110f * s, 31f * s), CornerRadius(15.5f * s)
            )
            drawCircle(Color(0xFF0E1320), 6f * s, Offset(240f * s, 39.5f * s))
            drawCircle(Color(0xFF1B2640), 2.4f * s, Offset(240f * s, 39.5f * s))
        }
    }
    }
}

/** معاينة شاشة "الأبعاد" من التطبيق داخل الآيفون، وكل الألوان تتبع [accent] مباشرة. */
@Composable
fun IPhoneAccentPreview(ui: UiCtx, accent: Color, modifier: Modifier = Modifier) {
    val dark = ui.dark
    val bg = if (dark) Color.Black else Color(0xFFF2F2F7)
    val card = ui.cardBg
    val divider = ui.dividerColor
    val txt = ui.text
    val sub = ui.subText
    val onAccent = if (accent.luminance() > 0.6f) Color(0xFF101828) else Color.White

    IPhoneFrame(modifier) { u ->
        fun pt(v: Float): Dp = u * v
        fun fs(v: Float) = (u.value * v).sp

        Box(Modifier.fillMaxSize().background(bg)) {
            // توهج اللون من فوق (مثل خلفية التطبيق)
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(pt(330f))
                    .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.42f), Color.Transparent)))
            )

            Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.height(pt(70f)))

                // العنوان
                Column(Modifier.fillMaxWidth().padding(horizontal = pt(22f))) {
                    Text(tr("الأبعاد", "Dimensions"), color = txt, fontSize = fs(32f), fontWeight = FontWeight.Bold)
                    Text(
                        tr("حدّد الطول والعرض وشاهد النتيجة", "Set the width and height"),
                        color = sub, fontSize = fs(15f), maxLines = 1
                    )
                }

                Spacer(Modifier.height(pt(16f)))

                // بطاقة الصورة (صورة تجريبية بألوان التطبيق)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = pt(18f))
                        .height(pt(190f))
                        .clip(RoundedCornerShape(pt(26f)))
                        .background(
                            Brush.verticalGradient(
                                listOf(lerp(accent, Color.White, 0.35f), accent, lerp(accent, Color.Black, 0.5f))
                            )
                        )
                ) {
                    // صورة متحركة: الشمس تطلع وتنزل وتنبض، غيوم تمرّ، والجبال تتحرك بعمق (parallax)
                    val inf = rememberInfiniteTransition(label = "photo")
                    val t by inf.animateFloat(
                        0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing)), label = "t"
                    )
                    Canvas(Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val tau = (2.0 * PI).toFloat()
                        val pulse = 0.5f + 0.5f * sin(t * tau * 3f)

                        // الشمس + هالة تنبض
                        val sunX = w * 0.74f + sin(t * tau) * w * 0.035f
                        val sunY = h * 0.27f + sin(t * tau * 2f) * h * 0.035f
                        drawCircle(Color.White.copy(alpha = 0.14f + 0.12f * pulse), h * (0.21f + 0.03f * pulse), Offset(sunX, sunY))
                        drawCircle(Color.White.copy(alpha = 0.88f), h * 0.13f, Offset(sunX, sunY))

                        // غيوم تمرّ بسرعات مختلفة
                        fun cloud(phase: Float, y: Float, k: Float, alpha: Float) {
                            val cx = ((t * 1f + phase) % 1f) * (w * 1.5f) - w * 0.25f
                            val r = h * 0.05f * k
                            val c = Color.White.copy(alpha = alpha)
                            drawCircle(c, r, Offset(cx - r * 1.1f, y))
                            drawCircle(c, r * 1.35f, Offset(cx, y - r * 0.35f))
                            drawCircle(c, r, Offset(cx + r * 1.2f, y))
                            drawRoundRect(c, Offset(cx - r * 2.1f, y), Size(r * 4.4f, r), CornerRadius(r / 2f))
                        }
                        cloud(0.00f, h * 0.20f, 1.0f, 0.55f)
                        cloud(0.45f, h * 0.38f, 0.75f, 0.40f)
                        cloud(0.80f, h * 0.12f, 0.6f, 0.35f)

                        // الجبال البعيدة تتحرك شوي والقريبة أكثر
                        translate(left = sin(t * tau) * w * 0.02f) {
                            val far = androidx.compose.ui.graphics.Path().apply {
                                moveTo(-w * 0.05f, h); lineTo(-w * 0.05f, h * 0.68f); lineTo(w * 0.28f, h * 0.42f)
                                lineTo(w * 0.52f, h * 0.7f); lineTo(w * 0.74f, h * 0.5f); lineTo(w * 1.05f, h * 0.72f)
                                lineTo(w * 1.05f, h); close()
                            }
                            drawPath(far, lerp(accent, Color.Black, 0.35f).copy(alpha = 0.9f))
                        }
                        translate(left = -sin(t * tau) * w * 0.035f) {
                            val near = androidx.compose.ui.graphics.Path().apply {
                                moveTo(-w * 0.08f, h); lineTo(-w * 0.08f, h * 0.86f); lineTo(w * 0.34f, h * 0.66f)
                                lineTo(w * 0.62f, h * 0.88f); lineTo(w * 0.84f, h * 0.74f); lineTo(w * 1.08f, h * 0.9f)
                                lineTo(w * 1.08f, h); close()
                            }
                            drawPath(near, lerp(accent, Color.Black, 0.65f))
                        }
                    }
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = pt(12f))
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f))
                            .padding(horizontal = pt(14f), vertical = pt(5f))
                    ) {
                        Text("\u202A1920 × 1080\u202C", color = Color.White, fontSize = fs(14f), fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(Modifier.height(pt(14f)))

                // العرض والطول
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = pt(18f))
                        .clip(RoundedCornerShape(pt(26f)))
                        .background(card)
                ) {
                    PreviewValueRow(u, R.drawable.ic_row_width, tr("العرض", "Width"), "1920", accent, onAccent, txt, sub)
                    Box(Modifier.fillMaxWidth().padding(start = pt(58f), end = pt(16f)).height(0.5.dp).background(divider))
                    PreviewValueRow(u, R.drawable.ic_row_height, tr("الطول", "Height"), "1080", accent, onAccent, txt, sub)
                }

                Spacer(Modifier.height(pt(14f)))

                // تحجيم سريع
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = pt(18f))
                        .clip(RoundedCornerShape(pt(26f)))
                        .background(card)
                        .padding(horizontal = pt(16f), vertical = pt(12f)),
                    verticalArrangement = Arrangement.spacedBy(pt(6f))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("تحجيم سريع", "Quick scale"), color = txt, fontSize = fs(17f), modifier = Modifier.weight(1f))
                        Text("60%", color = accent, fontSize = fs(16f), fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.fillMaxWidth().height(pt(26f)), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(0.6f).height(pt(6f)).clip(CircleShape).background(accent))
                        Box(Modifier.size(pt(30f), pt(20f)).clip(CircleShape).background(Color.White))
                        Box(Modifier.weight(0.4f).height(pt(6f)).clip(CircleShape).background(txt.copy(alpha = 0.18f)))
                    }
                }

                Spacer(Modifier.height(pt(14f)))

                // زر التصدير
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = pt(18f))
                        .height(pt(54f))
                        .clip(CircleShape)
                        .background(accent),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        tr("تصدير الصورة", "Export photo"), color = onAccent, fontSize = fs(19f),
                        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                    )
                }

                Spacer(Modifier.weight(1f))

                // الشريط السفلي: التبويب المختار بلون التطبيق
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = pt(18f))
                        .height(pt(70f))
                        .clip(CircleShape)
                        .background(card)
                        .padding(pt(6f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val tabs = listOf(
                        R.drawable.ic_tab_resize_fill to true,
                        R.drawable.ic_tab_size to false,
                        R.drawable.ic_tab_contact to false,
                        R.drawable.ic_tab_settings to false
                    )
                    tabs.forEach { (icon, selected) ->
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(if (selected) accent.copy(alpha = 0.26f) else Color.Transparent),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                painterResource(icon), null, Modifier.size(pt(30f)),
                                colorFilter = ColorFilter.tint(if (selected) accent else sub)
                            )
                        }
                    }
                }

                // مؤشر الهوم
                Box(Modifier.fillMaxWidth().height(pt(30f)), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.width(pt(140f)).height(pt(5f)).clip(CircleShape)
                            .background(txt.copy(alpha = 0.85f))
                    )
                }
            }

            // شريط الحالة (دائماً LTR مثل الآيفون): الوقت يسار، الإشارة والبطارية يمين
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    Modifier
                        .absoluteOffset(0.dp, pt(21f))
                        .fillMaxWidth()
                        .height(pt(31f))
                        .padding(horizontal = pt(48f)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("9:41", color = txt, fontSize = fs(17f), fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(pt(6f))) {
                        Canvas(Modifier.size(pt(20f), pt(13f))) {
                            val bw = size.width / 7f
                            for (i in 0..3) {
                                val bh = size.height * (0.4f + 0.2f * i)
                                drawRoundRect(
                                    txt, Offset(i * bw * 1.7f, size.height - bh), Size(bw, bh), CornerRadius(bw / 3f)
                                )
                            }
                        }
                        Canvas(Modifier.size(pt(30f), pt(14f))) {
                            drawRoundRect(
                                txt.copy(alpha = 0.45f), Offset.Zero, Size(size.width * 0.9f, size.height),
                                CornerRadius(size.height * 0.32f), style = Stroke(size.height * 0.1f)
                            )
                            drawRoundRect(
                                txt, Offset(size.height * 0.14f, size.height * 0.14f),
                                Size(size.width * 0.9f - size.height * 0.28f, size.height * 0.72f),
                                CornerRadius(size.height * 0.2f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** صف "أيقونة + عنوان + قيمة (بكسل)" مثل صفوف شاشة الأبعاد. */
@Composable
private fun PreviewValueRow(
    u: Dp, icon: Int, title: String, value: String,
    accent: Color, onAccent: Color, txt: Color, sub: Color
) {
    Row(
        Modifier.fillMaxWidth().height(u * 56f).padding(horizontal = u * 16f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(u * 30f).clip(RoundedCornerShape(u * 8f)).background(accent),
            contentAlignment = Alignment.Center
        ) {
            Image(painterResource(icon), null, Modifier.size(u * 18f), colorFilter = ColorFilter.tint(onAccent))
        }
        Spacer(Modifier.width(u * 12f))
        Text(title, color = txt, fontSize = (u.value * 18f).sp, modifier = Modifier.weight(1f))
        Text(value, color = txt, fontSize = (u.value * 18f).sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(u * 6f))
        Text(tr("بكسل", "px"), color = sub, fontSize = (u.value * 15f).sp)
    }
}
