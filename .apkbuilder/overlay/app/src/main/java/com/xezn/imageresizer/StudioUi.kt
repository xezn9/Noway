package com.xezn.imageresizer

import androidx.compose.foundation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.*

val Ink = Color(0xFF0B0D14)
val Mint = Color(0xFF35E0A1)
val Coral = Color(0xFFFF5D73)
val Glass = Color(0x1FFFFFFF)

object StudioIcons {
    const val Close = "M6 6L18 18M18 6L6 18"
    const val Check = "M4 12.5L9.5 18L20 6.5"
    const val Undo = "M9 5L4 10L9 15M4 10H14C17.5 10 20 12.5 20 15.5S17.5 20 14 20H11"
    const val Restore = "M4 20C8 20 9 18 9 15.5C7 14 4.5 15 4 20ZM9.5 14L19 4M17 14V21M13.500 17.500H20.500"
    const val Cut = "M8.500 6A2.500 2.500 0 1 0 3.500 6A2.500 2.500 0 1 0 8.500 6M8.500 18A2.500 2.500 0 1 0 3.500 18A2.500 2.500 0 1 0 8.500 18M8 7.500L20 18M8 16.500L20 6"
    const val Wand = "M4 20L15 9M17 3V7M15 5H19M7 5V8M5.500 6.500H8.500M19 12V15M17.500 13.500H20.500"
    const val Brush = "M14 4L20 10L11 19H5V13ZM12 6L18 12"
    const val Save = "M12 4V15M7 10.500L12 15.500L17 10.500M5 20H19"
    const val Photo = "M4 5H20V19H4ZM4 16L9 11L14 16L16.500 13.500L20 17M15.500 9H15.600"
}

@Composable
fun StudioButton(
    icon: String, label: String, color: Color = Glass, size: Dp = 52.dp,
    enabled: Boolean = true, busy: Boolean = false, tint: Color = Color.White, onClick: () -> Unit
) {
    Box(
        Modifier.size(size).clip(CircleShape)
            .background(color.copy(alpha = color.alpha * if (enabled) 1f else 0.35f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
            .clickable(enabled = enabled && !busy, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(size * 0.45f), color = tint, strokeWidth = 2.5.dp)
        else Canvas(Modifier.size(size * 0.46f)) {
            val path = PathParser().parsePathString(icon).toPath()
            scale(this.size.width / 24f, Offset.Zero) {
                drawPath(path, tint.copy(alpha = if (enabled) 1f else 0.4f), style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}
