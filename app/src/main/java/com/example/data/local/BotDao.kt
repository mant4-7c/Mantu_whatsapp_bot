package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BotRuleDao {
    @Query("SELECT * FROM bot_rules ORDER BY isEnabled DESC, createdAt ASC")
    fun observeAllRules(): Flow<List<BotRuleEntity>>

    @Query("SELECT * FROM bot_rules ORDER BY id ASC")
    suspend fun getAllRulesSnapshot(): List<BotRuleEntity>

    @Query("SELECT * FROM bot_rules WHERE isEnabled = 1 ORDER BY createdAt ASC")
    suspend fun getEnabledRulesSnapshot(): List<BotRuleEntity>

    @Query("SELECT COUNT(*) FROM bot_rules")
    suspend fun getRuleCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRule(rule: BotRuleEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(rules: List<BotRuleEntity>)

    @Update
    suspend fun updateRule(rule: BotRuleEntity)

    @Query("UPDATE bot_rules SET isEnabled = :enabled WHERE id = :id")
    suspend fun setRuleEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE bot_rules SET hitCount = hitCount + 1, lastTriggeredAt = :timestamp WHERE id = :id")
    suspend fun recordRuleHit(id: Long, timestamp: Long)

    @Query("DELETE FROM bot_rules WHERE id = :id")
    suspend fun deleteRuleById(id: Long)

    @Query("DELETE FROM bot_rules")
    suspend fun deleteAllRules()
}

@Dao
interface ExecutionLogDao {
    @Query("SELECT * FROM execution_logs ORDER BY timestamp DESC LIMIT 100")
    fun observeLogs(): Flow<List<ExecutionLogEntity>>

    @Query("SELECT * FROM execution_logs ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentLogsSnapshot(limit: Int): List<ExecutionLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: ExecutionLogEntity): Long

    @Query("DELETE FROM execution_logs")
    suspend fun clearAllLogs()
}

@Dao
interface BotNoteDao {
    @Query("SELECT * FROM bot_notes ORDER BY createdAt DESC LIMIT 20")
    suspend fun getRecentNotes(): List<BotNoteEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: BotNoteEntity): Long

    @Query("DELETE FROM bot_notes")
    suspend fun clearNotes()
}
