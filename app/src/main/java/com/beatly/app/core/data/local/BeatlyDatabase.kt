package com.beatly.app.core.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.beatly.app.core.data.local.dao.DownloadDao
import com.beatly.app.core.data.local.dao.LikedTrackDao
import com.beatly.app.core.data.local.dao.PlaylistDao
import com.beatly.app.core.data.local.dao.TrackDao
import com.beatly.app.core.data.local.entity.DownloadEntity
import com.beatly.app.core.data.local.entity.LikedTrackEntity
import com.beatly.app.core.data.local.entity.PlaylistEntity
import com.beatly.app.core.data.local.entity.PlaylistTrackEntity
import com.beatly.app.core.data.local.entity.TrackEntity

@Database(
    entities = [
        TrackEntity::class,
        LikedTrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        DownloadEntity::class,
    ],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class BeatlyDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun likedTrackDao(): LikedTrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun downloadDao(): DownloadDao
}
