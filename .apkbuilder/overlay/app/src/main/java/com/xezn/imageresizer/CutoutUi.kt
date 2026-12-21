package com.xezn.imageresizer

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

@Composable
private fun LineIcon(d: String, tint: Color, size: Dp) {
    val path = remember(d) { PathParser().parsePathString(d).toPath() }
    Canvas(Modifier.size(size)) {
        scale(this.size.width / 24f, Offset.Zero) {
            drawPath(path, tint, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** ضغطة مطاطية مثل iOS */
@Composable
private fun Modifier.springPress(enabled: Boolean, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) 0.93f else 1f, spring(0.5f, 500f), label = "press")
    return graphicsLayer { scaleX = s; scaleY = s; alpha = if (enabled) 1f else 0.4f }
        .clickable(source, null, enabled = enabled, onClick = onClick)
}

/** زر: أيقونة وتحتها اسمه */
@Composable
fun LabeledTile(
    icon: String, label: String, bg: Color, fg: Color, modifier: Modifier = Modifier,
    enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit
) {
    Column(
        modifier.springPress(enabled && !busy, onClick).clip(RoundedCornerShape(26.dp)).background(bg).height(82.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(26.dp), color = fg, strokeWidth = 2.5.dp)
        else LineIcon(icon, fg, 26.dp)
        Text(label, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/** كبسولة: أيقونة وجنبها اسمها */
@Composable
fun CapsuleButton(icon: String, label: String, bg: Color, fg: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.springPress(enabled, onClick).clip(CircleShape).background(bg).height(46.dp).padding(horizontal = 18.dp),
        Arrangement.spacedBy(8.dp), Alignment.CenterVertically
    ) {
        LineIcon(icon, fg, 18.dp)
        Text(label, color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** اختيار بين خيارين بحبّة تنزلق */
@Composable
fun SlidingChoice(
    title: String, options: List<Pair<String, String>>, selected: Int,
    color: Color, onColor: Color, enabled: Boolean = true, onSelect: (Int) -> Unit
) {
    val pos by animateFloatAsState(selected.toFloat(), spring(0.72f, 380f), label = "thumb")
    val thumb by androidx.compose.animation.animateColorAsState(color, label = "thumbColor")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = Color(0xFF98989F), fontSize = 12.sp)
        BoxWithConstraints(Modifier.fillMaxWidth().height(48.dp).clip(CircleShape).background(Color(0xFF2C2C2E)).padding(4.dp)) {
            val w = maxWidth / options.size
            Box(Modifier.offset(x = w * pos).width(w).fillMaxHeight().clip(CircleShape).background(thumb))
            Row(Modifier.fillMaxSize()) {
                options.forEachIndexed { i, (icon, label) ->
                    val fg = if (i == selected) onColor else Color.White
                    Row(
                        Modifier.weight(1f).fillMaxHeight().springPress(enabled) { onSelect(i) },
                        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically
                    ) {
                        LineIcon(icon, fg, 18.dp)
                        Text(label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
