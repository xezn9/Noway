package com.music.noidea.domain.model

data class Album(
    val id: Long,
    val name: String,
    val artist: String,
    val albumArtUri: String?,
    val numberOfSongs: Int
)
