package com.music.noidea.presentation.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.music.noidea.R
import com.music.noidea.domain.model.Album
import com.music.noidea.domain.model.Artist
import com.music.noidea.domain.model.Song
import com.music.noidea.presentation.components.BottomPlayerBar
import com.music.noidea.presentation.theme.rememberAlbumColors
import com.music.noidea.presentation.screen.album.AlbumDetailScreen
import com.music.noidea.presentation.screen.album.AlbumDetailViewModel
import com.music.noidea.presentation.screen.artist.ArtistDetailScreen
import com.music.noidea.presentation.screen.artist.ArtistDetailViewModel
import com.music.noidea.presentation.screen.artist.OnlineArtistScreen
import com.music.noidea.data.online.toSong
import com.music.noidea.presentation.screen.home.OnlineHomeScreen
import com.music.noidea.presentation.screen.home.OnlineHomeViewModel
import com.music.noidea.presentation.screen.home.HomeViewModel
import com.music.noidea.presentation.screen.player.PlayerScreen
import com.music.noidea.presentation.screen.player.PlayerViewModel
import com.music.noidea.presentation.screen.player.QueueScreen
import com.music.noidea.presentation.screen.playlist.FavoritesScreen
import com.music.noidea.presentation.screen.playlist.PlaylistDetailScreen
import com.music.noidea.presentation.screen.playlist.PlaylistScreen
import com.music.noidea.presentation.screen.playlist.PlaylistViewModel
import com.music.noidea.presentation.screen.playlist.RecentScreen
import com.music.noidea.presentation.screen.search.SearchScreen
import com.music.noidea.presentation.screen.search.SearchViewModel
import com.music.noidea.presentation.screen.settings.SettingsScreen
import com.music.noidea.presentation.screen.settings.SettingsViewModel
import com.music.noidea.presentation.screen.song.SongDetailScreen
import com.music.noidea.service.MusicPlayer
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

// Custom easing curves for smoother animations
private val SmoothEasing = CubicBezierEasing(0.4f, 0.0f, 0.2f, 1.0f)
private val DecelerateEasing = CubicBezierEasing(0.0f, 0.0f, 0.2f, 1.0f)
private val AccelerateEasing = CubicBezierEasing(0.4f, 0.0f, 1.0f, 1.0f)
private val EmphasizedEasing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

// Spring animation specs
private val DefaultSpringSpec = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessLow
)

private val BouncySpringSpec = spring<Float>(
    dampingRatio = Spring.DampingRatioMediumBouncy,
    stiffness = Spring.StiffnessMedium
)

// Transition animations for different screen types

// Standard horizontal slide transition (for most screens)
private fun standardEnterTransition(): EnterTransition {
    return slideInHorizontally(
        initialOffsetX = { it },
        animationSpec = tween(350, easing = DecelerateEasing)
    ) + fadeIn(
        animationSpec = tween(200, easing = SmoothEasing)
    )
}

private fun standardExitTransition(): ExitTransition {
    return slideOutHorizontally(
        targetOffsetX = { -it / 3 },
        animationSpec = tween(350, easing = AccelerateEasing)
    ) + fadeOut(
        animationSpec = tween(200, easing = SmoothEasing)
    )
}

private fun standardPopEnterTransition(): EnterTransition {
    return slideInHorizontally(
        initialOffsetX = { -it / 3 },
        animationSpec = tween(350, easing = DecelerateEasing)
    ) + fadeIn(
        animationSpec = tween(200, easing = SmoothEasing)
    )
}

private fun standardPopExitTransition(): ExitTransition {
    return slideOutHorizontally(
        targetOffsetX = { it },
        animationSpec = tween(350, easing = AccelerateEasing)
    ) + fadeOut(
        animationSpec = tween(200, easing = SmoothEasing)
    )
}

// 与 sharedElement 封面衔接：整屏仅用淡入淡出，位移/缩放交给共享封面
private fun playerEnterTransition(): EnterTransition =
    fadeIn(tween(340, easing = FastOutSlowInEasing))

private fun playerExitTransition(): ExitTransition =
    fadeOut(tween(260, easing = FastOutSlowInEasing))

// Queue screen slides up
private fun queueEnterTransition(): EnterTransition {
    return slideInVertically(
        initialOffsetY = { it },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMedium
        )
    ) + fadeIn(
        animationSpec = tween(250, easing = SmoothEasing)
    )
}

private fun queueExitTransition(): ExitTransition {
    return slideOutVertically(
        targetOffsetY = { it },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        )
    ) + fadeOut(
        animationSpec = tween(150, easing = SmoothEasing)
    )
}

