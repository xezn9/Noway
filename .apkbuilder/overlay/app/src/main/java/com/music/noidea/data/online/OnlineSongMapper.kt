package com.music.noidea.data.online

import com.music.noidea.domain.model.OnlineSong
import com.music.noidea.domain.model.Song

/**
 * Online songs get a stable NEGATIVE id derived from the videoId, so they can never collide
 * with MediaStore ids (always positive) used by local songs.
 */
fun onlineSongId(videoId: String): Long {
    var h = 1125899906842597L
    for (c in videoId) h = 31 * h + c.code
    return -(h and Long.MAX_VALUE) - 1
}

/** YouTube thumbnails often come tiny (=w60-h60...): ask for a larger square. */
fun String.asHighResThumbnail(size: Int = 544): String =
    replace(Regex("=w\\d+-h\\d+"), "=w$size-h$size")

fun OnlineSong.toSong(fallbackThumbnail: String? = null): Song = Song(
    id = onlineSongId(videoId),
    title = title,
    artist = artistNames.ifBlank { "YouTube Music" },
    album = albumName ?: "YouTube Music",
    albumId = null,
    artistId = null,
    duration = (durationSeconds ?: 0) * 1000L,
    path = "",
    dateAdded = 0L,
    albumArtUri = (thumbnailUrl ?: fallbackThumbnail)?.asHighResThumbnail(),
    videoId = videoId,
    artistBrowseId = artists.firstOrNull { !it.id.isNullOrBlank() }?.id,
    albumBrowseId = albumId
)
