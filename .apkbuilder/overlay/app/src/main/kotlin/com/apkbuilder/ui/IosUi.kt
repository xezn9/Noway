package com.apkbuilder.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** ألوان ومقاسات ستايل iOS الداكن (مأخوذة من لقطات الإعدادات المرجعية). */
object Ios {
    val Bg = Color(0xFF000000)
    val Card = Color(0xFF1C1C1E)
    val CardPressed = Color(0xFF2C2C2E)
    val Separator = Color(0xFF38383A)
    val Secondary = Color(0xFF98989D)

    val Blue = Color(0xFF0A84FF)
    val Green = Color(0xFF30D158)
    val Red = Color(0xFFFF453A)
    val Orange = Color(0xFFFF9F0A)
    val Indigo = Color(0xFF5E5CE6)
    val Purple = Color(0xFFBF5AF2)
    val Teal = Color(0xFF40C8E0)
    val Gray = Color(0xFF636366)

    val PageMargin = 17.dp
    val CardRadius = 26.dp
}

/** عنوان كبير في أعلى الصفحة (Large Title). */
@Composable
fun IosLargeTitle(title: String, subtitle: String? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(top = 40.dp, bottom = 24.dp)
    ) {
        Text(title, color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold)
        if (subtitle != null) {
            Text(subtitle, color = Ios.Secondary, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** مربع أيقونة ملوّن بزوايا دائرية وتدرّج خفيف. */
@Composable
fun IosBadge(icon: ImageVector, color: Color, size: Dp = 31.dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.27f))
            .background(Brush.verticalGradient(listOf(lerp(color, Color.White, 0.18f), color))),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.62f))
    }
}

/** خط فاصل رفيع بين الصفوف؛ يبدأ بعد الأيقونة مثل iOS. */
@Composable
fun IosDivider(hasIcon: Boolean = true) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = if (hasIcon) 62.dp else 15.dp, end = 17.dp)
            .height(0.5.dp)
            .background(Ios.Separator)
    )
}

/**
 * مجموعة: عنوان رمادي اختياري، بطاقة بزوايا دائرية كبيرة، ثم نص تذييل رمادي اختياري.
 */
@Composable
fun IosSection(
    header: String? = null,
    footer: String? = null,
    footerColor: Color = Ios.Secondary,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 22.dp)) {
        if (header != null) {
            Text(
                header, color = Ios.Secondary, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 18.dp).padding(bottom = 8.dp)
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Ios.CardRadius))
                .background(Ios.Card),
            content = content
        )
        if (footer != null) {
            Text(
                footer, color = footerColor, fontSize = 13.5.sp, lineHeight = 19.sp,
                modifier = Modifier.padding(horizontal = 18.dp).padding(top = 8.dp)
            )
        }
    }
}

/** صف داخل المجموعة: أيقونة ملوّنة + عنوان + قيمة رمادية + سهم. */
@Composable
fun IosRow(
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
                .background(if (pressed && onClick != null) Ios.CardPressed else Color.Transparent)
                .then(clickable)
                .padding(horizontal = 15.dp)
                .heightIn(min = 58.dp)
                .padding(vertical = if (compact) 10.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                IosBadge(icon, iconColor)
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
                    value, color = valueColor, fontSize = 17.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 180.dp)
                )
            }
            if (chevron) {
                Spacer(Modifier.width(6.dp))
                // سهم يتبع اتجاه الواجهة (RTL → يشير لليسار مثل اللقطات)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Ios.Secondary, modifier = Modifier.size(22.dp))
            }
        }
        if (divider) IosDivider(hasIcon = icon != null)
    }
}

/** زر كبسولة بعرض كامل (Prominent). */
@Composable
fun IosButton(
    text: String,
    container: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    contentColor: Color = Color.White,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, label = "ios-press")

    Row(
        modifier
            .fillMaxWidth()
            .scale(scale)
            .heightIn(min = 54.dp)
            .clip(CircleShape)
            .background(if (enabled) container else Ios.Card)
            .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val c = if (enabled) contentColor else Ios.Secondary
        if (icon != null) {
            Icon(icon, null, tint = c, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = c, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    }
}
