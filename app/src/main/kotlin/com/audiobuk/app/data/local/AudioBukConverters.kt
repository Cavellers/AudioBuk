package com.audiobuk.app.data.local

import androidx.room.TypeConverter
import com.audiobuk.app.data.model.BookFormat
import com.audiobuk.app.data.model.ChapterCacheStatus

class AudioBukConverters {
    @TypeConverter
    fun fromBookFormat(format: BookFormat): String = format.name

    @TypeConverter
    fun toBookFormat(value: String): BookFormat = BookFormat.valueOf(value)

    @TypeConverter
    fun fromChapterCacheStatus(status: ChapterCacheStatus): String = status.name

    @TypeConverter
    fun toChapterCacheStatus(value: String): ChapterCacheStatus = ChapterCacheStatus.valueOf(value)
}
