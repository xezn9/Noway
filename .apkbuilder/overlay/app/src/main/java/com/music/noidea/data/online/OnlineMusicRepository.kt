package com.music.noidea.data.online

import android.util.Log
import com.music.innertube.NewPipeExtractor
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import com.music.innertube.models.YouTubeClient
import com.music.innertube.models.YouTubeLocale
import com.music.noidea.domain.model.OnlineAlbum
import com.music.noidea.domain.model.OnlineAlbumDetails
import com.music.noidea.domain.model.OnlineArtist
import com.music.noidea.domain.model.OnlineArtistDetails
import com.music.noidea.domain.model.OnlineArtistRef
import com.music.noidea.domain.model.OnlineHome
import com.music.noidea.domain.model.OnlineItem
import com.music.noidea.domain.model.OnlinePage
import com.music.noidea.domain.model.OnlinePlaylist
import com.music.noidea.domain.model.OnlinePlaylistDetails
import com.music.noidea.domain.model.OnlineSearchType
import com.music.noidea.domain.model.OnlineSection
import com.music.noidea.domain.model.OnlineSong
import com.music.noidea.domain.model.OnlineSongsPage
import com.music.noidea.domain.model.OnlineStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fetch layer for online music (YouTube Music "InnerTube" API, via the :innertube module).
 *
 * There is NO UI here on purpose: every function just returns data. Build the screens and the
 * player on top of it later.
 *
 *  - Browse:   [home], [newReleases], [charts]
 *  - Search:   [search], [searchMore], [searchSuggestions]
 *  - Details:  [getAlbum], [getArtist], [getPlaylist], [getPlaylistMore], [getAllPlaylistSongs]
 *  - Related:  [getSongRadio]
 *  - Playback: [getStream]  (turns a videoId into a URL that ExoPlayer can play)
 *
 * Every function is `suspend` and returns a [Result], so network failures never crash the app:
 * check `.isSuccess` / use `.getOrNull()` / `.onFailure { }`.
 */
@Singleton
class OnlineMusicRepository @Inject constructor() {

    init {
        // "en" keeps YouTube's response text stable; call setLocale() later if you want
        // another language / country for the content.
        setLocale(gl = "US", hl = "en")
    }

    fun setLocale(gl: String, hl: String) {
        YouTube.locale = YouTubeLocale(gl = gl, hl = hl)
    }

    // ---------------------------------------------------------------------------------------
    // Search
    // ---------------------------------------------------------------------------------------

    suspend fun searchSuggestions(query: String): Result<List<String>> =
        YouTube.searchSuggestions(query).map { it.queries }

    suspend fun search(
        query: String,
        type: OnlineSearchType = OnlineSearchType.SONGS,
    ): Result<OnlinePage> =
        YouTube.search(query, type.toFilter()).map { result ->
            OnlinePage(
                items = result.items.map { it.toOnline() },
                continuation = result.continuation,
            )
        }

    /** Load the next page of a search. Pass the `continuation` of the previous [OnlinePage]. */
    suspend fun searchMore(continuation: String): Result<OnlinePage> =
        YouTube.searchContinuation(continuation).map { result ->
            OnlinePage(
                items = result.items.map { it.toOnline() },
                continuation = result.continuation,
            )
        }

    // ---------------------------------------------------------------------------------------
    // Browse
    // ---------------------------------------------------------------------------------------

    suspend fun home(): Result<OnlineHome> =
        YouTube.home().map { page ->
            OnlineHome(
                sections = page.sections.map { OnlineSection(it.title, it.items.map { item -> item.toOnline() }) },
                continuation = page.continuation,
            )
        }

    suspend fun homeMore(continuation: String): Result<OnlineHome> =
        YouTube.home(continuation = continuation).map { page ->
            OnlineHome(
                sections = page.sections.map { OnlineSection(it.title, it.items.map { item -> item.toOnline() }) },
                continuation = page.continuation,
            )
        }

    suspend fun newReleases(): Result<List<OnlineAlbum>> =
        YouTube.newReleaseAlbums().map { albums -> albums.map { it.toOnlineAlbum() } }

    suspend fun charts(): Result<List<OnlineSection>> =
        YouTube.getChartsPage().map { page ->
            page.sections.map { OnlineSection(it.title, it.items.map { item -> item.toOnline() }) }
        }

