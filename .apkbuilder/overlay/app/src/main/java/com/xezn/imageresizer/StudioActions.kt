package com.xezn.imageresizer

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** ألوان المحرر الخاصة (مختلفة عن باقي الواجهات). */
val StudioPink = Color(0xFFFF4D8D)
val StudioViolet = Color(0xFF7C5CFF)
val StudioBrush = Brush.linearGradient(listOf(StudioPink, StudioViolet))

@Composable
private fun PressTile(modifier: Modifier, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val s by androidx.compose.animation.core.animateFloatAsState(if (down) .96f else 1f, label = "press")
    Box(Modifier.scale(s).then(modifier).clickable(src, null, onClick = onClick), content = content)
}

/** أزرار الواجهة: بطاقة كبيرة للمحرر، وتحتها مربعين للقص وتغيير الصورة. */
@Composable
fun StudioActions(ui: UiCtx, hasResult: Boolean, onStudio: () -> Unit, onCut: () -> Unit, onPhoto: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (hasResult) {
            val hero = RoundedCornerShape(topStart = 40.dp, topEnd = 14.dp, bottomEnd = 40.dp, bottomStart = 14.dp)
            PressTile(Modifier.fillMaxWidth().height(108.dp).clip(hero)
                .background(Brush.linearGradient(listOf(StudioPink, StudioViolet, Color(0xFF2BB8FF)))), onStudio) {
                Row(Modifier.fillMaxSize().padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(tr("المحرر", "Editor"), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text(tr("خلفيات وفلاتر وألوان", "Backgrounds, filters and colors"), color = Color.White.copy(alpha = .85f), fontSize = 13.sp)
                    }
                    Box(Modifier.size(58.dp).clip(CircleShape).background(Color.White.copy(alpha = .22f)), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_row_brush), null, Modifier.size(28.dp), tint = Color.White)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (hasResult) Tile(ui, tr("تعديل القص", "Edit cutout"), R.drawable.ic_row_brush, StudioViolet, true, Modifier.weight(1f), onCut)
            Tile(ui, tr("تغيير الصورة", "Change photo"), R.drawable.ic_row_photo, Color(0xFF22C58B), false, Modifier.weight(1f), onPhoto)
        }
    }
}

@Composable
private fun Tile(ui: UiCtx, title: String, icon: Int, tint: Color, dashed: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    PressTile(modifier.height(112.dp).clip(shape).background(tint.copy(alpha = .14f)).drawWithContent {
        drawContent()
        val inset = 7.dp.toPx()
        // إطار متقطع للقص (مثل خط المقص)، ومتصل لتغيير الصورة
        drawRoundRect(
            tint.copy(alpha = .8f), topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size(size.width - 2 * inset, size.height - 2 * inset),
            cornerRadius = CornerRadius(22.dp.toPx()),
            style = Stroke(1.5.dp.toPx(), pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())) else null)
        )
    }, onClick) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(painterResource(icon), null, Modifier.size(30.dp), tint = tint)
            Spacer(Modifier.height(10.dp))
            Text(title, color = ui.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
