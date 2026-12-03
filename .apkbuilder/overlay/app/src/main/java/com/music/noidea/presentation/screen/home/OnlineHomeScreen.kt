package com.music.noidea.presentation.screen.home

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.music.noidea.data.online.asHighResThumbnail
import com.music.noidea.domain.model.OnlineAlbum
import com.music.noidea.domain.model.OnlineArtist
import com.music.noidea.domain.model.OnlineItem
import com.music.noidea.domain.model.OnlinePlaylist
import com.music.noidea.domain.model.OnlineSection
import com.music.noidea.domain.model.OnlineSong
import com.music.noidea.presentation.navigation.LocalBottomBarInset
import com.music.noidea.presentation.theme.DateSubtitleStyle
import com.music.noidea.presentation.theme.GreetingTextStyle
import com.music.noidea.presentation.theme.SectionHeaderStyle
import kotlinx.coroutines.flow.Flow

/**
 * "Home" tab: YouTube Music content in an Apple Music "Listen Now" layout
 * (big greeting, search field, quick-pick rows, then horizontal carousels).
 */
@Composable
fun OnlineHomeScreen(
    uiState: OnlineHomeUiState,
    messages: Flow<String>,
    onQueryChange: (String) -> Unit,
    onSongClick: (OnlineSong, List<OnlineSong>) -> Unit,
    onItemClick: (OnlineItem) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(messages) {
        messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    val greeting = remember { getGreeting() }
    val date = remember { getCurrentDate() }
    val isSearchMode = uiState.query.isNotBlank()
    val quickPicksIndex = remember(uiState.sections) {
        uiState.sections.indexOfFirst { section -> section.songs.size >= 3 }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = LocalBottomBarInset.current + 24.dp)
        ) {
            item {
                OnlineHeader(
                    greeting = greeting,
                    date = date,
                    query = uiState.query,
                    onQueryChange = onQueryChange
                )
            }

            if (isSearchMode) {
                // ---------- Search results ----------
                if (uiState.isSearching) {
                    item { CenteredProgress() }
                } else if (uiState.searchResults.isEmpty()) {
                    item { CenteredMessage("لا توجد نتائج") }
                } else {
                    items(uiState.searchResults) { song ->
                        OnlineSongRow(
                            song = song,
                            onClick = { onSongClick(song, uiState.searchResults) }
                        )
                    }
                }
            } else if (uiState.isLoading) {
                item { CenteredProgress() }
            } else if (uiState.hasError) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = "تعذّر تحميل المحتوى. تأكد من الاتصال بالإنترنت.",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilledTonalButton(onClick = onRetry) { Text("إعادة المحاولة") }
                    }
                }
            } else {
                // ---------- YouTube Music home feed ----------
                uiState.sections.forEachIndexed { index, section ->
                    item(key = "header_$index") {
                        OnlineSectionHeader(
                            title = section.title,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                    item(key = "content_$index") {
                        when {
                            index == quickPicksIndex -> QuickPicksList(
                                songs = section.songs.take(6),
                                onSongClick = { song -> onSongClick(song, section.songs) }
                            )
                            section.items.all { it is OnlineArtist } -> ArtistsRow(
                                artists = section.items.filterIsInstance<OnlineArtist>(),
                                onArtistClick = onItemClick
                            )
                            else -> Carousel(
                                section = section,
                                onSongClick = onSongClick,
                                onItemClick = onItemClick
                            )
                        }
                    }
                    item(key = "space_$index") { Spacer(modifier = Modifier.height(20.dp)) }
                }

                if (uiState.continuation != null) {
                    item(key = "more") {
                        LaunchedEffect(uiState.continuation) { onLoadMore() }
                        CenteredProgress()
                    }
                }
            }
        }

        if (uiState.isResolvingItem) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
            )
        }
    }
}

// ============================ Header ============================

@Composable
private fun OnlineHeader(
    greeting: String,
    date: String,
    query: String,
    onQueryChange: (String) -> Unit
) {
    val focusManager = LocalFocusManager.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        MaterialTheme.colorScheme.surface
                    )
                )
            )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Spacer(modifier = Modifier.height(32.dp))
            Text(
                text = greeting,
                style = GreetingTextStyle,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight(700)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = date,
                style = DateSubtitleStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(20.dp))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text(
                                text = "ابحث في YouTube Music",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                fontWeight = FontWeight(510)
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryChange("") },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun OnlineSectionHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = SectionHeaderStyle,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight(700),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth()
    )
}

// ============================ Quick picks (rows) ============================

@Composable
private fun QuickPicksList(songs: List<OnlineSong>, onSongClick: (OnlineSong) -> Unit) {
    Column {
        songs.forEach { song ->
            OnlineSongRow(song = song, onClick = { onSongClick(song) })
        }
    }
}

@Composable
private fun OnlineSongRow(song: OnlineSong, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Artwork(
            url = song.thumbnailUrl,
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(8.dp))
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight(600),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = song.artistNames,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        song.durationSeconds?.takeIf { it > 0 }?.let { seconds ->
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = String.format("%d:%02d", seconds / 60, seconds % 60),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ============================ Carousels ============================

@Composable
private fun Carousel(
    section: OnlineSection,
    onSongClick: (OnlineSong, List<OnlineSong>) -> Unit,
    onItemClick: (OnlineItem) -> Unit
) {
    val songsInSection = section.songs
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(section.items) { item ->
            OnlineCard(
                item = item,
                onClick = {
                    if (item is OnlineSong) onSongClick(item, songsInSection) else onItemClick(item)
                }
            )
        }
    }
}

@Composable
private fun OnlineCard(item: OnlineItem, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .width(160.dp)
            .clickable(onClick = onClick)
    ) {
        Artwork(
            url = item.thumbnailUrl,
            modifier = Modifier
                .size(160.dp)
                .clip(RoundedCornerShape(14.dp))
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight(600),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurface
        )
        val subtitle = when (item) {
            is OnlineSong -> item.artistNames
            is OnlineAlbum -> item.artistNames
            is OnlinePlaylist -> item.author.orEmpty()
            is OnlineArtist -> ""
        }
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ArtistsRow(artists: List<OnlineArtist>, onArtistClick: (OnlineItem) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(artists) { artist ->
            Column(
                modifier = Modifier
                    .width(96.dp)
                    .clickable { onArtistClick(artist) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Artwork(
                    url = artist.thumbnailUrl,
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape),
                    placeholderIsPerson = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = artist.name,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight(510),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

// ============================ Shared bits ============================

@Composable
private fun Artwork(
    url: String?,
    modifier: Modifier = Modifier,
    placeholderIsPerson: Boolean = false
) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (placeholderIsPerson) Icons.Rounded.Person else Icons.Rounded.MusicNote,
            contentDescription = null,
            modifier = Modifier.size(32.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
        )
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(url.asHighResThumbnail())
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }
    }
}

@Composable
private fun CenteredProgress() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun CenteredMessage(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
