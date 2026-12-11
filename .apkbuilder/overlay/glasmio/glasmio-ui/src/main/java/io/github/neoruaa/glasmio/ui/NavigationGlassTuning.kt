package io.github.neoruaa.glasmio.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * تحكم التطبيق بزجاج الشريط السفلي. القيم دوال حتى تنقرأ وقت الرسم، فيتغير الشريط مباشرة أثناء السحب.
 * null = مادة Glasmio الأصلية.
 */
class NavigationGlassTuning(
    val blurDp: () -> Float,
    val lensScale: () -> Float,
    val surfaceAlpha: () -> Float,
    val surfaceColor: (isDark: Boolean) -> Color = { if (it) Color(0xFF121212) else Color(0xFFFAFAFA) },
)

val LocalNavigationGlassTuning = staticCompositionLocalOf<NavigationGlassTuning?> { null }
