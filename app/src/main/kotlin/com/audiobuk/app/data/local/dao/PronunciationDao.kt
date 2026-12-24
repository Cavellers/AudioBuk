package com.audiobuk.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.audiobuk.app.data.local.entity.PronunciationRuleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PronunciationDao {
    @Query("SELECT * FROM pronunciation_rules WHERE bookId = :bookId ORDER BY term COLLATE NOCASE ASC")
    fun observeRulesForBook(bookId: Long): Flow<List<PronunciationRuleEntity>>

    @Query("SELECT * FROM pronunciation_rules WHERE bookId = :bookId AND enabled = 1")
    suspend fun getEnabledRulesForBook(bookId: Long): List<PronunciationRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRule(rule: PronunciationRuleEntity): Long

    @Query("UPDATE pronunciation_rules SET enabled = :enabled WHERE id = :ruleId")
    suspend fun setRuleEnabled(ruleId: Long, enabled: Boolean)

    @Query("DELETE FROM pronunciation_rules WHERE id = :ruleId")
    suspend fun deleteRuleById(ruleId: Long)
}
