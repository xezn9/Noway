package com.music.noidea.presentation.navigation

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.catalog.components.LiquidBottomTab
import com.kyant.backdrop.catalog.components.LiquidBottomTabs
import com.music.noidea.R

/** Index of the bottom tab for a route, or null when the route is not a main tab page. */
internal fun bottomTabIndexOf(route: String): Int? = when {
    route.contains("Home") -> 0
    route.contains("Songs") -> 1
    route.contains("Playlists") -> 2
    route.contains("Settings") -> 3
    else -> null
}

/**
 * The app's bottom navigation bar, built on the LiquidBottomTabs (liquid glass) component.
 * Same four destinations as before: Home, Songs (with the song count), Playlists, Settings.
 */
@Composable
fun ReviveGlassBottomBar(
    currentRoute: String,
    songsCount: Int,
    backdrop: Backdrop,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val routeIndex = bottomTabIndexOf(currentRoute)
    var selectedTab by remember { mutableIntStateOf(routeIndex ?: 0) }
    LaunchedEffect(routeIndex) {
        if (routeIndex != null) selectedTab = routeIndex
    }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    val icons = listOf(
        Icons.Rounded.Home,
        Icons.Rounded.MusicNote,
        Icons.Rounded.PlaylistPlay,
        Icons.Rounded.Settings
    )
    val labels = listOf(
        stringResource(R.string.home),
        stringResource(R.string.songs),
        stringResource(R.string.playlists),
        stringResource(R.string.settings)
    )

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        LiquidBottomTabs(
            selectedTabIndex = { selectedTab },
            onTabSelected = onTabSelected,
            backdrop = backdrop,
            tabsCount = 4,
            darkTheme = isDark,
            accentColor = MaterialTheme.colorScheme.primary,
            modifier = modifier
        ) {
            repeat(4) { i ->
                LiquidBottomTab(onClick = { onTabSelected(i) }) {
                    Icon(
                        imageVector = icons[i],
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )
                    if (i == 1) {
                        // Songs tab: label + song count on one line so all icons stay aligned
                        Row {
                            Text(
                                text = labels[i],
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = " $songsCount",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        }
                    } else {
                        Text(
                            text = labels[i],
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
