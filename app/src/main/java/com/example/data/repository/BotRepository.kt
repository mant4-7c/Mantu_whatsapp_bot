package com.example.data.repository

import com.example.data.local.BotNoteDao
import com.example.data.local.BotNoteEntity
import com.example.data.local.BotRuleDao
import com.example.data.local.BotRuleEntity
import com.example.data.local.BotSettingsStore
import com.example.data.local.ExecutionLogDao
import com.example.data.local.ExecutionLogEntity
import com.example.data.local.StarterRulesFactory
import com.example.data.model.BotSettings
import kotlinx.coroutines.flow.Flow

class BotRepository(
    private val ruleDao: BotRuleDao,
    private val logDao: ExecutionLogDao,
    private val noteDao: BotNoteDao,
    private val settingsStore: BotSettingsStore
) {
    val rules: Flow<List<BotRuleEntity>> = ruleDao.observeAllRules()
    val logs: Flow<List<ExecutionLogEntity>> = logDao.observeLogs()
    val settings: Flow<BotSettings> = settingsStore.settingsFlow

    suspend fun ensureStarterRulesSeeded() {
        if (ruleDao.getRuleCount() == 0) {
            ruleDao.insertAll(StarterRulesFactory.defaultRules())
        }
    }

    suspend fun restoreStarterRules() {
        ruleDao.deleteAllRules()
        ruleDao.insertAll(StarterRulesFactory.defaultRules())
    }

    suspend fun getAllRulesSnapshot(): List<BotRuleEntity> =
        ruleDao.getAllRulesSnapshot()

    suspend fun getEnabledRulesSnapshot(): List<BotRuleEntity> =
        ruleDao.getEnabledRulesSnapshot()

    suspend fun getRecentLogsSnapshot(limit: Int = 5): List<ExecutionLogEntity> =
        logDao.getRecentLogsSnapshot(limit)

    suspend fun getSettingsSnapshot(): BotSettings =
        settingsStore.getSnapshot()

    suspend fun saveRule(rule: BotRuleEntity): Long = ruleDao.upsertRule(rule)

    suspend fun setRuleEnabled(id: Long, enabled: Boolean) = ruleDao.setRuleEnabled(id, enabled)

    suspend fun deleteRule(id: Long) = ruleDao.deleteRuleById(id)

    suspend fun recordHit(id: Long) = ruleDao.recordRuleHit(id, System.currentTimeMillis())

    suspend fun appendLog(log: ExecutionLogEntity) = logDao.insertLog(log)

    suspend fun clearLogs() = logDao.clearAllLogs()

    suspend fun addNote(author: String, content: String) =
        noteDao.insertNote(BotNoteEntity(author = author, content = content))

    suspend fun getRecentNotes(): List<BotNoteEntity> = noteDao.getRecentNotes()

    suspend fun clearNotes() = noteDao.clearNotes()

    suspend fun setBotEnabled(enabled: Boolean) = settingsStore.setBotEnabled(enabled)
    suspend fun setWatchWhatsApp(enabled: Boolean) = settingsStore.setWatchWhatsApp(enabled)
    suspend fun setWatchWhatsAppBusiness(enabled: Boolean) = settingsStore.setWatchWhatsAppBusiness(enabled)
    suspend fun setAllowGroupsMaster(enabled: Boolean) = settingsStore.setAllowGroupsMaster(enabled)
    suspend fun setSecurityPin(pin: String) = settingsStore.setSecurityPin(pin)
    suspend fun setCooldownSeconds(seconds: Int) = settingsStore.setCooldownSeconds(seconds)
    suspend fun setDarkTheme(dark: Boolean) = settingsStore.setDarkTheme(dark)
}