// Modal/bottom sheet style transitions for detail screens
private fun detailEnterTransition(): EnterTransition {
    return slideInHorizontally(
        initialOffsetX = { it / 2 },
        animationSpec = tween(400, easing = EmphasizedEasing)
    ) + fadeIn(
        animationSpec = tween(300, easing = SmoothEasing)
    ) + scaleIn(
        initialScale = 0.95f,
        animationSpec = tween(400, easing = EmphasizedEasing)
    )
}

private fun detailExitTransition(): ExitTransition {
    return slideOutHorizontally(
        targetOffsetX = { it / 2 },
        animationSpec = tween(350, easing = AccelerateEasing)
    ) + fadeOut(
        animationSpec = tween(200, easing = SmoothEasing)
    ) + scaleOut(
        targetScale = 0.95f,
        animationSpec = tween(350, easing = AccelerateEasing)
    )
}

/** Navigate to a bottom tab by index (0 Home, 1 Songs, 2 Playlists, 3 Settings); no-op if already there. */
private fun NavHostController.navigateToTab(index: Int) {
    val route = currentBackStackEntry?.destination?.route.orEmpty()
    val options: NavOptionsBuilder.() -> Unit = {
        popUpTo(Home) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
    when (index) {
        0 -> if (!route.contains("Home")) navigate(Home, options)
        1 -> if (!route.contains("Songs")) navigate(Songs, options)
        2 -> if (!route.contains("Playlists")) navigate(Playlists, options)
        3 -> if (!route.contains("Settings")) navigate(Settings, options)
    }
}

@HiltViewModel
class SharedMusicViewModel @Inject constructor(
    val musicPlayer: MusicPlayer
) : androidx.lifecycle.ViewModel()

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun ReviveNavigation(
    navController: NavHostController = rememberNavController(),
    viewModel: SharedMusicViewModel = hiltViewModel()
) {
    val musicPlayer = viewModel.musicPlayer
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: ""

    val playerState by musicPlayer.playerState.collectAsState()
    val isPlaying by musicPlayer.isPlaying.collectAsState()

    val isDarkForArtPalette = isSystemInDarkTheme()
    val nowPlayingArtColors = rememberAlbumColors(
        playerState.currentSong?.albumArtUri,
        isDarkForArtPalette
    )

    val homeViewModel: HomeViewModel = hiltViewModel()
    val homeUiState by homeViewModel.uiState.collectAsState()

    val bottomNavRoutes = listOf(
        Home::class.qualifiedName ?: "Home",
        Songs::class.qualifiedName ?: "Songs",
        Playlists::class.qualifiedName ?: "Playlists",
        Settings::class.qualifiedName ?: "Settings"
    )

    // Hide bottom bar on full-screen pages like Player and Queue
    val isFullScreenPage = currentRoute.contains("Player") || 
            currentRoute.contains("Queue") ||
            currentRoute.contains("SongDetail")

    val isBottomBarVisible = (currentRoute.contains("Home") ||
            currentRoute.contains("Songs") ||
            currentRoute.contains("Playlists") ||
            currentRoute.contains("Settings")) && !isFullScreenPage

    // Show bottom player bar only when there's a song and not on full-screen pages
    val showBottomPlayerBar = playerState.currentSong != null && !isFullScreenPage

    val backdrop = rememberLayerBackdrop()
    val density = LocalDensity.current
    var barsHeightPx by remember { mutableIntStateOf(0) }
    val barsHeight = with(density) { barsHeightPx.toDp() }

    SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
        val sharedTransitionScope = this
        Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        // Bottom bars float over the content (so the glass bar has something to blur),
        // therefore the Scaffold only reserves the top/side system insets.
        contentWindowInsets = WindowInsets.systemBars.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        )
    ) { paddingValues ->
        // Determine if current page should use padding (non-fullscreen pages)
        val contentPadding = if (isFullScreenPage) PaddingValues(0.dp) else paddingValues
        // Detail pages (no tab bar) keep their content above the mini player;
        // main tab pages draw behind the glass bar instead and pad their lists themselves.
        val extraBottomPadding =
            if (isFullScreenPage || isBottomBarVisible) 0.dp else barsHeight

        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(backdrop)
                    .background(MaterialTheme.colorScheme.background)
                    .then(
                        if (!isFullScreenPage) Modifier.consumeWindowInsets(WindowInsets.systemBars)
                        else Modifier
                    )
            ) {
                CompositionLocalProvider(LocalBottomBarInset provides barsHeight) {
                        NavHost(
                            navController = navController,
                            startDestination = Home,
                            modifier = Modifier
                                .padding(contentPadding)
                                .padding(bottom = extraBottomPadding),
                            enterTransition = { standardEnterTransition() },
                            exitTransition = { standardExitTransition() },
                            popEnterTransition = { standardPopEnterTransition() },
                            popExitTransition = { standardPopExitTransition() }
                        ) {
                            composable<Home> {
                                // Home tab = YouTube Music (the local library lives in the Songs tab)
                                val onlineViewModel: OnlineHomeViewModel = hiltViewModel()
                                val onlineState by onlineViewModel.uiState.collectAsState()
                                OnlineHomeScreen(
                                    uiState = onlineState,
                                    messages = onlineViewModel.messages,
                                    onQueryChange = onlineViewModel::onQueryChange,
                                    onSongClick = { song, list ->
                                        val queue = list.distinctBy { it.videoId }.map { it.toSong() }
                                        musicPlayer.playSong(song.toSong(), queue)
                                        navController.navigate(Player)
                                    },
                                    onItemClick = { item ->
                                        onlineViewModel.playItem(item) { first, queue ->
                                            musicPlayer.playSong(first, queue)
                                            navController.navigate(Player)
                                        }
                                    },
                                    onRetry = onlineViewModel::load,
                                    onLoadMore = onlineViewModel::loadMore
                                )
                            }

                            composable<Songs> {
                                com.music.noidea.presentation.screen.song.SongsScreen(
                                    songs = homeUiState.songs,
                                    favoriteSongIds = homeUiState.favoriteSongIds,
                                    playlists = homeUiState.playlists,
                                    onSongClick = { song, songList ->
                                        musicPlayer.playSong(song, songList)
                                        navController.navigate(Player)
                                    },
                                    onFavoriteClick = { songId ->
                                        homeViewModel.toggleFavorite(songId)
                                    },
                                    onSongDetailClick = { songId ->
                                        navController.navigate(com.music.noidea.presentation.navigation.SongDetail(songId))
                                    },
                                    onAddToPlaylist = { playlistId, songId ->
                                        homeViewModel.addToPlaylist(playlistId, songId)
                                    },
                                    onCreatePlaylist = { name ->
                                        homeViewModel.createPlaylist(name)
                                    },
                                    onSearchClick = {
                                        navController.navigate(Search)
                                    },
                                    onRefresh = {
                                        homeViewModel.refresh()
                                    }
                                )
                            }

                            composable<Playlists> {
                                PlaylistScreen(
                                    onPlaylistClick = { playlistId ->
                                        navController.navigate(PlaylistDetail(playlistId))
                                    },
                                    onFavoritesClick = {
                                        navController.navigate(Favorites)
                                    },
                                    onRecentClick = {
                                        navController.navigate(Recent)
                                    }
                                )
                            }

                            composable<Settings> {
                                SettingsScreen()
                            }

                            composable<Search> {
                                SearchScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onSongClick = { song, songList ->
                                        musicPlayer.playSong(song, songList)
                                        navController.navigate(Player)
                                    },
                                    onFavoriteClick = { songId -> }
                                )
                            }

                            composable<Player>(
                                enterTransition = { playerEnterTransition() },
                                exitTransition = { playerExitTransition() },
                                popEnterTransition = { playerEnterTransition() },
                                popExitTransition = { playerExitTransition() }
                            ) {
                                PlayerScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onQueueClick = { navController.navigate(Queue) },
                                    onSongDetailClick = { songId ->
                                        navController.navigate(SongDetail(songId))
                                    },
                                    onAlbumClick = { albumId ->
                                        albumId?.let { navController.navigate(AlbumDetail(it)) }
                                    },
                                    onArtistClick = { artistId ->
                                        artistId?.let { navController.navigate(ArtistDetail(it)) }
                                    },
                                    onOnlineArtistClick = { browseId ->
                                        navController.navigate(OnlineArtistDetail(browseId))
                                    },
                                    sharedTransitionScope = sharedTransitionScope,
                                    animatedContentScope = this@composable
                                )
                            }

                            composable<Queue>(
                                enterTransition = { queueEnterTransition() },
                                exitTransition = { queueExitTransition() },
                                popEnterTransition = { queueEnterTransition() },
                                popExitTransition = { queueExitTransition() }
                            ) {
                                QueueScreen(
                                    onNavigateBack = { navController.popBackStack() }
                                )
                            }

                            composable<AlbumDetail>(
                                enterTransition = { detailEnterTransition() },
                                exitTransition = { standardExitTransition() },
                                popEnterTransition = { standardPopEnterTransition() },
                                popExitTransition = { detailExitTransition() }
                            ) {
                                val viewModel: AlbumDetailViewModel = hiltViewModel()
                                AlbumDetailScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onSongClick = { song, songList ->
                                        musicPlayer.playSong(song, songList)
                                        navController.navigate(Player)
                                    }
                                )
                            }

                            composable<ArtistDetail>(
                                enterTransition = { detailEnterTransition() },
                                exitTransition = { standardExitTransition() },
                                popEnterTransition = { standardPopEnterTransition() },
                                popExitTransition = { detailExitTransition() }
                            ) {
                                val viewModel: ArtistDetailViewModel = hiltViewModel()
                                ArtistDetailScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onSongClick = { song, songList ->
                                        musicPlayer.playSong(song, songList)
                                        navController.navigate(Player)
                                    },
                                    onAlbumClick = { albumId ->
                                        navController.navigate(AlbumDetail(albumId))
                                    },
                                    onSongDetailClick = { songId ->
                                        navController.navigate(SongDetail(songId))
                                    }
                                )
                            }

                            composable<OnlineArtistDetail>(
                                enterTransition = { detailEnterTransition() },
                                exitTransition = { standardExitTransition() },
                                popEnterTransition = { standardPopEnterTransition() },
                                popExitTransition = { detailExitTransition() }
                            ) {
                                OnlineArtistScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onPlay = { song, songList ->
                                        musicPlayer.playSong(song, songList)
                                        // Go back to the existing player screen if it is below us.
                                        if (!navController.popBackStack<Player>(inclusive = false)) {
                                            navController.navigate(Player)
                                        }
                                    }
                                )
                            }

                            composable<FolderDetail> {
                                // Folder detail screen
                            }

                            composable<PlaylistDetail> {
                                val args = it.toRoute<PlaylistDetail>()
                                PlaylistDetailScreen(
                                    playlistId = args.playlistId,
                                    onNavigateBack = { navController.popBackStack() },
                                    onSongClick = { song, songList ->
                                        musicPlayer.playSong(song, songList)
                                        navController.navigate(Player)
                                    }
                                )
                            }

                            composable<Favorites> {
                                FavoritesScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onSongClick = { song, songList ->
                                        musicPlayer.playSong(song, songList)
                                        navController.navigate(Player)
                                    }
                                )
                            }

                            composable<Recent> {
                                RecentScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onSongClick = { song, songList ->
                                        musicPlayer.playSong(song, songList)
                                        navController.navigate(Player)
                                    }
                                )
                            }

                            composable<SongDetail> {
                                SongDetailScreen(
                                    onNavigateBack = { navController.popBackStack() },
                                    onPlaySong = { song, songList ->
                                        musicPlayer.playSong(song, songList)
                                        navController.navigate(Player)
                                    },
                                    onAlbumClick = { albumId ->
                                        navController.navigate(AlbumDetail(albumId))
                                    },
                                    onArtistClick = { artistId ->
                                        navController.navigate(ArtistDetail(artistId))
                                    },
                                    onOnlineArtistClick = { browseId ->
                                        navController.navigate(OnlineArtistDetail(browseId))
                                    }
                                )
                            }
                        }
            }
            }

            // Floating bottom bars: mini player + liquid glass tab bar
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { barsHeightPx = it.height }
            ) {
                // Bottom Player Bar with smooth entry animation
                AnimatedVisibility(
                    visible = showBottomPlayerBar,
                    enter = fadeIn(
                        animationSpec = tween(300, easing = SmoothEasing)
                    ) + slideInVertically(
                        initialOffsetY = { it },
                        animationSpec = tween(350, easing = DecelerateEasing)
                    ),
                    exit = fadeOut(
                        animationSpec = tween(200, easing = SmoothEasing)
                    ) + slideOutVertically(
                        targetOffsetY = { it },
                        animationSpec = tween(250, easing = AccelerateEasing)
                    )
                ) {
                    BottomPlayerBar(
                        playerState = playerState,
                        onPlayPauseClick = { musicPlayer.playPause() },
                        onNextClick = { musicPlayer.playNext() },
                        onPreviousClick = { musicPlayer.playPrevious() },
                        onBarClick = { navController.navigate(Player) },
                        accentPrimary = nowPlayingArtColors.primary,
                        accentSecondary = nowPlayingArtColors.secondary,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = this@AnimatedVisibility
                    )
                }

                // Liquid glass navigation bar
                AnimatedVisibility(
                    visible = isBottomBarVisible,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    ReviveGlassBottomBar(
                        currentRoute = currentRoute,
                        songsCount = homeUiState.songs.size,
                        backdrop = backdrop,
                        onTabSelected = { navController.navigateToTab(it) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 28.dp, vertical = 14.dp)
                    )
                }
            }
        }
    }
    }
}
