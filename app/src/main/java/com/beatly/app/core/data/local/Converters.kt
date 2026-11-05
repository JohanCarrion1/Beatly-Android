package com.beatly.app.core.data.local

import androidx.room.TypeConverter
import com.beatly.app.core.domain.model.DownloadType
import com.beatly.app.core.domain.model.TrackSource

class Converters {

    @TypeConverter
    fun fromTrackSource(value: TrackSource): String = value.name

    @TypeConverter
    fun toTrackSource(value: String): TrackSource = TrackSource.valueOf(value)

    @TypeConverter
    fun fromDownloadType(value: DownloadType): String = value.name

    @TypeConverter
    fun toDownloadType(value: String): DownloadType = DownloadType.valueOf(value)
}