    // ---------------------------------------------------------------------------------------
    // Details
    // ---------------------------------------------------------------------------------------

    suspend fun getAlbum(browseId: String): Result<OnlineAlbumDetails> =
        YouTube.album(browseId).map { page ->
            OnlineAlbumDetails(
                album = page.album.toOnlineAlbum(),
                songs = page.songs.map { it.toOnlineSong() },
                description = page.description,
            )
        }

    suspend fun getArtist(browseId: String): Result<OnlineArtistDetails> =
        YouTube.artist(browseId).map { page ->
            OnlineArtistDetails(
                artist = page.artist.toOnlineArtist(),
                description = page.description,
                sections = page.sections.map { OnlineSection(it.title, it.items.map { item -> item.toOnline() }) },
            )
        }

    suspend fun getPlaylist(playlistId: String): Result<OnlinePlaylistDetails> =
        YouTube.playlist(playlistId).map { page ->
            OnlinePlaylistDetails(
                playlist = page.playlist.toOnlinePlaylist(),
                songs = page.songs.map { it.toOnlineSong() },
                continuation = page.songsContinuation,
            )
        }

    /** Next batch of songs of a playlist. Pass `continuation` from the previous result. */
    suspend fun getPlaylistMore(continuation: String): Result<OnlineSongsPage> =
        YouTube.playlistContinuation(continuation).map { page ->
            OnlineSongsPage(
                songs = page.songs.map { it.toOnlineSong() },
                continuation = page.continuation,
            )
        }

    /**
     * Fetches EVERY song of a playlist / album-playlist by following the continuation pages.
     * [maxPages] is a safety limit so a huge playlist can't loop forever.
     */
    suspend fun getAllPlaylistSongs(playlistId: String, maxPages: Int = 30): Result<List<OnlineSong>> =
        runCatching {
            val first = YouTube.playlist(playlistId).getOrThrow()
            val all = first.songs.map { it.toOnlineSong() }.toMutableList()
            var token: String? = first.songsContinuation
            var pages = 0
            while (token != null && pages < maxPages) {
                val page = YouTube.playlistContinuation(token).getOrThrow()
                all.addAll(page.songs.map { it.toOnlineSong() })
                token = page.continuation
                pages++
            }
            all
        }

    /** "Up next" / radio: songs similar to the given one. */
    suspend fun getSongRadio(videoId: String): Result<List<OnlineSong>> =
        YouTube.next(WatchEndpoint(videoId = videoId, playlistId = "RDAMVM$videoId"))
            .map { result -> result.items.map { it.toOnlineSong() } }

    // ---------------------------------------------------------------------------------------
    // Playback: videoId -> playable audio URL
    // ---------------------------------------------------------------------------------------

    /**
     * Resolves a [videoId] (see [OnlineSong.videoId]) to a direct audio stream.
     *
     * It tries several YouTube client identities in order (some are blocked for some tracks) and
     * picks the highest-bitrate audio format. The URL expires after a few hours -- see
     * [OnlineStream.expiresAtMillis] -- so don't store it long-term.
     */
    suspend fun getStream(videoId: String): Result<OnlineStream> = withContext(Dispatchers.IO) {
        runCatching {
            var lastError: Throwable? = null

            for (client in STREAM_CLIENTS) {
                val response = YouTube.player(videoId = videoId, client = client)
                    .onFailure { lastError = it }
                    .getOrNull() ?: continue

                if (response.playabilityStatus.status != "OK") {
                    lastError = IllegalStateException(
                        "${client.clientName}: ${response.playabilityStatus.reason ?: response.playabilityStatus.status}",
                    )
                    continue
                }

                val streamingData = response.streamingData ?: continue
                val audioFormats = streamingData.adaptiveFormats.filter { it.isAudio }
                // Prefer the original-language track when YouTube offers auto-dubbed audio.
                val candidates = audioFormats
                    .filter { it.isOriginal }
                    .ifEmpty { audioFormats }
                    .sortedByDescending { it.bitrate }

                for (format in candidates) {
                    val url = format.url ?: NewPipeExtractor.getStreamUrl(format, videoId) ?: continue
                    return@runCatching OnlineStream(
                        videoId = videoId,
                        url = url,
                        mimeType = format.mimeType,
                        bitrate = format.bitrate,
                        contentLength = format.contentLength,
                        expiresAtMillis = System.currentTimeMillis() + streamingData.expiresInSeconds * 1000L,
                        userAgent = client.userAgent,
                        loudnessDb = format.loudnessDb,
                    )
                }
            }

            // Last resort: let NewPipeExtractor work the URLs out on its own.
            val byItag = NewPipeExtractor.newPipePlayer(videoId).toMap()
            for ((itag, mime) in FALLBACK_AUDIO_ITAGS) {
                val url = byItag[itag] ?: continue
                return@runCatching OnlineStream(
                    videoId = videoId,
                    url = url,
                    mimeType = mime,
                    bitrate = 0,
                    contentLength = null,
                    // NewPipe doesn't report an expiry; assume the usual (shorter) lifetime.
                    expiresAtMillis = System.currentTimeMillis() + 3L * 60 * 60 * 1000,
                    userAgent = YouTubeClient.USER_AGENT_WEB,
                    loudnessDb = null,
                )
            }

            throw lastError ?: IllegalStateException("No playable audio stream found for $videoId")
        }.onFailure { Log.w(TAG, "getStream($videoId) failed: ${it.message}") }
    }

