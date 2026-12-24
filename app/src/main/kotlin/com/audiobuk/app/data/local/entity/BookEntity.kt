package com.audiobuk.app.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.audiobuk.app.data.model.BookFormat

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val author: String,
    val format: BookFormat,
    val sourceUri: String,
    val coverPath: String? = null,
    val totalChapters: Int = 0,
    val currentChapterIndex: Int = 0,
    val currentPositionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val addedAtEpochMs: Long = System.currentTimeMillis(),
    val lastPlayedAtEpochMs: Long? = null,
)
