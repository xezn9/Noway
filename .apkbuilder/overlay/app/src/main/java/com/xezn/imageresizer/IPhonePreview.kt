package com.xezn.imageresizer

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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * إطار آيفون 16 Pro Max (مرسوم بالكود، مأخوذ من أبعاد مكتبة telephone: viewBox 415x843)
 * الشاشة: يمين/يسار 3.4%، فوق/تحت 1.32%، وزاويتها 12.2% من العرض.
 * content يستلم u = وحدة واحدة من الـ 415 (تقريباً 1pt حقيقية بالآيفون) عشان نصمم بنفس أبعاد الآيفون.
 */
@Composable
fun IPhoneFrame(modifier: Modifier = Modifier, content: @Composable BoxScope.(u: Dp) -> Unit) {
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
            drawRoundRect(
                Color(0xFF0D0D0E), Offset(7f * s, 4f * s), Size(401f * s, 835f * s), CornerRadius(49f * s)
            )
        }

        // الشاشة
        Box(
            Modifier
                .absoluteOffset(w * 0.034f, h * 0.0132f)
                .size(w * 0.932f, h * 0.9736f)
                .clip(RoundedCornerShape(w * 0.122f))
        ) { content(u) }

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

/** معاينة الواجهة داخل الآيفون: نفس شكل الإعدادات بالتطبيق، وكل الألوان تتبع [accent] مباشرة. */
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
                Spacer(Modifier.height(pt(62f)))

                // العنوان + زر دائري بلون التطبيق
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = pt(22f)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        tr("الإعدادات", "Settings"), color = txt, fontSize = fs(30f),
                        fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                    )
                    Box(
                        Modifier.size(pt(40f)).clip(CircleShape).background(accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painterResource(R.drawable.ic_row_palette), null,
                            Modifier.size(pt(22f)), colorFilter = ColorFilter.tint(onAccent)
                        )
                    }
                }

                Spacer(Modifier.height(pt(18f)))

                // بطاقة: مفتاح + سلايدرات
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = pt(18f))
                        .clip(RoundedCornerShape(pt(26f)))
                        .background(card)
                ) {
                    PreviewToggleRow(u, tr("الشفافية", "Transparency"), accent, onAccent, txt)
                    Box(Modifier.fillMaxWidth().padding(start = pt(56f), end = pt(16f)).height(0.5.dp).background(divider))
                    PreviewSliderRow(u, tr("الضبابية", "Blur"), "33%", 0.33f, accent, txt, sub)
                    Box(Modifier.fillMaxWidth().padding(start = pt(56f), end = pt(16f)).height(0.5.dp).background(divider))
                    PreviewSliderRow(u, tr("الانكسار", "Refraction"), "50%", 0.5f, accent, txt, sub)
                }

                Spacer(Modifier.height(pt(18f)))

                // الأزرار
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = pt(18f)),
                    verticalArrangement = Arrangement.spacedBy(pt(10f))
                ) {
                    Box(
                        Modifier.fillMaxWidth().height(pt(54f)).clip(CircleShape).background(accent),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            tr("حفظ", "Save"), color = onAccent, fontSize = fs(19f),
                            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                        )
                    }
                    Box(
                        Modifier.fillMaxWidth().height(pt(54f)).clip(CircleShape)
                            .background(accent.copy(alpha = 0.20f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            tr("إلغاء", "Cancel"), color = accent, fontSize = fs(19f),
                            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                        )
                    }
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
                        R.drawable.ic_tab_resize to false,
                        R.drawable.ic_tab_size to false,
                        R.drawable.ic_tab_contact to false,
                        R.drawable.ic_tab_settings_fill to true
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
                        .absoluteOffset(0.dp, pt(13f))
                        .fillMaxWidth()
                        .height(pt(31f))
                        .padding(horizontal = pt(40f)),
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

@Composable
private fun PreviewToggleRow(u: Dp, title: String, accent: Color, onAccent: Color, txt: Color) {
    Row(
        Modifier.fillMaxWidth().height(u * 58f).padding(horizontal = u * 16f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(u * 30f).clip(RoundedCornerShape(u * 8f)).background(accent),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painterResource(R.drawable.ic_row_photo), null, Modifier.size(u * 18f),
                colorFilter = ColorFilter.tint(onAccent)
            )
        }
        Spacer(Modifier.width(u * 12f))
        Text(title, color = txt, fontSize = (u.value * 18f).sp, modifier = Modifier.weight(1f))
        Box(
            Modifier.size(u * 52f, u * 32f).clip(CircleShape).background(accent).padding(u * 3f),
            contentAlignment = Alignment.CenterEnd
        ) {
            Box(Modifier.size(u * 26f).clip(CircleShape).background(Color.White))
        }
    }
}

@Composable
private fun PreviewSliderRow(
    u: Dp, title: String, value: String, frac: Float, accent: Color, txt: Color, sub: Color
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = u * 16f, vertical = u * 10f),
        verticalArrangement = Arrangement.spacedBy(u * 4f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = txt, fontSize = (u.value * 18f).sp, modifier = Modifier.weight(1f))
            Text(value, color = sub, fontSize = (u.value * 15f).sp)
        }
        Row(Modifier.fillMaxWidth().height(u * 26f), verticalAlignment = Alignment.CenterVertically) {
            val f = frac.coerceIn(0.05f, 0.95f)
            Box(Modifier.weight(f).height(u * 6f).clip(CircleShape).background(accent))
            Box(Modifier.size(u * 30f, u * 20f).clip(CircleShape).background(Color.White))
            Box(Modifier.weight(1f - f).height(u * 6f).clip(CircleShape).background(txt.copy(alpha = 0.18f)))
        }
    }
}
