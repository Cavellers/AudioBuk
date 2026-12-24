package com.audiobuk.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.audiobuk.app.data.local.entity.BookEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY COALESCE(lastPlayedAtEpochMs, addedAtEpochMs) DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :bookId")
    fun observeBook(bookId: Long): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :bookId")
    suspend fun getBookById(bookId: Long): BookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBook(book: BookEntity): Long

    @Query(
        "UPDATE books SET currentChapterIndex = :chapterIndex, currentPositionMs = :positionMs, lastPlayedAtEpochMs = :playedAtEpochMs WHERE id = :bookId"
    )
    suspend fun updatePlaybackProgress(
        bookId: Long,
        chapterIndex: Int,
        positionMs: Long,
        playedAtEpochMs: Long,
    )

    @Query("UPDATE books SET playbackSpeed = :speed WHERE id = :bookId")
    suspend fun updatePlaybackSpeed(bookId: Long, speed: Float)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteBookById(bookId: Long)
}
