package com.music.noidea.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.music.noidea.data.local.dao.ArtistCacheDao
import com.music.noidea.data.local.dao.FavoriteDao
import com.music.noidea.data.local.dao.PlaylistDao
import com.music.noidea.data.local.dao.RecentSongDao
import com.music.noidea.data.local.dao.ScanStatusDao
import com.music.noidea.data.local.dao.SongCacheDao
import com.music.noidea.data.local.entity.ArtistCacheEntity
import com.music.noidea.data.local.entity.FavoriteEntity
import com.music.noidea.data.local.entity.PlaylistEntity
import com.music.noidea.data.local.entity.PlaylistSongEntity
import com.music.noidea.data.local.entity.RecentSongEntity
import com.music.noidea.data.local.entity.ScanStatusEntity
import com.music.noidea.data.local.entity.SongCacheEntity

@Database(
    entities = [
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        FavoriteEntity::class,
        RecentSongEntity::class,
        SongCacheEntity::class,
        ArtistCacheEntity::class,
        ScanStatusEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun recentSongDao(): RecentSongDao
    abstract fun songCacheDao(): SongCacheDao
    abstract fun artistCacheDao(): ArtistCacheDao
    abstract fun scanStatusDao(): ScanStatusDao
}