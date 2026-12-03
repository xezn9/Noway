package com.music.noidea.service

import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import com.music.noidea.crash.CrashLogger
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import com.music.noidea.domain.model.PlayerState
import com.music.noidea.domain.model.RepeatMode
import com.music.noidea.domain.model.Song
import com.music.noidea.data.online.OnlineMusicRepository
import com.music.noidea.data.repository.MusicRepository
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "MusicService"

@AndroidEntryPoint
class MusicService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var mediaSession: MediaSession? = null

    @Inject
    lateinit var musicPlayer: MusicPlayer

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        try {
            mediaSession = MediaSession.Builder(this, musicPlayer.player)
                .setCallback(object : MediaSession.Callback {
                    override fun onConnect(
                        session: MediaSession,
                        controller: MediaSession.ControllerInfo
                    ): MediaSession.ConnectionResult {
                        val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                            .buildUpon()
                            .add(SessionCommand(ACTION_SHUFFLE, android.os.Bundle()))
                            .add(SessionCommand(ACTION_REPEAT, android.os.Bundle()))
                            .build()
                        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                            .setAvailableSessionCommands(sessionCommands)
                            .build()
                    }

                    override fun onCustomCommand(
                        session: MediaSession,
                        controller: MediaSession.ControllerInfo,
                        customCommand: androidx.media3.session.SessionCommand,
                        args: android.os.Bundle
                    ): com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.SessionResult> {
                        when (customCommand.customAction) {
                            ACTION_SHUFFLE -> musicPlayer.toggleShuffle()
                            ACTION_REPEAT -> musicPlayer.cycleRepeatMode()
                        }
                        return com.google.common.util.concurrent.Futures.immediateFuture(
                            androidx.media3.session.SessionResult(androidx.media3.session.SessionResult.RESULT_SUCCESS)
                        )
                    }
                })
                .build()

            musicPlayer.start()
            Log.d(TAG, "MusicService created successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing MusicService", e)
            CrashLogger.logError(TAG, "Error initializing MusicService", e)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        Log.d(TAG, "MusicService destroying")
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        musicPlayer.release()
        super.onDestroy()
    }

    companion object {
        const val ACTION_SHUFFLE = "com.music.noidea.action.SHUFFLE"
        const val ACTION_REPEAT = "com.music.noidea.action.REPEAT"
    }
}

/**
 * Singleton class that manages music playback using ExoPlayer
 */
