package com.music.noidea.presentation.screen.artist

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.music.noidea.R
import com.music.noidea.data.online.OnlineMusicRepository
import com.music.noidea.data.online.asHighResThumbnail
import com.music.noidea.data.online.toSong
import com.music.noidea.domain.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OnlineArtistUiState(
    val isLoading: Boolean = true,
    val hasError: Boolean = false,
    val name: String = "",
    val thumbnailUrl: String? = null,
    val description: String? = null,
    val songs: List<Song> = emptyList(),
    /** True while the remaining pages of the artist's songs are still being fetched. */
    val isLoadingMore: Boolean = false,
)

/** Shows ALL the songs of a YouTube Music artist (first page quickly, the rest keeps loading). */
@HiltViewModel
class OnlineArtistViewModel @Inject constructor(
    private val repository: OnlineMusicRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val browseId: String = savedStateHandle["browseId"] ?: ""

    private val _uiState = MutableStateFlow(OnlineArtistUiState())
    val uiState: StateFlow<OnlineArtistUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.value = OnlineArtistUiState(isLoading = true)

            val first = repository.getArtistSongs(browseId).getOrNull()
            if (first == null) {
                _uiState.update { it.copy(isLoading = false, hasError = true) }
                return@launch
            }

            val thumbnail = first.artist.thumbnailUrl?.asHighResThumbnail()
            _uiState.value = OnlineArtistUiState(
                isLoading = false,
                name = first.artist.name,
                thumbnailUrl = thumbnail,
                description = first.description,
                songs = first.songs.distinctBy { it.videoId }.map { it.toSong(thumbnail) },
                isLoadingMore = first.continuation != null,
            )

            var token = first.continuation
            var pages = 0
            while (token != null && pages < MAX_EXTRA_PAGES) {
                val more = repository.getArtistSongsMore(token).getOrNull() ?: break
                _uiState.update { state ->
                    state.copy(
                        songs = (state.songs + more.songs.map { it.toSong(thumbnail) })
                            .distinctBy { it.videoId }
                    )
                }
                token = more.continuation
                pages++
            }
            _uiState.update { it.copy(isLoadingMore = false) }
        }
    }

    private companion object {
        const val MAX_EXTRA_PAGES = 25
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlineArtistScreen(
    onNavigateBack: () -> Unit,
    onPlay: (Song, List<Song>) -> Unit,
    viewModel: OnlineArtistViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.isLoading -> Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator() }

            state.hasError -> Column(
                modifier = Modifier.fillMaxSize().padding(padding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(stringResource(R.string.online_artist_error))
                Spacer(Modifier.height(12.dp))
                Button(onClick = viewModel::load) { Text(stringResource(R.string.online_retry)) }
            }

            else -> LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
                item {
                    ArtistHeader(state)
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { state.songs.firstOrNull()?.let { onPlay(it, state.songs) } },
                            enabled = state.songs.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.play))
                        }
                        OutlinedButton(
                            onClick = {
                                val shuffled = state.songs.shuffled()
                                shuffled.firstOrNull()?.let { onPlay(it, shuffled) }
                            },
                            enabled = state.songs.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Shuffle, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.shuffle))
                        }
                    }
                }
                itemsIndexed(state.songs, key = { _, song -> song.id }) { _, song ->
                    ArtistSongRow(song = song, onClick = { onPlay(song, state.songs) })
                }
                if (state.isLoadingMore) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) { CircularProgressIndicator(modifier = Modifier.size(28.dp)) }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun ArtistHeader(state: OnlineArtistUiState) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            modifier = Modifier.size(132.dp).clip(CircleShape),
            tonalElevation = 4.dp
        ) {
            if (state.thumbnailUrl != null) {
                AsyncImage(
                    model = state.thumbnailUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(56.dp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = state.name,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Text(
            text = "${state.songs.size} ${stringResource(R.string.songs)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ArtistSongRow(song: Song, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)),
            tonalElevation = 2.dp
        ) {
            AsyncImage(
                model = song.albumArtUri,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.album,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (song.duration > 0) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = song.formattedDuration,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
