package com.music.noidea.presentation.screen.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.noidea.data.online.OnlineMusicRepository
import com.music.noidea.data.online.toSong
import com.music.noidea.domain.model.OnlineAlbum
import com.music.noidea.domain.model.OnlineArtist
import com.music.noidea.domain.model.OnlineItem
import com.music.noidea.domain.model.OnlinePlaylist
import com.music.noidea.domain.model.OnlineSearchType
import com.music.noidea.domain.model.OnlineSection
import com.music.noidea.domain.model.OnlineSong
import com.music.noidea.domain.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

data class OnlineHomeUiState(
    val isLoading: Boolean = true,
    val sections: List<OnlineSection> = emptyList(),
    val continuation: String? = null,
    val isLoadingMore: Boolean = false,
    val hasError: Boolean = false,
    val query: String = "",
    val isSearching: Boolean = false,
    val searchResults: List<OnlineSong> = emptyList(),
    /** True while an album / playlist / artist is being resolved into songs. */
    val isResolvingItem: Boolean = false
)

@HiltViewModel
class OnlineHomeViewModel @Inject constructor(
    private val repository: OnlineMusicRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnlineHomeUiState())
    val uiState: StateFlow<OnlineHomeUiState> = _uiState.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private var searchJob: Job? = null

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, hasError = false) }

            // Prefer the device's country (better local content); fall back to US if unsupported.
            val country = Locale.getDefault().country.ifBlank { "US" }
            repository.setLocale(gl = country, hl = "en")
            var result = repository.home()
            if ((result.isFailure || result.getOrNull()?.sections.isNullOrEmpty()) && country != "US") {
                repository.setLocale(gl = "US", hl = "en")
                result = repository.home()
            }

            val home = result.getOrNull()
            if (home == null || home.sections.isEmpty()) {
                _uiState.update { it.copy(isLoading = false, hasError = true) }
            } else {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        hasError = false,
                        sections = home.sections.filter { s -> s.items.isNotEmpty() },
                        continuation = home.continuation
                    )
                }
            }
        }
    }

    fun loadMore() {
        val state = _uiState.value
        val token = state.continuation ?: return
        if (state.isLoadingMore) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMore = true) }
            val more = repository.homeMore(token).getOrNull()
            _uiState.update {
                if (more == null) {
                    it.copy(isLoadingMore = false, continuation = null)
                } else {
                    it.copy(
                        isLoadingMore = false,
                        sections = it.sections + more.sections.filter { s -> s.items.isNotEmpty() },
                        continuation = more.continuation
                    )
                }
            }
        }
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(isSearching = false, searchResults = emptyList()) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(450) // debounce while typing
            _uiState.update { it.copy(isSearching = true) }
            val page = repository.search(query.trim(), OnlineSearchType.SONGS).getOrNull()
            _uiState.update {
                it.copy(isSearching = false, searchResults = page?.songs.orEmpty().distinctBy { s -> s.videoId })
            }
        }
    }

    /**
     * Songs play directly. Albums / playlists / artists are first turned into a list of songs
     * and the first one starts playing.
     */
    fun playItem(item: OnlineItem, onPlay: (Song, List<Song>) -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isResolvingItem = true) }
            val songs: List<Song> = when (item) {
                is OnlineSong -> listOf(item.toSong())
                is OnlineAlbum -> repository.getAlbum(item.browseId).getOrNull()
                    ?.songs?.map { it.toSong(item.thumbnailUrl) }.orEmpty()
                is OnlinePlaylist -> repository.getPlaylist(item.id).getOrNull()
                    ?.songs?.map { it.toSong() }.orEmpty()
                is OnlineArtist -> repository.getArtist(item.id).getOrNull()
                    ?.sections?.flatMap { it.songs }?.distinctBy { it.videoId }
                    ?.map { it.toSong(item.thumbnailUrl) }.orEmpty()
            }
            _uiState.update { it.copy(isResolvingItem = false) }

            if (songs.isEmpty()) {
                _messages.trySend("تعذّر تحميل الأغاني")
            } else {
                onPlay(songs.first(), songs)
            }
        }
    }
}