@OptIn(UnstableApi::class)
@Singleton
class MusicPlayer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notificationManager: MusicNotificationManager,
    private val musicRepository: MusicRepository,
    private val onlineMusicRepository: OnlineMusicRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    companion object {
        private const val TAG = "MusicPlayer"
        private const val POSITION_UPDATE_INTERVAL = 500L
        private const val MAX_RETRY_COUNT = 3
        private const val RETRY_DELAY_MS = 1000L
    }

    // State flows
    private val _playerState = MutableStateFlow(PlayerState())
    val playerState: StateFlow<PlayerState> = _playerState.asStateFlow()

    private val _queue = MutableStateFlow<List<Song>>(emptyList())
    val queue: StateFlow<List<Song>> = _queue.asStateFlow()

    private val _currentSong = MutableStateFlow<Song?>(null)
    val currentSong: StateFlow<Song?> = _currentSong.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _repeatMode = MutableStateFlow(RepeatMode.OFF)
    val repeatMode: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    private val _isShuffleEnabled = MutableStateFlow(false)
    val isShuffleEnabled: StateFlow<Boolean> = _isShuffleEnabled.asStateFlow()

    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _playbackError = MutableStateFlow<String?>(null)
    val playbackError: StateFlow<String?> = _playbackError.asStateFlow()

    // Player instance
    private var _player: ExoPlayer? = null
    private var currentIndex = 0
    private var retryCount = 0
    private var positionUpdateJob: kotlinx.coroutines.Job? = null

    // Online (YouTube Music) playback
    private var onlineRequestId = 0
    @Volatile private var streamUserAgent: String? = null
    /** Which YouTube client identity produced the stream that is currently loaded. */
    @Volatile private var currentStreamClient: String? = null
    /** The online stream currently loaded (codec / bitrate shown on the song info screen). */
    @Volatile var currentOnlineStream: com.music.noidea.domain.model.OnlineStream? = null
        private set
    /** Clients whose stream already failed during playback of [failedClientsVideoId]; skipped on retry. */
    private val failedClients: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    @Volatile private var failedClientsVideoId: String? = null

    /** Local files play as before; http(s) streams get the User-Agent their client requires. */
    private val dataSourceFactory by lazy {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(null)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
        ResolvingDataSource.Factory(
            DefaultDataSource.Factory(context, http),
            ResolvingDataSource.Resolver { dataSpec ->
                val ua = streamUserAgent
                if (ua != null && dataSpec.uri.scheme?.startsWith("http") == true) {
                    // The explicit open-ended Range matches what OnlineMusicRepository.getStream
                    // probes with. ExoPlayer replaces it with its own Range for later positions.
                    dataSpec.withAdditionalHeaders(
                        mapOf("User-Agent" to ua, "Range" to "bytes=0-")
                    )
                } else {
                    dataSpec
                }
            }
        )
    }

    val player: ExoPlayer
        get() = _player ?: createPlayer()

    private fun createPlayer(): ExoPlayer {
        return ExoPlayer.Builder(
            context,
            DefaultMediaSourceFactory(context).setDataSourceFactory(dataSourceFactory)
        )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setUseLazyPreparation(true)
            .build()
            .also { exoPlayer ->
                // Audio app: if an online fallback is a muxed video file, only play its audio.
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                    .build()
                _player = exoPlayer
                setupPlayer(exoPlayer)
                Log.d(TAG, "ExoPlayer created successfully")
            }
    }

    private fun setupPlayer(exoPlayer: ExoPlayer) {
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _isPlaying.value = isPlaying
                updatePlayerState()
                
                if (isPlaying) {
                    startPositionUpdates()
                } else {
                    stopPositionUpdates()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_ENDED -> onSongEnded()
                    Player.STATE_READY -> {
                        retryCount = 0
                        _playbackError.value = null
                    }
                    Player.STATE_IDLE -> {
                        // Player is idle, may have encountered error
                    }
                }
                updatePlayerState()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                updateCurrentSong()
                updatePlayerState()
                _playbackError.value = null
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TAG, "Playback error: ${error.message}", error)
                val failedClient = if (_currentSong.value?.isOnline == true) currentStreamClient else null
                if (failedClient != null) {
                    // Don't get the same refused stream again on the retry: use another client.
                    failedClients.add(failedClient)
                    onlineMusicRepository.reportStreamFailure(failedClient)
                }
                CrashLogger.logError(
                    TAG,
                    "Playback error ${error.errorCodeName} | song=${_currentSong.value?.title} | path=${_currentSong.value?.path} | client=$failedClient",
                    error
                )
                handlePlaybackError(error)
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (!playWhenReady && reason != Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
                    val why = when (reason) {
                        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "AUDIO_FOCUS_LOSS (another app took audio focus)"
                        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "AUDIO_BECOMING_NOISY (headphones/bluetooth disconnected)"
                        Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> "REMOTE (notification / bluetooth / other controller)"
                        Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM -> "END_OF_MEDIA_ITEM"
                        else -> "reason=$reason"
                    }
                    val msg = "Playback paused by system: $why | pos=${player.currentPosition} / dur=${player.duration} | song=${_currentSong.value?.title}"
                    Log.w(TAG, msg)
                    CrashLogger.logError(TAG, msg, IllegalStateException(msg))
                }
            }

            override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
                if (playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                    val msg = "Playback suppressed: reason=$playbackSuppressionReason (3 = unsuitable audio output, 1 = transient audio focus loss) | pos=${player.currentPosition}"
                    Log.w(TAG, msg)
                    CrashLogger.logError(TAG, msg, IllegalStateException(msg))
                }
            }

            override fun onAudioAttributesChanged(audioAttributes: AudioAttributes) {
                // Handle audio attribute changes
                Log.d(TAG, "Audio attributes changed")
            }
        })
    }

    private fun handlePlaybackError(error: PlaybackException) {
        val errorMessage = when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "الملف غير موجود"
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "فشل الاتصال بالشبكة"
            PlaybackException.ERROR_CODE_DECODING_FAILED -> "فشل فك الترميز"
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED -> "فشل تهيئة المسار الصوتي"
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED -> "فشل كتابة الصوت"
            PlaybackException.ERROR_CODE_TIMEOUT -> "انتهت مهلة التشغيل"
            PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> "انتهت مهلة البث المباشر"
            else -> "خطأ في التشغيل: ${error.errorCodeName}"
        }
        
        _playbackError.value = errorMessage
        
        // Retry logic
        if (retryCount < MAX_RETRY_COUNT) {
            retryCount++
            Log.d(TAG, "Retrying playback ($retryCount/$MAX_RETRY_COUNT)")
            scope.launch {
                delay(RETRY_DELAY_MS)
                retryPlayback()
            }
        } else {
            Log.e(TAG, "Max retry count reached, skipping to next song")
            retryCount = 0
            playNext()
        }
    }

    private fun retryPlayback() {
        try {
            val song = _currentSong.value
            if (song?.isOnline == true) {
                // Stream URLs expire: resolve a fresh one and continue from where we were.
                playOnline(song, player.currentPosition.coerceAtLeast(0L), isRetry = true)
            } else {
                player.prepare()
                player.playWhenReady = true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Retry failed", e)
            CrashLogger.logError(TAG, "Retry failed", e)
        }
    }

    fun start() {
        Log.d(TAG, "MusicPlayer started")
        // Initialize player lazily when needed
    }

    fun playSong(song: Song, songList: List<Song> = emptyList()) {
        Log.d(TAG, "Playing song: ${song.title}")
        
        val songs = if (songList.isEmpty()) listOf(song) else songList
        _queue.value = songs
        currentIndex = songs.indexOf(song).takeIf { it >= 0 } ?: 0

        _currentSong.value = song
        _playbackError.value = null
        retryCount = 0
        
        playAtIndex(currentIndex)
    }

    private fun playAtIndex(index: Int) {
        val songs = _queue.value
        if (index !in songs.indices) {
            Log.w(TAG, "Invalid index: $index, queue size: ${songs.size}")
            return
        }

        currentIndex = index
        val song = songs[index]
        _currentSong.value = song

        if (song.isOnline) {
            playOnline(song, 0L)
            return
        }

        try {
            val mediaItem = MediaItem.Builder()
                .setUri(song.path)
                .setMediaId(song.id.toString())
                .setMediaMetadata(
                    androidx.media3.common.MediaMetadata.Builder()
                        .setTitle(song.title)
                        .setArtist(song.artist)
                        .setAlbumTitle(song.album)
                        .build()
                )
                .build()

            player.setMediaItem(mediaItem)
            player.prepare()
            player.playWhenReady = true

            notificationManager.updateNotification(song, true)
            Log.d(TAG, "Started playing: ${song.title}")
        } catch (e: Exception) {
            Log.e(TAG, "Error playing song: ${song.title}", e)
            CrashLogger.logError(TAG, "Error playing song: ${song.title} | path=${song.path}", e)
            _playbackError.value = "تعذّر تشغيل هذه الأغنية"
        }
    }

    private fun playOnline(song: Song, startPositionMs: Long, isRetry: Boolean = false) {
        val videoId = song.videoId ?: return
        val requestId = ++onlineRequestId
        if (!isRetry || failedClientsVideoId != videoId) {
            failedClients.clear()
            failedClientsVideoId = videoId
        }
        _playbackError.value = null
        try {
            player.pause()
        } catch (_: Exception) {
        }
        notificationManager.updateNotification(song, true)

        scope.launch {
            val result = onlineMusicRepository.getStream(videoId, failedClients.toSet())
            // The user may have skipped to another song while the URL was being resolved.
            if (requestId != onlineRequestId) return@launch

            val stream = result.getOrNull()
            if (stream == null) {
                val error = result.exceptionOrNull() ?: IllegalStateException("No stream for $videoId")
                Log.e(TAG, "Online stream failed for ${song.title}", error)
                CrashLogger.logError(TAG, "Online stream failed | videoId=$videoId | song=${song.title}", error)
                _playbackError.value = "تعذّر تشغيل الأغنية من الإنترنت"
                return@launch
            }

            try {
                streamUserAgent = stream.userAgent
                currentStreamClient = stream.clientKey
                currentOnlineStream = stream
                val mediaItem = MediaItem.Builder()
                    .setUri(stream.url)
                    .setMediaId(song.id.toString())
                    .setMediaMetadata(
                        androidx.media3.common.MediaMetadata.Builder()
                            .setTitle(song.title)
                            .setArtist(song.artist)
                            .setAlbumTitle(song.album)
                            .setArtworkUri(song.albumArtUri?.let { Uri.parse(it) })
                            .build()
                    )
                    .build()
                player.setMediaItem(mediaItem, startPositionMs)
                player.prepare()
                player.playWhenReady = true
                notificationManager.updateNotification(song, true)
            } catch (e: Exception) {
                Log.e(TAG, "Error starting online playback", e)
                CrashLogger.logError(TAG, "Error starting online playback | song=${song.title}", e)
                _playbackError.value = "تعذّر تشغيل هذه الأغنية"
            }
        }
    }

    fun playPause() {
        try {
            if (player.isPlaying) {
                player.pause()
            } else {
                player.play()
            }
            notificationManager.updateNotification(_currentSong.value, player.isPlaying)
        } catch (e: Exception) {
            Log.e(TAG, "Error in playPause", e)
            CrashLogger.logError(TAG, "Error in playPause", e)
        }
    }

    fun playNext() {
        val songs = _queue.value
        if (songs.isEmpty()) {
            Log.w(TAG, "Queue is empty, cannot play next")
            return
        }

        when (_repeatMode.value) {
            RepeatMode.ONE -> {
                player.seekTo(0)
                player.play()
            }
            else -> {
                val nextIndex = if (_isShuffleEnabled.value) {
                    (0 until songs.size).random()
                } else {
                    (currentIndex + 1) % songs.size
                }
                playAtIndex(nextIndex)
            }
        }
    }

    fun playPrevious() {
        val songs = _queue.value
        if (songs.isEmpty()) {
            Log.w(TAG, "Queue is empty, cannot play previous")
            return
        }

        // If played more than 3 seconds, restart current song
        if (player.currentPosition > 3000) {
            player.seekTo(0)
            return
        }

        val prevIndex = if (_isShuffleEnabled.value) {
            (0 until songs.size).random()
        } else {
            if (currentIndex <= 0) songs.size - 1 else currentIndex - 1
        }
        playAtIndex(prevIndex)
    }

    fun seekTo(position: Long) {
        try {
            player.seekTo(position)
            _position.value = position
        } catch (e: Exception) {
            Log.e(TAG, "Error seeking", e)
            CrashLogger.logError(TAG, "Error seeking", e)
        }
    }

    fun setShuffleEnabled(enabled: Boolean) {
        if (_isShuffleEnabled.value == enabled) return
        _isShuffleEnabled.value = enabled
        updatePlayerState()
        Log.d(TAG, "Shuffle: ${_isShuffleEnabled.value}")
    }

    fun toggleShuffle() {
        _isShuffleEnabled.value = !_isShuffleEnabled.value
        updatePlayerState()
        Log.d(TAG, "Shuffle: ${_isShuffleEnabled.value}")
    }

    fun cycleRepeatMode() {
        _repeatMode.value = when (_repeatMode.value) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        
        player.repeatMode = when (_repeatMode.value) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
        }
        
        updatePlayerState()
        Log.d(TAG, "Repeat mode: ${_repeatMode.value}")
    }

    fun addToQueue(song: Song) {
        _queue.value = _queue.value + song
        Log.d(TAG, "Added to queue: ${song.title}")
    }

    fun removeFromQueue(index: Int) {
        val currentQueue = _queue.value.toMutableList()
        if (index in currentQueue.indices) {
            currentQueue.removeAt(index)
            _queue.value = currentQueue
            if (index < currentIndex) {
                currentIndex--
            }
            Log.d(TAG, "Removed from queue at index: $index")
        }
    }

    fun clearQueue() {
        _queue.value = emptyList()
        currentIndex = 0
        Log.d(TAG, "Queue cleared")
    }

    fun moveInQueue(fromIndex: Int, toIndex: Int) {
        val currentQueue = _queue.value.toMutableList()
        if (fromIndex in currentQueue.indices && toIndex in currentQueue.indices) {
            val song = currentQueue.removeAt(fromIndex)
            currentQueue.add(toIndex, song)
            _queue.value = currentQueue
            
            // Update current index if necessary
            when {
                currentIndex == fromIndex -> currentIndex = toIndex
                fromIndex < currentIndex && toIndex >= currentIndex -> currentIndex--
                fromIndex > currentIndex && toIndex <= currentIndex -> currentIndex++
            }
            Log.d(TAG, "Moved in queue: $fromIndex -> $toIndex")
        }
    }

    private fun onSongEnded() {
        Log.d(TAG, "Song ended")
        
        when (_repeatMode.value) {
            RepeatMode.ONE -> {
                player.seekTo(0)
                player.play()
            }
            RepeatMode.ALL -> playNext()
            RepeatMode.OFF -> {
                if (currentIndex < _queue.value.size - 1) {
                    playNext()
                } else {
                    // End of queue
                    _isPlaying.value = false
                    notificationManager.updateNotification(_currentSong.value, false)
                }
            }
        }
    }

    private fun updateCurrentSong() {
        val songs = _queue.value
        if (currentIndex in songs.indices) {
            _currentSong.value = songs[currentIndex]
            
            // Add to listening history
            scope.launch(Dispatchers.IO) {
                songs[currentIndex].let { song ->
                    musicRepository.addToListeningHistory(song)
                }
            }
        }
    }

    private fun updatePlayerState() {
        try {
            _position.value = player.currentPosition
            _duration.value = player.duration.takeIf { it > 0 } ?: 0

            _playerState.value = PlayerState(
                currentSong = _currentSong.value,
                isPlaying = _isPlaying.value,
                position = _position.value,
                duration = _duration.value,
                repeatMode = _repeatMode.value,
                isShuffleEnabled = _isShuffleEnabled.value,
                queue = _queue.value,
                queueIndex = currentIndex
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error updating player state", e)
            CrashLogger.logError(TAG, "Error updating player state", e)
        }
    }

    private fun startPositionUpdates() {
        positionUpdateJob?.cancel()
        positionUpdateJob = scope.launch {
            while (isActive) {
                updatePlayerState()
                delay(POSITION_UPDATE_INTERVAL)
            }
        }
    }

    private fun stopPositionUpdates() {
        positionUpdateJob?.cancel()
        positionUpdateJob = null
    }

    fun updatePosition() {
        try {
            _position.value = player.currentPosition
            updatePlayerState()
        } catch (e: Exception) {
            Log.e(TAG, "Error updating position", e)
            CrashLogger.logError(TAG, "Error updating position", e)
        }
    }

    fun release() {
        Log.d(TAG, "Releasing MusicPlayer")
        stopPositionUpdates()
        // MusicPlayer is a @Singleton: cancelling the scope itself would leave every later
        // scope.launch (position updates, retries, history) dead after the service restarts.
        scope.coroutineContext.cancelChildren()
        
        try {
            player.stop()
            player.release()
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing player", e)
            CrashLogger.logError(TAG, "Error releasing player", e)
        }
        
        _player = null
    }
}
