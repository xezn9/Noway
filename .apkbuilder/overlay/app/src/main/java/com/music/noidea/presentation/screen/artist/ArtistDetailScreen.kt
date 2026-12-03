package com.music.noidea.presentation.screen.artist

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import coil.compose.AsyncImage
import com.music.noidea.R
import com.music.noidea.data.repository.MusicRepository
import com.music.noidea.domain.model.Album
import com.music.noidea.domain.model.Song
import com.music.noidea.presentation.components.AlbumListItem
import com.music.noidea.presentation.components.SongItem
import com.music.noidea.presentation.navigation.ArtistDetail
import com.music.noidea.service.MusicPlayer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistDetailScreen(
    onNavigateBack: () -> Unit,
    onSongClick: (Song, List<Song>) -> Unit,
    onAlbumClick: (Long) -> Unit = {},
    onSongDetailClick: (Long) -> Unit = {},
    viewModel: ArtistDetailViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var expandedSongMenu by remember { mutableStateOf<Long?>(null) }

    // Start playback from the artist's song list (then open the player)
    val playAll: () -> Unit = {
        val songs = uiState.songs
        if (songs.isNotEmpty()) {
            viewModel.setShuffle(false)
            onSongClick(songs.first(), songs)
        }
    }
    val shuffleAll: () -> Unit = {
        val songs = uiState.songs
        if (songs.isNotEmpty()) {
            viewModel.setShuffle(true)
            onSongClick(songs.random(), songs)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.loadArtistData()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    IconButton(onClick = playAll) {
                        Icon(Icons.Default.PlayArrow, contentDescription = stringResource(R.string.play_all))
                    }
                    IconButton(onClick = shuffleAll) {
                        Icon(Icons.Default.Shuffle, contentDescription = stringResource(R.string.shuffle))
                    }
                }
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        modifier = Modifier
                            .size(180.dp)
                            .clip(MaterialTheme.shapes.extraLarge),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        if (uiState.artistImageUri != null) {
                            AsyncImage(
                                model = uiState.artistImageUri,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    modifier = Modifier.size(80.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = uiState.artistName,
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${uiState.albums.size} ${stringResource(R.string.albums)} - ${uiState.songs.size} ${stringResource(R.string.songs)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Button(onClick = playAll) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.play_all))
                        }
                        OutlinedButton(onClick = shuffleAll) {
                            Icon(Icons.Default.Shuffle, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.shuffle))
                        }
                    }
                }
            }

            item {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        text = { Text(stringResource(R.string.songs)) }
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        text = { Text(stringResource(R.string.albums)) }
                    )
                }
            }

            if (selectedTab == 0) {
                items(uiState.songs, key = { it.id }) { song ->
                    Box {
                        SongItem(
                            song = song,
                            onPlayClick = { onSongClick(song, uiState.songs) },
                            onMenuClick = { expandedSongMenu = song.id }
                        )
                        DropdownMenu(
                            expanded = expandedSongMenu == song.id,
                            onDismissRequest = { expandedSongMenu = null }
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.song_info)) },
                                onClick = {
                                    expandedSongMenu = null
                                    onSongDetailClick(song.id)
                                },
                                leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.add_to_queue)) },
                                onClick = {
                                    expandedSongMenu = null
                                    viewModel.addToQueue(song)
                                },
                                leadingIcon = { Icon(Icons.Default.AddToQueue, contentDescription = null) }
                            )
                            song.albumId?.let { albumId ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.go_to_album)) },
                                    onClick = {
                                        expandedSongMenu = null
                                        onAlbumClick(albumId)
                                    },
                                    leadingIcon = { Icon(Icons.Default.Album, contentDescription = null) }
                                )
                            }
                        }
                    }
                }
            } else {
                items(uiState.albums, key = { it.id }) { album ->
                    AlbumListItem(
                        album = album,
                        onClick = { onAlbumClick(album.id) }
                    )
                }
            }
        }
    }
}

data class ArtistDetailUiState(
    val artistId: Long = 0,
    val artistName: String = "Unknown Artist",
    val songs: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artistImageUri: String? = null,
    val isLoading: Boolean = false
)

@HiltViewModel
class ArtistDetailViewModel @Inject constructor(
    private val repository: MusicRepository,
    private val musicPlayer: MusicPlayer,
    savedStateHandle: SavedStateHandle
) : ViewModel() {

    private val artistDetail: ArtistDetail = savedStateHandle.toRoute<ArtistDetail>()

    private val _uiState = MutableStateFlow(ArtistDetailUiState(artistId = artistDetail.artistId))
    val uiState: StateFlow<ArtistDetailUiState> = _uiState.asStateFlow()

    fun loadArtistData() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val songs = repository.getSongsByArtist(artistDetail.artistId)

            // Build the albums list from the artist's songs
            val albums = songs
                .filter { it.albumId != null }
                .groupBy { it.albumId!! }
                .map { (albumId, albumSongs) ->
                    val first = albumSongs.first()
                    Album(
                        id = albumId,
                        name = first.album,
                        artist = first.artist,
                        albumArtUri = albumSongs.firstNotNullOfOrNull { it.albumArtUri },
                        numberOfSongs = albumSongs.size
                    )
                }

            _uiState.value = _uiState.value.copy(
                songs = songs,
                albums = albums,
                isLoading = false,
                artistName = songs.firstOrNull()?.artist ?: "Unknown Artist",
                // MediaStore has no artist photo, so use the first available cover art
                artistImageUri = songs.firstNotNullOfOrNull { it.albumArtUri }
            )
        }
    }

    fun setShuffle(enabled: Boolean) {
        musicPlayer.setShuffleEnabled(enabled)
    }

    fun addToQueue(song: Song) {
        musicPlayer.addToQueue(song)
    }
}