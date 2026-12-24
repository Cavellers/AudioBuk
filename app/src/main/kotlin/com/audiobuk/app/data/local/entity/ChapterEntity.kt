package com.audiobuk.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.audiobuk.app.data.model.ChapterCacheStatus

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["bookId"]),
        Index(value = ["bookId", "chapterIndex"], unique = true),
    ],
)
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val bookId: Long,
    val chapterIndex: Int,
    val title: String,
    val textContent: String,
    val audioFilePath: String? = null,
    val cachedVoiceId: String? = null,
    val durationMs: Long = 0L,
    val cacheStatus: ChapterCacheStatus = ChapterCacheStatus.NOT_CACHED,
    val cacheError: String? = null,
)
