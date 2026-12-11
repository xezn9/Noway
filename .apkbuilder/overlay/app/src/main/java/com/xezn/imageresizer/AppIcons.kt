package com.xezn.imageresizer

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp

/** أيقونات الواجهة من vector drawables صغيرة داخل التطبيق (بدل رموز SF)، عشان حجم الـ APK. */
@Composable
fun AppIcon(res: Int, size: Dp, modifier: Modifier = Modifier, tint: Color = Color.White) {
    Icon(painterResource(res), contentDescription = null, modifier = modifier.size(size), tint = tint)
}
