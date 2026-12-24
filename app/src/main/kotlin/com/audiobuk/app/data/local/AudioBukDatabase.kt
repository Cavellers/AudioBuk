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
import com.audiobuk.app.data.local.dao.PronunciationDao
import com.audiobuk.app.data.local.entity.BookEntity
import com.audiobuk.app.data.local.entity.BookmarkEntity
import com.audiobuk.app.data.local.entity.ChapterEntity
import com.audiobuk.app.data.local.entity.PronunciationRuleEntity

@Database(
    entities = [
        BookEntity::class,
        ChapterEntity::class,
        BookmarkEntity::class,
        PronunciationRuleEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
@TypeConverters(AudioBukConverters::class)
abstract class AudioBukDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun chapterDao(): ChapterDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun pronunciationDao(): PronunciationDao

    companion object {
        private const val DATABASE_NAME = "audiobuk.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chapters ADD COLUMN cachedVoiceId TEXT")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pronunciation_rules` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `bookId` INTEGER NOT NULL,
                        `term` TEXT NOT NULL,
                        `replacement` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        FOREIGN KEY(`bookId`) REFERENCES `books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pronunciation_rules_bookId` ON `pronunciation_rules` (`bookId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_pronunciation_rules_bookId_term` ON `pronunciation_rules` (`bookId`, `term`)")
            }
        }

        fun create(context: Context): AudioBukDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AudioBukDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}
