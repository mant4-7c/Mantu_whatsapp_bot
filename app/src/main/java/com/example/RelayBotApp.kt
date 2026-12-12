package com.example

import android.app.Application
import com.example.data.local.BotSettingsStore
import com.example.data.local.RelayBotDatabase
import com.example.data.repository.BotRepository
import com.example.engine.BotRuleEngine
import com.example.engine.DeviceControlExecutor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class RelayBotApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: RelayBotDatabase by lazy { RelayBotDatabase.getInstance(this) }
    val settingsStore: BotSettingsStore by lazy { BotSettingsStore(this) }
    val repository: BotRepository by lazy {
        BotRepository(
            ruleDao = database.botRuleDao(),
            logDao = database.executionLogDao(),
            noteDao = database.botNoteDao(),
            settingsStore = settingsStore
        )
    }
    val deviceExecutor: DeviceControlExecutor by lazy { DeviceControlExecutor(this) }
    val ruleEngine: BotRuleEngine by lazy { BotRuleEngine(repository, deviceExecutor) }

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            repository.ensureStarterRulesSeeded()
        }
    }
}
