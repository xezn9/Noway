package com.xezn.imageresizer

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import io.github.neoruaa.glasmio.icons.SfIcon

/** كل أيقونات الواجهة من مكتبة Glasmio (SF Symbols). المفتاح القديم R.drawable يتحول لاسم الرمز. */
private fun symbolName(res: Int): String = when (res) {
    R.drawable.ic_row_photo -> "photo"
    R.drawable.ic_row_text -> "textformat"
    R.drawable.ic_row_folder -> "folder.fill"
    R.drawable.ic_row_note -> "music.note"
    R.drawable.ic_row_moon -> "moon.fill"
    R.drawable.ic_row_palette -> "paintpalette"
    R.drawable.ic_row_app -> "app"
    R.drawable.ic_row_width -> "arrow.left.and.right"
    R.drawable.ic_row_height -> "arrow.up.and.down"
    R.drawable.ic_row_lock -> "lock.fill"
    R.drawable.ic_row_unlock -> "lock.open.fill"
    R.drawable.ic_tab_size -> "doc"
    R.drawable.ic_tab_resize -> "arrow.up.left.and.arrow.down.right"
    else -> "app"
}

@Composable
fun AppIcon(res: Int, size: Dp, modifier: Modifier = Modifier, tint: Color = Color.White) {
    SfIcon(symbolName(res), contentDescription = null, modifier = modifier, tint = tint, size = size)
}
