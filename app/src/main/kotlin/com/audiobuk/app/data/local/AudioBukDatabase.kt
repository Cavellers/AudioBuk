package com.audiobuk.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.audiobuk.app.data.local.dao.BookDao
import com.audiobuk.app.data.local.dao.BookmarkDao
import com.audiobuk.app.data.local.dao.ChapterDao
import com.audiobuk.app.data.local.entity.BookEntity
import com.audiobuk.app.data.local.entity.BookmarkEntity
import com.audiobuk.app.data.local.entity.ChapterEntity

@Database(
    entities = [
        BookEntity::class,
        ChapterEntity::class,
        BookmarkEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
@TypeConverters(AudioBukConverters::class)
abstract class AudioBukDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun chapterDao(): ChapterDao
    abstract fun bookmarkDao(): BookmarkDao

    companion object {
        private const val DATABASE_NAME = "audiobuk.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chapters ADD COLUMN cachedVoiceId TEXT")
            }
        }

        fun create(context: Context): AudioBukDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AudioBukDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
