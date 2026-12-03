package com.music.noidea.presentation.navigation

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Height of the floating bottom bars (mini player + glass tab bar) drawn over the main tab screens.
 * Tab screens add this to the bottom contentPadding of their scrolling lists so the last item
 * can scroll above the bar while the rest of the list scrolls *behind* the glass.
 */
val LocalBottomBarInset = compositionLocalOf { 0.dp }
