package com.music.noidea.presentation.navigation

import kotlinx.serialization.Serializable

@Serializable
object Home

@Serializable
object Songs

@Serializable
object Playlists

@Serializable
object Settings

@Serializable
object Search

@Serializable
object Player

@Serializable
object Queue

@Serializable
data class AlbumDetail(val albumId: Long)

@Serializable
data class ArtistDetail(val artistId: Long)

/** A YouTube Music artist (all their songs). [browseId] is the artist's channel id. */
@Serializable
data class OnlineArtistDetail(val browseId: String)

@Serializable
data class FolderDetail(val folderPath: String)

@Serializable
data class PlaylistDetail(val playlistId: Long)

@Serializable
object Favorites

@Serializable
object Recent

@Serializable
data class SongDetail(val songId: Long)