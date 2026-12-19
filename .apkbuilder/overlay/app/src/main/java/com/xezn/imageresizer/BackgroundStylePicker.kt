package com.xezn.imageresizer

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** أسماء أنماط الخلفية بنفس ترتيب SettingsStore.bgStyle: 0 سادة، 1 منقطة، 2 شبكية، 3 مائلة */
val BgStyleNames: List<String>
    get() = listOf(tr("سادة", "Plain"), tr("منقطة", "Dotted"), tr("شبكية", "Grid"), tr("مائلة", "Diagonal"))

/**
 * رسم توضيحي للخلفيات الأربع (سادة، منقطة، شبكية، مائلة) بشبكة 2×2، وتحت كل واحدة اسمها.
 * المختارة عليها إطار بلون التطبيق، والضغط على أي واحدة يختارها.
 */
@Composable
fun BackgroundStylePreviews(
    ui: UiCtx,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BgStyleNames.indices.chunked(2).forEach { rowItems ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                rowItems.forEach { i ->
                    val sel = selected == i
                    Column(
                        Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BgSwatch(ui, style = i, selected = sel, onClick = { onSelect(i) })
                        Text(
                            BgStyleNames[i],
                            color = if (sel) ui.text else ui.subText,
                            fontSize = 13.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BgSwatch(ui: UiCtx, style: Int, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    val base = if (ui.dark) Color.Black else Color(0xFFF4F4F7)
    val ink = if (ui.dark) Color.White else Color.Black
    val frame by animateColorAsState(if (selected) ui.accent else ui.dividerColor, animationSpec = spring(), label = "bgSwatch")
    Box(
        Modifier
            .fillMaxWidth()
            .height(96.dp)
            .clip(shape)
            .background(base)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
    ) {
        if (style != 0) {
            Canvas(Modifier.fillMaxSize()) {
                val cell = 13.dp.toPx()
                // النمط الخافت (مثل الخلفية الحقيقية)
                drawPattern(style, SolidColor(ink.copy(alpha = if (ui.dark) 0.22f else 0.20f)), cell, selectedBoost = false)
                // بقعة "مشتعلة" بلون التطبيق (تمثل تفاعل الخلفية مع اللمس): تتلاشى من المركز للأطراف
                val glow = Brush.radialGradient(
                    colors = listOf(ui.accent.copy(alpha = 0.95f), ui.accent.copy(alpha = 0f)),
                    center = Offset(size.width * 0.68f, size.height * 0.36f),
                    radius = size.width * 0.52f
                )
                drawPattern(style, glow, cell, selectedBoost = true)
            }
        }
        // الإطار فوق المحتوى عشان ما يغطيه النمط عند الحواف
        Box(
            Modifier
                .fillMaxSize()
                .border(if (selected) 2.dp else 1.dp, frame, shape)
        )
    }
}

private fun DrawScope.drawPattern(style: Int, brush: Brush, cell: Float, selectedBoost: Boolean) {
    val w = size.width
    val h = size.height
    // نبدأ من إزاحة تخلي المربعات/النقاط متناظرة على الجهتين
    val ox = (w % cell) / 2f
    val oy = (h % cell) / 2f
    if (style == 1) {
        val r = (if (selectedBoost) 1.9.dp else 1.3.dp).toPx()
        var y = oy + cell / 2f
        while (y < h) {
            var x = ox + cell / 2f
            while (x < w) {
                drawCircle(brush, r, Offset(x, y))
                x += cell
            }
            y += cell
        }
    } else if (style == 3) {
        // خطوط مائلة "/" بزاوية 45°: كل خط يمر من (x0 + h, 0) إلى (x0, h)
        val t = (if (selectedBoost) 1.6.dp else 1.dp).toPx()
        var x0 = -h
        while (x0 <= w) {
            drawLine(brush, Offset(x0 + h, 0f), Offset(x0, h), strokeWidth = t)
            x0 += cell
        }
    } else {
        val t = (if (selectedBoost) 1.6.dp else 1.dp).toPx()
        var x = ox
        while (x <= w) {
            drawLine(brush, Offset(x, 0f), Offset(x, h), strokeWidth = t)
            x += cell
        }
        var y = oy
        while (y <= h) {
            drawLine(brush, Offset(0f, y), Offset(w, y), strokeWidth = t)
            y += cell
        }
    }
}
