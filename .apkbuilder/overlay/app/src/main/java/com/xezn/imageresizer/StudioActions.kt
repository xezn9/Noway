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

/** سطح زجاجي هادئ: تعبئة خفيفة مع حافة مضيئة من الأعلى. */
fun Modifier.studioGlass(ui: UiCtx, shape: Shape): Modifier = clip(shape)
    .background(ui.text.copy(alpha = .07f))
    .border(0.8.dp, Brush.verticalGradient(listOf(ui.text.copy(alpha = .22f), ui.text.copy(alpha = .04f))), shape)

@Composable
private fun PressTile(modifier: Modifier, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val s by androidx.compose.animation.core.animateFloatAsState(if (down) .96f else 1f, label = "press")
    Box(Modifier.scale(s).then(modifier).clickable(src, null, onClick = onClick), content = content)
}

/** أزرار الواجهة: كبسولة رئيسية للمحرر وتحتها كبسولتين زجاجيتين، بلون واحد. */
@Composable
fun StudioActions(ui: UiCtx, hasResult: Boolean, onStudio: () -> Unit, onCut: () -> Unit, onPhoto: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (hasResult) {
            val solid = if (ui.dark) Color.White else Color.Black
            val on = if (ui.dark) Color.Black else Color.White
            Capsule(tr("المحرر", "Editor"), R.drawable.ic_row_brush, on, Modifier.fillMaxWidth().clip(CircleShape).background(solid), onStudio)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val glass = Modifier.weight(1f).studioGlass(ui, CircleShape)
            if (hasResult) Capsule(tr("تعديل القص", "Edit cutout"), R.drawable.ic_row_brush, ui.text, glass, onCut)
            Capsule(tr("تغيير", "Change"), R.drawable.ic_row_photo, ui.text, glass, onPhoto)
        }
    }
}

@Composable
private fun Capsule(title: String, icon: Int, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    PressTile(modifier.height(58.dp), onClick) {
        // padding أفقي + weight(fill=false): النص ياخذ المتبقي بس ويقصّ بنقاط (…) بدل ما يكسر السطر ويختفي نصه
        Row(
            Modifier.align(Alignment.Center).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(painterResource(icon), null, Modifier.size(21.dp), tint = tint)
            Text(
                title, Modifier.weight(1f, fill = false), color = tint, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}