    // ---------------------------------------------------------------------------------------
    // Mapping (innertube models -> app models)
    // ---------------------------------------------------------------------------------------

    private fun OnlineSearchType.toFilter(): YouTube.SearchFilter = when (this) {
        OnlineSearchType.SONGS -> YouTube.SearchFilter.FILTER_SONG
        OnlineSearchType.VIDEOS -> YouTube.SearchFilter.FILTER_VIDEO
        OnlineSearchType.ALBUMS -> YouTube.SearchFilter.FILTER_ALBUM
        OnlineSearchType.ARTISTS -> YouTube.SearchFilter.FILTER_ARTIST
        OnlineSearchType.PLAYLISTS -> YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST
    }

    private fun YTItem.toOnline(): OnlineItem = when (this) {
        is SongItem -> toOnlineSong()
        is AlbumItem -> toOnlineAlbum()
        is ArtistItem -> toOnlineArtist()
        is PlaylistItem -> toOnlinePlaylist()
    }

    private fun SongItem.toOnlineSong() = OnlineSong(
        videoId = id,
        title = title,
        artists = artists.map { OnlineArtistRef(name = it.name, id = it.id) },
        albumName = album?.name,
        albumId = album?.id,
        durationSeconds = duration,
        thumbnailUrl = thumbnail,
        isExplicit = explicit,
        isVideo = isVideoSong,
    )

    private fun AlbumItem.toOnlineAlbum() = OnlineAlbum(
        browseId = browseId,
        playlistId = playlistId,
        title = title,
        artists = artists.orEmpty().map { OnlineArtistRef(name = it.name, id = it.id) },
        year = year,
        thumbnailUrl = thumbnail,
        isExplicit = explicit,
    )

    private fun ArtistItem.toOnlineArtist() = OnlineArtist(
        id = id,
        name = title,
        thumbnailUrl = thumbnail,
    )

    private fun PlaylistItem.toOnlinePlaylist() = OnlinePlaylist(
        id = id,
        title = title,
        author = author?.name,
        songCountText = songCountText,
        thumbnailUrl = thumbnail,
    )

    private companion object {
        const val TAG = "OnlineMusicRepository"

        /**
         * Tried in this order. None of them needs a PoToken or a logged-in account.
         * IOS first: in Convx's own testing it answered for tracks the others refused.
         */
        val STREAM_CLIENTS: List<YouTubeClient> = listOf(
            YouTubeClient.IOS,
            YouTubeClient.ANDROID_VR_1_43_32,
            YouTubeClient.ANDROID_VR_1_61_48,
            YouTubeClient.IPADOS,
        )

        /** itag -> mime type, best first: Opus 160k, AAC 128k, Opus 70k, Opus 50k, AAC 48k. */
        val FALLBACK_AUDIO_ITAGS: List<Pair<Int, String>> = listOf(
            251 to "audio/webm; codecs=\"opus\"",
            140 to "audio/mp4; codecs=\"mp4a.40.2\"",
            250 to "audio/webm; codecs=\"opus\"",
            249 to "audio/webm; codecs=\"opus\"",
            139 to "audio/mp4; codecs=\"mp4a.40.5\"",
        )
    }
}
