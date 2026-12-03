package com.music.noidea.presentation.screen.settings

import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import com.music.noidea.presentation.navigation.LocalBottomBarInset
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.noidea.R
import com.music.noidea.data.local.LyricsPreferences
import com.music.noidea.data.local.NotificationPreferences
import com.music.noidea.data.local.PlayerPreferences
import com.music.noidea.data.local.ThemePreferences
import com.music.noidea.data.repository.MusicRepository
import com.music.noidea.data.lyric.LyricRepository
import com.music.noidea.domain.model.Folder
import com.music.noidea.presentation.theme.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var showThemeDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var showFolderManagerDialog by remember { mutableStateOf(false) }
    var showLyricsFontSlider by remember { mutableStateOf(false) }
    var showPlaybackSpeedSlider by remember { mutableStateOf(false) }
    var showClearLyricsCacheDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Scaffold(
        topBar = {
            LargeTopAppBar(
                title = { 
                    Text(
                        text = stringResource(R.string.settings),
                        fontWeight = FontWeight.Black,
                        fontSize = 28.sp
                    ) 
                },
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                ),
                modifier = Modifier.background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.15f),
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .imePadding(),
            contentPadding = PaddingValues(bottom = LocalBottomBarInset.current + 16.dp)
        ) {
            // Appearance section (collapsible)
            item {
                CollapsibleSettingsSection(
                    title = stringResource(R.string.appearance),
                    icon = Icons.Rounded.Palette,
                    initiallyExpanded = true
                ) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.theme)) },
                        supportingContent = { Text(uiState.themeDisplayName) },
                        leadingContent = {
                            Icon(Icons.Rounded.DarkMode, contentDescription = null)
                        },
                        trailingContent = {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                        },
                        modifier = Modifier.clickable { showThemeDialog = true }
                    )
                }
            }

            // Lyrics section (collapsible)
            item {
                CollapsibleSettingsSection(
                    title = stringResource(R.string.lyrics_settings),
                    icon = Icons.Rounded.Lyrics,
                    initiallyExpanded = true
                ) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.lyrics_font_size)) },
                        supportingContent = { Text("%.1fx".format(uiState.lyricsFontSize)) },
                        leadingContent = {
                            Icon(Icons.Rounded.TextFields, contentDescription = null)
                        },
                        modifier = Modifier.clickable { showLyricsFontSlider = true }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.show_translation)) },
                        leadingContent = {
                            Icon(Icons.Rounded.Translate, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.showTranslation,
                                onCheckedChange = { viewModel.setShowTranslation(it) }
                            )
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.auto_scroll)) },
                        leadingContent = {
                            Icon(Icons.Rounded.List, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.autoScroll,
                                onCheckedChange = { viewModel.setAutoScroll(it) }
                            )
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.lyrics_display_style)) },
                        supportingContent = { 
                            Text(if (uiState.lyricsDisplayStyle == 0) 
                                stringResource(R.string.lyrics_centered) 
                            else 
                                stringResource(R.string.lyrics_left_aligned)) 
                        },
                        leadingContent = {
                            Icon(Icons.Rounded.FormatAlignCenter, contentDescription = null)
                        },
                        modifier = Modifier.clickable { 
                            viewModel.setLyricsDisplayStyle(if (uiState.lyricsDisplayStyle == 0) 1 else 0) 
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.enable_glow_effect)) },
                        supportingContent = { Text(stringResource(R.string.glow_effect_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.enableGlow,
                                onCheckedChange = { viewModel.setEnableGlow(it) }
                            )
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.enable_karaoke_effect)) },
                        supportingContent = { Text(stringResource(R.string.karaoke_effect_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.MusicNote, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.enableKaraoke,
                                onCheckedChange = { viewModel.setEnableKaraoke(it) }
                            )
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.enable_haptic_feedback)) },
                        supportingContent = { Text(stringResource(R.string.haptic_feedback_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.Vibration, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.enableHapticFeedback,
                                onCheckedChange = { viewModel.setEnableHapticFeedback(it) }
                            )
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.enable_blur_effect)) },
                        supportingContent = { Text(stringResource(R.string.blur_effect_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.BlurOn, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.enableBlur,
                                onCheckedChange = { viewModel.setEnableBlur(it) }
                            )
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.fullscreen_lyrics_button)) },
                        supportingContent = { Text(stringResource(R.string.fullscreen_lyrics_button_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.Fullscreen, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.enableFullScreenLyricsButton,
                                onCheckedChange = { viewModel.setEnableFullScreenLyricsButton(it) }
                            )
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.shader_effect)) },
                        supportingContent = { Text(stringResource(R.string.shader_effect_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.enableShaderEffect,
                                onCheckedChange = { viewModel.setEnableShaderEffect(it) }
                            )
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.balanced_lines)) },
                        supportingContent = { Text(stringResource(R.string.balanced_lines_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.FormatAlignCenter, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.enableBalancedLines,
                                onCheckedChange = { viewModel.setEnableBalancedLines(it) }
                            )
                        }
                    )
                }
            }
            
            // Car Bluetooth section (collapsible)
            item {
                CollapsibleSettingsSection(
                    title = stringResource(R.string.car_bluetooth),
                    icon = Icons.Rounded.DirectionsCar,
                    initiallyExpanded = false
                ) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.car_bluetooth_lyrics)) },
                        supportingContent = { Text(stringResource(R.string.car_bluetooth_lyrics_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.BluetoothAudio, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.enableCarBluetoothLyrics,
                                onCheckedChange = { viewModel.setEnableCarBluetoothLyrics(it) }
                            )
                        }
                    )
                }
            }

            // Playback section (collapsible)
            item {
                CollapsibleSettingsSection(
                    title = stringResource(R.string.playback_settings),
                    icon = Icons.Rounded.PlayCircle,
                    initiallyExpanded = false
                ) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.fade_in_out)) },
                        supportingContent = { Text(stringResource(R.string.fade_in_out_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.fadeInOut,
                                onCheckedChange = { viewModel.setFadeInOut(it) }
                            )
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.gapless_playback)) },
                        supportingContent = { Text(stringResource(R.string.gapless_playback_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.SkipNext, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.gaplessPlayback,
                                onCheckedChange = { viewModel.setGaplessPlayback(it) }
                            )
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.volume_normalization)) },
                        supportingContent = { Text(stringResource(R.string.volume_normalization_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.VolumeUp, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.volumeNormalization,
                                onCheckedChange = { viewModel.setVolumeNormalization(it) }
                            )
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.playback_speed)) },
                        supportingContent = { Text("%.1fx".format(uiState.playbackSpeed)) },
                        leadingContent = {
                            Icon(Icons.Rounded.Speed, contentDescription = null)
                        },
                        modifier = Modifier.clickable { showPlaybackSpeedSlider = true }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.skip_silence)) },
                        supportingContent = { Text(stringResource(R.string.skip_silence_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.FastForward, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.skipSilence,
                                onCheckedChange = { viewModel.setSkipSilence(it) }
                            )
                        }
                    )
                }
            }

            // Notification section (collapsible)
            item {
                CollapsibleSettingsSection(
                    title = stringResource(R.string.notification_settings),
                    icon = Icons.Rounded.Notifications,
                    initiallyExpanded = false
                ) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.show_notification)) },
                        leadingContent = {
                            Icon(Icons.Rounded.Notifications, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.showNotification,
                                onCheckedChange = { viewModel.setShowNotification(it) }
                            )
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.show_on_lock_screen)) },
                        supportingContent = { Text(stringResource(R.string.show_on_lock_screen_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.Lock, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.showOnLockScreen,
                                onCheckedChange = { viewModel.setShowOnLockScreen(it) }
                            )
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.floating_lyrics)) },
                        supportingContent = { Text(stringResource(R.string.floating_lyrics_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.Layers, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.floatingLyrics,
                                onCheckedChange = { viewModel.setFloatingLyrics(it) }
                            )
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.notification_lyrics)) },
                        supportingContent = { Text(stringResource(R.string.notification_lyrics_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.Lyrics, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.notificationLyrics,
                                onCheckedChange = { viewModel.setNotificationLyrics(it) }
                            )
                        }
                    )
                }
            }

            // Audio section (collapsible)
            item {
                CollapsibleSettingsSection(
                    title = stringResource(R.string.audio),
                    icon = Icons.Rounded.VolumeUp,
                    initiallyExpanded = false
                ) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.audio_focus)) },
                        supportingContent = { Text(stringResource(R.string.audio_focus_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.VolumeUp, contentDescription = null)
                        },
                        trailingContent = {
                            Switch(
                                checked = uiState.handleAudioFocus,
                                onCheckedChange = { viewModel.setAudioFocusHandling(it) }
                            )
                        }
                    )
                }
            }

            // Library section (collapsible)
            item {
                CollapsibleSettingsSection(
                    title = stringResource(R.string.library),
                    icon = Icons.Rounded.LibraryMusic,
                    initiallyExpanded = true
                ) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.scan_music_library)) },
                        supportingContent = { 
                            if (uiState.isScanning) {
                                Text(stringResource(R.string.scanning))
                            } else {
                                Text(stringResource(R.string.scan_music_library_description))
                            }
                        },
                        leadingContent = {
                            if (uiState.isScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = null)
                            }
                        },
                        modifier = Modifier.clickable(enabled = !uiState.isScanning) {
                            viewModel.scanMusicLibrary()
                            Toast.makeText(context, context.getString(R.string.scanning_started), Toast.LENGTH_SHORT).show()
                        }
                    )
                    
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.manage_folders)) },
                        supportingContent = { Text(stringResource(R.string.manage_folders_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.Folder, contentDescription = null)
                        },
                        trailingContent = {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                        },
                        modifier = Modifier.clickable { showFolderManagerDialog = true }
                    )
                }
            }

            // Storage section (collapsible)
            item {
                CollapsibleSettingsSection(
                    title = stringResource(R.string.storage_settings),
                    icon = Icons.Rounded.Storage,
                    initiallyExpanded = false
                ) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.clear_lyrics_cache)) },
                        supportingContent = { Text(stringResource(R.string.clear_cache_description)) },
                        leadingContent = {
                            Icon(Icons.Rounded.Delete, contentDescription = null)
                        },
                        modifier = Modifier.clickable { showClearLyricsCacheDialog = true }
                    )
                }
            }

            // Data section (collapsible)
            item {
                CollapsibleSettingsSection(
                    title = stringResource(R.string.data),
                    icon = Icons.Rounded.DataObject,
                    initiallyExpanded = false
                ) {
                    ListItem(
                        headlineContent = { Text(stringResource(R.string.clear_recent_history)) },
                        leadingContent = {
                            Icon(Icons.Rounded.History, contentDescription = null)
                        },
                        modifier = Modifier.clickable { showClearHistoryDialog = true }
                    )
                }
            }

            // Bottom padding
            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Theme selection dialog
    if (showThemeDialog) {
        AlertDialog(
            onDismissRequest = { showThemeDialog = false },
            title = { Text(stringResource(R.string.choose_theme)) },
            text = {
                Column(modifier = Modifier.selectableGroup()) {
                    ThemeOption.entries.forEach { theme ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = uiState.theme == theme,
                                    onClick = {
                                        viewModel.setTheme(theme)
                                        showThemeDialog = false
                                    },
                                    role = Role.RadioButton
                                )
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            RadioButton(
                                selected = uiState.theme == theme,
                                onClick = null
                            )
                            Text(theme.displayName)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThemeDialog = false }) {
                    Text(stringResource(R.string.done))
                }
            }
        )
    }

    // Lyrics font size slider dialog
    if (showLyricsFontSlider) {
        var sliderValue by remember { mutableFloatStateOf(uiState.lyricsFontSize) }
        AlertDialog(
            onDismissRequest = { showLyricsFontSlider = false },
            title = { Text(stringResource(R.string.lyrics_font_size)) },
            text = {
                Column {
                    Slider(
                        value = sliderValue,
                        onValueChange = { sliderValue = it },
                        valueRange = 0.8f..1.5f,
                        steps = 7
                    )
                    Text(
                        text = "%.1fx".format(sliderValue),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setLyricsFontSize(sliderValue)
                    showLyricsFontSlider = false
                }) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLyricsFontSlider = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // Playback speed slider dialog
    if (showPlaybackSpeedSlider) {
        var sliderValue by remember { mutableFloatStateOf(uiState.playbackSpeed) }
        AlertDialog(
            onDismissRequest = { showPlaybackSpeedSlider = false },
            title = { Text(stringResource(R.string.playback_speed)) },
            text = {
                Column {
                    Slider(
                        value = sliderValue,
                        onValueChange = { sliderValue = it },
                        valueRange = 0.5f..2.0f,
                        steps = 15
                    )
                    Text(
                        text = "%.1fx".format(sliderValue),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setPlaybackSpeed(sliderValue)
                    showPlaybackSpeedSlider = false
                }) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPlaybackSpeedSlider = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // Clear history confirmation dialog
    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            title = { Text(stringResource(R.string.clear_recent_history)) },
            text = { Text(stringResource(R.string.clear_recent_history_confirmation)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearRecentHistory()
                        showClearHistoryDialog = false
                        Toast.makeText(context, context.getString(R.string.history_cleared), Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text(stringResource(R.string.clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // Clear lyrics cache confirmation dialog
    if (showClearLyricsCacheDialog) {
        AlertDialog(
            onDismissRequest = { showClearLyricsCacheDialog = false },
            title = { Text(stringResource(R.string.clear_lyrics_cache)) },
            text = { Text(stringResource(R.string.clear_cache_description)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearLyricsCache()
                        showClearLyricsCacheDialog = false
                        Toast.makeText(context, context.getString(R.string.lyrics_cache_cleared), Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text(stringResource(R.string.clear))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearLyricsCacheDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    // Folder manager dialog
    if (showFolderManagerDialog) {
        FolderManagerDialog(
            folders = uiState.folders,
            excludedFolders = uiState.excludedFolders,
            onToggleFolder = { folderPath, exclude ->
                if (exclude) {
                    viewModel.excludeFolder(folderPath)
                } else {
                    viewModel.includeFolder(folderPath)
                }
            },
            onDismiss = { showFolderManagerDialog = false }
        )
    }
}

/**
 * Collapsible settings section component with enhanced design
 */
@Composable
private fun CollapsibleSettingsSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    initiallyExpanded: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    var isExpanded by remember { mutableStateOf(initiallyExpanded) }
    
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        // Header - clickable to toggle expansion
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { isExpanded = !isExpanded },
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.large
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Icon container with gradient
                Surface(
                    modifier = Modifier.size(44.dp),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                
                AnimatedVisibility(
                    visible = isExpanded,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ExpandLess,
                        contentDescription = stringResource(R.string.collapse),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                AnimatedVisibility(
                    visible = !isExpanded,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.expand),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
        
        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, start = 8.dp, end = 8.dp),
                content = content
            )
        }
    }
}

@Composable
private fun FolderManagerDialog(
    folders: List<Folder>,
    excludedFolders: Set<String>,
    onToggleFolder: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.manage_folders)) },
        text = {
            if (folders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.no_folders_found),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                ) {
                    Text(
                        text = stringResource(R.string.folder_manager_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(folders) { folder ->
                            val isExcluded = excludedFolders.contains(folder.path)
                            ListItem(
                                headlineContent = { 
                                    Text(
                                        text = folder.name,
                                        maxLines = 1
                                    ) 
                                },
                                supportingContent = { 
                                    Text("${folder.numberOfSongs} ${stringResource(R.string.songs)}") 
                                },
                                leadingContent = {
                                    Icon(
                                        imageVector = if (isExcluded) Icons.Default.FolderOff else Icons.Default.Folder,
                                        contentDescription = null,
                                        tint = if (isExcluded) 
                                            MaterialTheme.colorScheme.error 
                                        else 
                                            MaterialTheme.colorScheme.primary
                                    )
                                },
                                trailingContent = {
                                    Switch(
                                        checked = !isExcluded,
                                        onCheckedChange = { enabled ->
                                            onToggleFolder(folder.path, !enabled)
                                        }
                                    )
                                },
                                colors = ListItemDefaults.colors(
                                    containerColor = if (isExcluded) 
                                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f) 
                                    else 
                                        MaterialTheme.colorScheme.surface
                                )
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.done))
            }
        }
    )
}

enum class ThemeOption(val displayName: String) {
    SYSTEM("النظام"),
    LIGHT("فاتح"),
    DARK("داكن")
}

data class SettingsUiState(
    // Appearance
    val theme: ThemeOption = ThemeOption.SYSTEM,
    val themeDisplayName: String = ThemeOption.SYSTEM.displayName,
    // Lyrics
    val lyricsFontSize: Float = 1.0f,
    val showTranslation: Boolean = true,
    val autoScroll: Boolean = true,
    val lyricsDisplayStyle: Int = 0,
    val enableGlow: Boolean = true,
    val enableKaraoke: Boolean = true,
    val enableHapticFeedback: Boolean = true,
    val enableBlur: Boolean = false,
    val enableFullScreenLyricsButton: Boolean = true,
    val enableShaderEffect: Boolean = false,
    val enableBalancedLines: Boolean = false,
    val enableCarBluetoothLyrics: Boolean = false,
    // Playback
    val fadeInOut: Boolean = false,
    val gaplessPlayback: Boolean = true,
    val volumeNormalization: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val skipSilence: Boolean = false,
    // Notification
    val showNotification: Boolean = true,
    val showOnLockScreen: Boolean = true,
    val floatingLyrics: Boolean = false,
    val notificationLyrics: Boolean = false,
    // Audio focus
    val handleAudioFocus: Boolean = true,
    // Library
    val isScanning: Boolean = false,
    val folders: List<Folder> = emptyList(),
    val excludedFolders: Set<String> = emptySet()
) {
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val repository: MusicRepository,
    private val lyricsPreferences: LyricsPreferences,
    private val playerPreferences: PlayerPreferences,
    private val notificationPreferences: NotificationPreferences,
    private val lyricRepository: LyricRepository,
    private val themePreferences: ThemePreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        loadFolders()
        loadExcludedFolders()
        loadLyricsSettings()
        loadPlaybackSettings()
        loadNotificationSettings()
        loadThemeSettings()
    }

    private fun loadFolders() {
        viewModelScope.launch {
            val folders = repository.getFolders()
            _uiState.value = _uiState.value.copy(folders = folders)
        }
    }

    private fun loadExcludedFolders() {
        viewModelScope.launch {
            repository.getExcludedFolders().collect { excluded ->
                _uiState.value = _uiState.value.copy(excludedFolders = excluded)
            }
        }
    }

    private fun loadThemeSettings() {
        viewModelScope.launch {
            themePreferences.themeMode.collect { mode ->
                val themeOption = when (mode) {
                    ThemeMode.LIGHT -> ThemeOption.LIGHT
                    ThemeMode.DARK -> ThemeOption.DARK
                    ThemeMode.SYSTEM -> ThemeOption.SYSTEM
                }
                _uiState.value = _uiState.value.copy(
                    theme = themeOption,
                    themeDisplayName = themeOption.displayName
                )
            }
        }
    }

    private fun loadLyricsSettings() {
        viewModelScope.launch {
            lyricsPreferences.lyricsFontSize.collect { size ->
                _uiState.value = _uiState.value.copy(lyricsFontSize = size)
            }
        }
        viewModelScope.launch {
            lyricsPreferences.showTranslation.collect { show ->
                _uiState.value = _uiState.value.copy(showTranslation = show)
            }
        }
        viewModelScope.launch {
            lyricsPreferences.autoScroll.collect { auto ->
                _uiState.value = _uiState.value.copy(autoScroll = auto)
            }
        }
        viewModelScope.launch {
            lyricsPreferences.lyricsDisplayStyle.collect { style ->
                _uiState.value = _uiState.value.copy(lyricsDisplayStyle = style)
            }
        }
        viewModelScope.launch {
            lyricsPreferences.enableGlow.collect { enabled ->
                _uiState.value = _uiState.value.copy(enableGlow = enabled)
            }
        }
        viewModelScope.launch {
            lyricsPreferences.enableKaraoke.collect { enabled ->
                _uiState.value = _uiState.value.copy(enableKaraoke = enabled)
            }
        }
        // Haptic feedback setting is stored in player preferences
        viewModelScope.launch {
            playerPreferences.enableHapticFeedback.collect { enabled ->
                _uiState.value = _uiState.value.copy(enableHapticFeedback = enabled)
            }
        }
        // Blur effect setting is stored in lyrics preferences
        viewModelScope.launch {
            lyricsPreferences.enableBlur.collect { enabled ->
                _uiState.value = _uiState.value.copy(enableBlur = enabled)
            }
        }
        // Full screen lyrics button setting
        viewModelScope.launch {
            lyricsPreferences.enableFullScreenLyrics.collect { enabled ->
                _uiState.value = _uiState.value.copy(enableFullScreenLyricsButton = enabled)
            }
        }
        // Shader effect setting is stored in player preferences
        viewModelScope.launch {
            playerPreferences.enableShaderEffect.collect { enabled ->
                _uiState.value = _uiState.value.copy(enableShaderEffect = enabled)
            }
        }
        // Balanced lines setting is stored in lyrics preferences
        viewModelScope.launch {
            lyricsPreferences.enableBalancedLines.collect { enabled ->
                _uiState.value = _uiState.value.copy(enableBalancedLines = enabled)
            }
        }
        // Car Bluetooth lyrics setting is stored in player preferences
        viewModelScope.launch {
            playerPreferences.enableCarBluetoothLyrics.collect { enabled ->
                _uiState.value = _uiState.value.copy(enableCarBluetoothLyrics = enabled)
            }
        }
    }

    private fun loadPlaybackSettings() {
        viewModelScope.launch {
            playerPreferences.fadeInOut.collect { enabled ->
                _uiState.value = _uiState.value.copy(fadeInOut = enabled)
            }
        }
        viewModelScope.launch {
            playerPreferences.gaplessPlayback.collect { enabled ->
                _uiState.value = _uiState.value.copy(gaplessPlayback = enabled)
            }
        }
        viewModelScope.launch {
            playerPreferences.volumeNormalization.collect { enabled ->
                _uiState.value = _uiState.value.copy(volumeNormalization = enabled)
            }
        }
        viewModelScope.launch {
            playerPreferences.playbackSpeed.collect { speed ->
                _uiState.value = _uiState.value.copy(playbackSpeed = speed)
            }
        }
        viewModelScope.launch {
            playerPreferences.skipSilence.collect { enabled ->
                _uiState.value = _uiState.value.copy(skipSilence = enabled)
            }
        }
    }

    private fun loadNotificationSettings() {
        viewModelScope.launch {
            notificationPreferences.showNotification.collect { show ->
                _uiState.value = _uiState.value.copy(showNotification = show)
            }
        }
        viewModelScope.launch {
            notificationPreferences.showOnLockScreen.collect { show ->
                _uiState.value = _uiState.value.copy(showOnLockScreen = show)
            }
        }
        viewModelScope.launch {
            notificationPreferences.floatingLyrics.collect { enabled ->
                _uiState.value = _uiState.value.copy(floatingLyrics = enabled)
            }
        }
        viewModelScope.launch {
            notificationPreferences.notificationLyrics.collect { enabled ->
                _uiState.value = _uiState.value.copy(notificationLyrics = enabled)
            }
        }
    }

    // Theme
    fun setTheme(theme: ThemeOption) {
        viewModelScope.launch {
            val mode = when (theme) {
                ThemeOption.LIGHT -> ThemeMode.LIGHT
                ThemeOption.DARK -> ThemeMode.DARK
                ThemeOption.SYSTEM -> ThemeMode.SYSTEM
            }
            themePreferences.setThemeMode(mode)
        }
    }

    // Lyrics settings
    fun setLyricsFontSize(size: Float) {
        viewModelScope.launch {
            lyricsPreferences.setLyricsFontSize(size)
        }
    }

    fun setShowTranslation(show: Boolean) {
        viewModelScope.launch {
            lyricsPreferences.setShowTranslation(show)
        }
    }

    fun setAutoScroll(enabled: Boolean) {
        viewModelScope.launch {
            lyricsPreferences.setAutoScroll(enabled)
        }
    }

    fun setLyricsDisplayStyle(style: Int) {
        viewModelScope.launch {
            lyricsPreferences.setLyricsDisplayStyle(style)
        }
    }

    fun setEnableGlow(enabled: Boolean) {
        viewModelScope.launch {
            lyricsPreferences.setEnableGlow(enabled)
        }
    }

    fun setEnableKaraoke(enabled: Boolean) {
        viewModelScope.launch {
            lyricsPreferences.setEnableKaraoke(enabled)
        }
    }

    fun setEnableHapticFeedback(enabled: Boolean) {
        viewModelScope.launch {
            playerPreferences.setEnableHapticFeedback(enabled)
        }
    }

    fun setEnableBlur(enabled: Boolean) {
        viewModelScope.launch {
            lyricsPreferences.setEnableBlur(enabled)
        }
    }

    fun setEnableFullScreenLyricsButton(enabled: Boolean) {
        viewModelScope.launch {
            lyricsPreferences.setEnableFullScreenLyrics(enabled)
        }
    }
    
    fun setEnableShaderEffect(enabled: Boolean) {
        viewModelScope.launch {
            playerPreferences.setEnableShaderEffect(enabled)
        }
    }
    
    fun setEnableBalancedLines(enabled: Boolean) {
        viewModelScope.launch {
            lyricsPreferences.setEnableBalancedLines(enabled)
        }
    }
    
    fun setEnableCarBluetoothLyrics(enabled: Boolean) {
        viewModelScope.launch {
            playerPreferences.setEnableCarBluetoothLyrics(enabled)
        }
    }

    fun clearLyricsCache() {
        viewModelScope.launch {
            lyricRepository.clearAllCache()
        }
    }

    // Playback settings
    fun setFadeInOut(enabled: Boolean) {
        viewModelScope.launch {
            playerPreferences.setFadeInOut(enabled)
        }
    }

    fun setGaplessPlayback(enabled: Boolean) {
        viewModelScope.launch {
            playerPreferences.setGaplessPlayback(enabled)
        }
    }

    fun setVolumeNormalization(enabled: Boolean) {
        viewModelScope.launch {
            playerPreferences.setVolumeNormalization(enabled)
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        viewModelScope.launch {
            playerPreferences.setPlaybackSpeed(speed)
        }
    }

    fun setSkipSilence(enabled: Boolean) {
        viewModelScope.launch {
            playerPreferences.setSkipSilence(enabled)
        }
    }

    // Notification settings
    fun setShowNotification(show: Boolean) {
        viewModelScope.launch {
            notificationPreferences.setShowNotification(show)
        }
    }

    fun setShowOnLockScreen(show: Boolean) {
        viewModelScope.launch {
            notificationPreferences.setShowOnLockScreen(show)
        }
    }

    fun setFloatingLyrics(enabled: Boolean) {
        viewModelScope.launch {
            notificationPreferences.setFloatingLyrics(enabled)
        }
    }

    fun setNotificationLyrics(enabled: Boolean) {
        viewModelScope.launch {
            notificationPreferences.setNotificationLyrics(enabled)
        }
    }

    // Audio focus
    fun setAudioFocusHandling(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(handleAudioFocus = enabled)
    }

    // Library
    fun scanMusicLibrary() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isScanning = true)
            repository.scanMusicLibrary()
            val folders = repository.getFolders()
            _uiState.value = _uiState.value.copy(
                isScanning = false,
                folders = folders
            )
        }
    }

    fun excludeFolder(folderPath: String) {
        viewModelScope.launch {
            repository.excludeFolder(folderPath)
        }
    }

    fun includeFolder(folderPath: String) {
        viewModelScope.launch {
            repository.includeFolder(folderPath)
        }
    }

    fun clearRecentHistory() {
        viewModelScope.launch {
            repository.clearRecentSongs()
        }
    }
}
