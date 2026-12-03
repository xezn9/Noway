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
import com.music.noidea.domain.model.OnlineArtistSongsPage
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
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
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

    /** Key of the client identity whose URL worked last time (tried first next time). */
    @Volatile private var lastGoodClient: String? = null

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

    /**
     * ALL songs of an artist. The artist page itself only shows a handful of songs; its "Songs"
     * shelf has a "more" endpoint that lists the whole catalogue (paged). Returns the first page
     * and a continuation token for [getArtistSongsMore].
     */
    suspend fun getArtistSongs(browseId: String): Result<OnlineArtistSongsPage> = runCatching {
        val page = YouTube.artist(browseId).getOrThrow()
        val songsSection = page.sections.firstOrNull { section ->
            section.items.isNotEmpty() && section.items.all { it is SongItem }
        }

        var songs: List<SongItem> = songsSection?.items?.filterIsInstance<SongItem>().orEmpty()
        var continuation: String? = null

        val more = songsSection?.moreEndpoint
        if (more != null) {
            YouTube.artistItems(more).onSuccess { full ->
                val fullSongs = full.items.filterIsInstance<SongItem>()
                if (fullSongs.isNotEmpty()) {
                    songs = fullSongs
                    continuation = full.continuation
                }
            }.onFailure { Log.w(TAG, "artistItems failed, using the short song list: ${it.message}") }
        }

        OnlineArtistSongsPage(
            artist = page.artist.toOnlineArtist(),
            description = page.description,
            songs = songs.map { it.toOnlineSong() },
            continuation = continuation,
        )
    }

    suspend fun getArtistSongsMore(continuation: String): Result<OnlineSongsPage> =
        YouTube.artistItemsContinuation(continuation).map { page ->
            OnlineSongsPage(
                songs = page.items.filterIsInstance<SongItem>().map { it.toOnlineSong() },
                continuation = page.continuation,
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
     * YouTube answers the "player" request fine but then often rejects the audio URL itself
     * with HTTP 403 (depending on the client identity, the network, the day...). So every
     * candidate URL is PROBED with the same kind of request ExoPlayer will make; a client whose
     * URL is refused is skipped and the next one is tried. The client that worked last time is
     * tried first. Clients in [excludeClients] (ones that already failed during playback of this
     * song) are skipped.
     *
     * The URL expires after a few hours -- see [OnlineStream.expiresAtMillis] -- so don't store
     * it long-term.
     */
    suspend fun getStream(
        videoId: String,
        excludeClients: Set<String> = emptySet(),
    ): Result<OnlineStream> = withContext(Dispatchers.IO) {
        runCatching {
            val failures = mutableListOf<String>()

            // Without visitorData every request looks like a brand-new anonymous bot, which makes
            // YouTube's "Sign in to confirm you're not a bot" check much more likely.
            ensureVisitorData()

            val preferred = lastGoodClient
            val clients = STREAM_CLIENTS
                .filter { clientKey(it) !in excludeClients }
                .sortedBy { if (clientKey(it) == preferred) 0 else 1 }   // stable sort

            // Only fetched if a client needs it (it downloads YouTube's player JS).
            var signatureTimestamp: Int? = null
            var signatureTried = false

            for (client in clients) {
                val key = clientKey(client)

                if (client.useSignatureTimestamp && !signatureTried) {
                    signatureTried = true
                    signatureTimestamp = NewPipeExtractor.getSignatureTimestamp(videoId).getOrNull()
                }

                val response = YouTube.player(
                    videoId = videoId,
                    client = client,
                    signatureTimestamp = if (client.useSignatureTimestamp) signatureTimestamp else null,
                ).onFailure {
                    failures += "$key: request failed (${it.message})"
                }.getOrNull() ?: continue

                if (response.playabilityStatus.status != "OK") {
                    failures += "$key: ${response.playabilityStatus.reason ?: response.playabilityStatus.status}"
                    continue
                }

                val streamingData = response.streamingData
                if (streamingData == null) {
                    failures += "$key: no streamingData"
                    continue
                }
                val audioFormats = streamingData.adaptiveFormats.filter { it.isAudio }
                // Prefer the original-language track when YouTube offers auto-dubbed audio.
                val candidates = audioFormats
                    .filter { it.isOriginal }
                    .ifEmpty { audioFormats }
                    .sortedByDescending { it.bitrate }

                // Best format first; if it is refused try one in the other container family
                // (webm/opus vs mp4/aac), then give up on this client.
                val toTry = buildList {
                    candidates.firstOrNull()?.let { add(it) }
                    candidates.firstOrNull { first -> first.mimeType.substringBefore(';') != candidates.first().mimeType.substringBefore(';') }
                        ?.let { add(it) }
                }
                if (toTry.isEmpty()) {
                    failures += "$key: no audio formats"
                    continue
                }

                for (format in toTry) {
                    val url = format.url ?: NewPipeExtractor.getStreamUrl(format, videoId)
                    if (url == null) {
                        failures += "$key itag=${format.itag}: could not build URL"
                        continue
                    }
                    val status = probe(url, client.userAgent)
                    if (status in 200..299) {
                        Log.i(TAG, "getStream($videoId): $key itag=${format.itag} OK (HTTP $status)")
                        lastGoodClient = key
                        return@runCatching OnlineStream(
                            videoId = videoId,
                            url = url,
                            mimeType = format.mimeType,
                            bitrate = format.bitrate,
                            contentLength = format.contentLength,
                            expiresAtMillis = System.currentTimeMillis() + streamingData.expiresInSeconds * 1000L,
                            userAgent = client.userAgent,
                            loudnessDb = format.loudnessDb,
                            clientKey = key,
                        )
                    }
                    Log.w(TAG, "getStream($videoId): $key itag=${format.itag} refused (HTTP $status)")
                    failures += "$key itag=${format.itag}: HTTP $status"
                }
            }

            // Last resort: let NewPipeExtractor work the URLs out on its own.
            if (NEWPIPE_KEY !in excludeClients) {
                val newPipe = NewPipeExtractor.newPipePlayerResult(videoId)
                newPipe.exceptionOrNull()?.let { failures += "NewPipe: ${it.javaClass.simpleName}: ${it.message?.take(120)}" }
                val byItag = newPipe.getOrDefault(emptyList()).toMap()
                for ((itag, mime) in FALLBACK_AUDIO_ITAGS) {
                    val url = byItag[itag] ?: continue
                    val status = probe(url, YouTubeClient.USER_AGENT_WEB)
                    if (status in 200..299) {
                        Log.i(TAG, "getStream($videoId): NewPipe itag=$itag OK (HTTP $status)")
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
                            clientKey = NEWPIPE_KEY,
                        )
                    }
                    failures += "NewPipe itag=$itag: HTTP $status"
                }
                if (byItag.isNotEmpty()) failures += "NewPipe offered itags ${byItag.keys}, none playable"
            }

            throw IllegalStateException(
                "No playable audio stream for $videoId. Tried: " + failures.joinToString(" | ")
            )
        }.onFailure { Log.w(TAG, "getStream($videoId) failed: ${it.message}") }
    }

    @Volatile private var visitorDataTried = false

    /** Fetches YouTube's guest visitorData once and attaches it to every later request. */
    private suspend fun ensureVisitorData() {
        if (YouTube.visitorData != null || visitorDataTried) return
        visitorDataTried = true
        YouTube.refreshVisitorData()
            .onSuccess { Log.i(TAG, "visitorData set") }
            .onFailure {
                visitorDataTried = false   // try again next time (e.g. no network right now)
                Log.w(TAG, "visitorData fetch failed: ${it.message}")
            }
    }

    /** Call when a stream from [clientKey] failed during playback, so it isn't tried first next time. */
    fun reportStreamFailure(clientKey: String?) {
        if (clientKey != null && lastGoodClient == clientKey) lastGoodClient = null
    }

    private fun clientKey(client: YouTubeClient) =
        "${client.friendlyName ?: client.clientName}/${client.clientVersion}"

    /**
     * Opens [url] the way ExoPlayer does (GET, `Range: bytes=0-`, the client's User-Agent) and
     * reads a few bytes. Returns the HTTP status, or -1 if the connection itself failed.
     * Uses [HttpURLConnection] on purpose: it is the same network stack ExoPlayer's
     * DefaultHttpDataSource uses, so the result matches what playback will see.
     */
    private fun probe(url: String, userAgent: String): Int {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 8_000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Range", "bytes=0-")
                setRequestProperty("Accept-Encoding", "identity")
            }
            val code = connection.responseCode
            if (code in 200..299) {
                connection.inputStream.use { it.read(ByteArray(2048)) }
            }
            code
        } catch (e: IOException) {
            Log.w(TAG, "probe failed: ${e.message}")
            -1
        } finally {
            connection?.disconnect()
        }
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

        const val NEWPIPE_KEY = "NewPipe"

        /**
         * Tried in this order (the one that worked last is moved to the front). None needs a
         * logged-in account. YouTube keeps changing which identities it accepts (some now answer
         * the player request but 403 the audio URL), so there are plenty of them and each URL is
         * probed before it is used.
         */
        val STREAM_CLIENTS: List<YouTubeClient> = listOf(
            YouTubeClient.IOS,
            YouTubeClient.ANDROID_VR_1_43_32,
            YouTubeClient.ANDROID_VR_1_61_48,
            YouTubeClient.IPADOS,
            YouTubeClient.VISIONOS,
            YouTubeClient.TVHTML5_SIMPLY_EMBEDDED_PLAYER,
            YouTubeClient.ANDROID_NO_SDK,
            YouTubeClient.MOBILE,
            YouTubeClient.ANDROID_CREATOR,
        )

        /** itag -> mime type, best first: Opus 160k, AAC 128k, Opus 70k, Opus 50k, AAC 48k, then muxed MP4. */
        val FALLBACK_AUDIO_ITAGS: List<Pair<Int, String>> = listOf(
            251 to "audio/webm; codecs=\"opus\"",
            140 to "audio/mp4; codecs=\"mp4a.40.2\"",
            250 to "audio/webm; codecs=\"opus\"",
            249 to "audio/webm; codecs=\"opus\"",
            139 to "audio/mp4; codecs=\"mp4a.40.5\"",
            // Progressive MP4 (360p/720p video + AAC audio). Heavier, but YouTube hands these out
            // when it refuses the audio-only formats. The video track is disabled in the player.
            18 to "video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"",
            22 to "video/mp4; codecs=\"avc1.64001F, mp4a.40.2\"",
        )
    }
}
