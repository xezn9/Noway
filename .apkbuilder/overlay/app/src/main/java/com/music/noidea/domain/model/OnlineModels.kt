package com.music.noidea.domain.model

/**
 * Models for music fetched ONLINE (YouTube Music). They are plain data classes with no
 * dependency on the :innertube module, so the UI/player layer can use them freely.
 * (Prefixed with "Online" so they never clash with the local Song / Album / Artist models.)
 */

data class OnlineArtistRef(
    val name: String,
    val id: String?,
)

sealed interface OnlineItem {
    val id: String
    val title: String
    val thumbnailUrl: String?
}

data class OnlineSong(
    /** YouTube video id -- this is what you pass to [com.music.noidea.data.online.OnlineMusicRepository.getStream]. */
    val videoId: String,
    override val title: String,
    val artists: List<OnlineArtistRef>,
    val albumName: String?,
    val albumId: String?,
    val durationSeconds: Int?,
    override val thumbnailUrl: String?,
    val isExplicit: Boolean,
    /** True when the result is a music video instead of the official audio track. */
    val isVideo: Boolean,
) : OnlineItem {
    override val id: String get() = videoId
    val artistNames: String get() = artists.joinToString(", ") { it.name }
}

data class OnlineAlbum(
    /** Pass to getAlbum(). */
    val browseId: String,
    val playlistId: String,
    override val title: String,
    val artists: List<OnlineArtistRef>,
    val year: Int?,
    override val thumbnailUrl: String?,
    val isExplicit: Boolean,
) : OnlineItem {
    override val id: String get() = browseId
    val artistNames: String get() = artists.joinToString(", ") { it.name }
}

data class OnlineArtist(
    /** Pass to getArtist(). */
    override val id: String,
    val name: String,
    override val thumbnailUrl: String?,
) : OnlineItem {
    override val title: String get() = name
}

data class OnlinePlaylist(
    /** Pass to getPlaylist(). */
    override val id: String,
    override val title: String,
    val author: String?,
    val songCountText: String?,
    override val thumbnailUrl: String?,
) : OnlineItem

/** A titled group of mixed items (a row on the home page, a section of an artist page, a chart...). */
data class OnlineSection(
    val title: String,
    val items: List<OnlineItem>,
) {
    val songs: List<OnlineSong> get() = items.filterIsInstance<OnlineSong>()
}

data class OnlinePage(
    val items: List<OnlineItem>,
    /** Non-null when more results can be loaded. */
    val continuation: String?,
) {
    val songs: List<OnlineSong> get() = items.filterIsInstance<OnlineSong>()
}

data class OnlineHome(
    val sections: List<OnlineSection>,
    val continuation: String?,
)

data class OnlineAlbumDetails(
    val album: OnlineAlbum,
    val songs: List<OnlineSong>,
    val description: String?,
)

data class OnlineArtistDetails(
    val artist: OnlineArtist,
    val description: String?,
    val sections: List<OnlineSection>,
)

data class OnlinePlaylistDetails(
    val playlist: OnlinePlaylist,
    val songs: List<OnlineSong>,
    /** Pass to getPlaylistMore() to load the rest of the songs. */
    val continuation: String?,
)

/** An artist plus (the first page of) ALL of their songs. */
data class OnlineArtistSongsPage(
    val artist: OnlineArtist,
    val description: String?,
    val songs: List<OnlineSong>,
    /** Pass to getArtistSongsMore() for the next batch; null when everything was loaded. */
    val continuation: String?,
)

data class OnlineSongsPage(
    val songs: List<OnlineSong>,
    val continuation: String?,
)

/** A directly playable audio stream (give [url] to ExoPlayer). */
data class OnlineStream(
    val videoId: String,
    val url: String,
    val mimeType: String,
    /** bits per second */
    val bitrate: Int,
    val contentLength: Long?,
    /** After this time the URL stops working; call getStream() again. */
    val expiresAtMillis: Long,
    /** Send this as the User-Agent header when playing [url]; some clients' URLs are rejected otherwise. */
    val userAgent: String,
    val loudnessDb: Double?,
    /** Which YouTube client identity produced [url] (e.g. "IOS/21.03.1"); used to skip it if playback fails. */
    val clientKey: String? = null,
)

enum class OnlineSearchType { SONGS, VIDEOS, ALBUMS, ARTISTS, PLAYLISTS }
