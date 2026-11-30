package com.apkbuilder.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * ستايل iOS 27 — Liquid Glass المُحسَّن:
 *  - مواد أكثر تلويناً وبطبقات (طبقة أساس + لمعة علوية + حد زجاجي رفيع)
 *  - أيقونات «حادة» بطبقة زجاج داخل الأيقونة نفسها
 *  - حركات ضغط نابضة (spring)
 */

/** سطح زجاجي بطبقات: أساس داكن + لمعة علوية + لون اختياري + حد متدرج. */
fun Modifier.i27Surface(radius: Dp = 28.dp, tint: Color = Color.Transparent): Modifier {
    val shape = RoundedCornerShape(radius)
    return this
        .clip(shape)
        .background(Brush.verticalGradient(listOf(Color(0xFF222225), Color(0xFF161618))))
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.07f), Color.Transparent)))
        .background(tint)
        .border(
            0.8.dp,
            Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.10f))
            ),
            shape
        )
}

/** أيقونة بزجاج داخلي: تدرّج لوني + لمعة في النصف العلوي + حد مضيء. */
@Composable
fun I27Badge(icon: ImageVector, color: Color, size: Dp = 32.dp) {
    val shape = RoundedCornerShape(size * 0.30f)
    Box(
        Modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(lerp(color, Color.White, 0.32f), color, lerp(color, Color.Black, 0.22f))
                )
            )
            .border(
                0.8.dp,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.60f), Color.White.copy(alpha = 0.04f))),
                shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.5f)
                .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0f))))
        )
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.58f))
    }
}

/** فاصل رفيع يبدأ بعد الأيقونة. */
@Composable
fun I27Divider(hasIcon: Boolean = true) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = if (hasIcon) 64.dp else 16.dp, end = 16.dp)
            .height(0.5.dp)
            .background(Color.White.copy(alpha = 0.10f))
    )
}

/** مجموعة: عنوان رمادي، بطاقة زجاجية، تذييل. */
@Composable
fun I27Group(
    header: String? = null,
    footer: String? = null,
    footerColor: Color = Ios.Secondary,
    tint: Color = Color.Transparent,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 22.dp)) {
        if (header != null) {
            Text(
                header, color = Ios.Secondary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 18.dp).padding(bottom = 8.dp)
            )
        }
        Column(Modifier.fillMaxWidth().i27Surface(tint = tint), content = content)
        if (footer != null) {
            Text(
                footer, color = footerColor, fontSize = 13.sp, lineHeight = 19.sp,
                modifier = Modifier.padding(horizontal = 18.dp).padding(top = 8.dp)
            )
        }
    }
}

/** صف داخل المجموعة. */
@Composable
fun I27Row(
    title: String,
    icon: ImageVector? = null,
    iconColor: Color = Ios.Blue,
    value: String? = null,
    valueColor: Color = Ios.Secondary,
    titleColor: Color = Color.White,
    chevron: Boolean = false,
    divider: Boolean = false,
    compact: Boolean = false,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val clickable = if (onClick != null) {
        Modifier.clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
    } else Modifier

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (pressed && onClick != null) Color.White.copy(alpha = 0.07f) else Color.Transparent)
                .then(clickable)
                .padding(horizontal = 16.dp)
                .heightIn(min = 58.dp)
                .padding(vertical = if (compact) 10.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                I27Badge(icon, iconColor)
                Spacer(Modifier.width(16.dp))
            }
            Text(
                title,
                color = if (enabled) titleColor else titleColor.copy(alpha = 0.5f),
                fontSize = if (compact) 13.sp else 17.sp,
                fontFamily = if (compact) FontFamily.Monospace else FontFamily.Default,
                maxLines = if (compact) 3 else 2,
                modifier = Modifier.weight(1f)
            )
            if (value != null) {
                Spacer(Modifier.width(10.dp))
                Text(
                    value, color = valueColor, fontSize = 16.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp)
                )
            }
            if (chevron) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                    tint = Ios.Secondary, modifier = Modifier.size(22.dp)
                )
            }
        }
        if (divider) I27Divider(hasIcon = icon != null)
    }
}

/** زر كبسولة: أساسي (تدرّج لوني) أو «tonal» (خلفية خفيفة)، مع ضغط نابض. */
@Composable
fun I27Button(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    tonal: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.95f else 1f,
        spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "i27-press"
    )
    val fill: Brush = when {
        !enabled -> SolidColor(Color.White.copy(alpha = 0.08f))
        tonal -> SolidColor(color.copy(alpha = 0.18f))
        else -> Brush.verticalGradient(
            listOf(lerp(color, Color.White, 0.22f), color, lerp(color, Color.Black, 0.12f))
        )
    }
    val fg = when {
        !enabled -> Ios.Secondary
        tonal -> color
        else -> Color.White
    }
    val rimAlpha = if (tonal || !enabled) 0.14f else 0.45f

    Row(
        modifier
            .fillMaxWidth()
            .scale(scale)
            .heightIn(min = 56.dp)
            .clip(CircleShape)
            .background(fill)
            .border(
                0.8.dp,
                Brush.verticalGradient(listOf(Color.White.copy(alpha = rimAlpha), Color.White.copy(alpha = 0.04f))),
                CircleShape
            )
            .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** شارة صغيرة (حالة الاتصال، المستودع…). */
@Composable
fun I27Chip(text: String, color: Color, dot: Boolean = true) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.15f))
            .border(0.8.dp, color.copy(alpha = 0.32f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dot) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(7.dp))
        }
        Text(text, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** ترويسة الصفحة: أيقونة زجاجية كبيرة + عنوان كبير + وصف. */
@Composable
fun I27Header(title: String, subtitle: String, icon: ImageVector, accent: Color) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(top = 34.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        I27Badge(icon, accent, size = 62.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Ios.Secondary, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}
