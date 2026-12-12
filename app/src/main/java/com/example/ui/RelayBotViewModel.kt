package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.RelayBotApp
import com.example.data.local.BotRuleEntity
import com.example.data.local.ExecutionLogEntity
import com.example.data.model.ActionType
import com.example.data.model.BotSettings
import com.example.data.model.DeviceTelemetry
import com.example.data.model.LogSource
import com.example.data.model.LogStatus
import com.example.data.model.RuleCategory
import com.example.data.model.SystemStatusSnapshot
import com.example.data.repository.BotRepository
import com.example.engine.BotRuleEngine
import com.example.engine.DeviceControlExecutor
import com.example.service.WhatsAppBotListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RelayTab(val route: String) {
    HUB("hub"),
    RULES("rules"),
    CONSOLE("console"),
    SETTINGS("settings")
}

enum class LogFilter(val label: String) {
    ALL("All"),
    LIVE("WhatsApp"),
    SANDBOX("Sandbox"),
    ISSUES("Alerts")
}

data class SandboxTurn(
    val id: Long,
    val sender: String,
    val incomingMessage: String,
    val matchedRuleName: String?,
    val actionSummary: String,
    val botReply: String,
    val status: LogStatus,
    val latencyMs: Long,
    val timestamp: Long = System.currentTimeMillis()
)

data class RelayBotUiState(
    val selectedTab: RelayTab = RelayTab.HUB,
    val rules: List<BotRuleEntity> = emptyList(),
    val logs: List<ExecutionLogEntity> = emptyList(),
    val settings: BotSettings = BotSettings(),
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    val systemStatus: SystemStatusSnapshot = SystemStatusSnapshot(),
    val selectedRuleCategory: RuleCategory = RuleCategory.ALL,
    val selectedLogFilter: LogFilter = LogFilter.ALL,
    val isEditorOpen: Boolean = false,
    val editingRule: BotRuleEntity? = null,
    val showDirectWhatsAppDialog: Boolean = false,
    val sandboxTurns: List<SandboxTurn> = emptyList(),
    val isSandboxRunning: Boolean = false,
    val snackbarMessage: String? = null
) {
    val activeRulesCount: Int get() = rules.count { it.isEnabled }
    val totalExecutionsCount: Int get() = rules.sumOf { it.hitCount }
    val webhookExecutionsCount: Int
        get() = logs.count { it.parsedActionType() == ActionType.HTTP_WEBHOOK }
}

private data class LocalUiState(
    val selectedTab: RelayTab = RelayTab.HUB,
    val selectedRuleCategory: RuleCategory = RuleCategory.ALL,
    val selectedLogFilter: LogFilter = LogFilter.ALL,
    val isEditorOpen: Boolean = false,
    val editingRule: BotRuleEntity? = null,
    val showDirectWhatsAppDialog: Boolean = false,
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    val systemStatus: SystemStatusSnapshot = SystemStatusSnapshot(),
    val sandboxTurns: List<SandboxTurn> = emptyList(),
    val isSandboxRunning: Boolean = false,
    val snackbarMessage: String? = null
)

class RelayBotViewModel(
    private val repository: BotRepository,
    private val deviceExecutor: DeviceControlExecutor,
    private val ruleEngine: BotRuleEngine
) : ViewModel() {

    private val localState = MutableStateFlow(LocalUiState())

    val uiState: StateFlow<RelayBotUiState> = combine(
        repository.rules,
        repository.logs,
        repository.settings,
        WhatsAppBotListenerService.isConnected,
        localState
    ) { rules, logs, settings, listenerConnected, local ->
        RelayBotUiState(
            selectedTab = local.selectedTab,
            rules = rules,
            logs = logs,
            settings = settings,
            telemetry = local.telemetry,
            systemStatus = local.systemStatus.copy(listenerConnected = listenerConnected),
            selectedRuleCategory = local.selectedRuleCategory,
            selectedLogFilter = local.selectedLogFilter,
            isEditorOpen = local.isEditorOpen,
            editingRule = local.editingRule,
            showDirectWhatsAppDialog = local.showDirectWhatsAppDialog,
            sandboxTurns = local.sandboxTurns,
            isSandboxRunning = local.isSandboxRunning,
            snackbarMessage = local.snackbarMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = RelayBotUiState()
    )

    init {
        viewModelScope.launch {
            repository.ensureStarterRulesSeeded()
        }
        refreshSystemAndTelemetry()
    }

    fun refreshSystemAndTelemetry() {
        val telemetry = deviceExecutor.readTelemetry()
        val connected = WhatsAppBotListenerService.isConnected.value
        val status = deviceExecutor.checkSystemStatus(connected)
        localState.update { it.copy(telemetry = telemetry, systemStatus = status) }
    }

    fun selectTab(tab: RelayTab) {
        localState.update { it.copy(selectedTab = tab, isEditorOpen = false) }
        if (tab == RelayTab.HUB || tab == RelayTab.SETTINGS) {
            refreshSystemAndTelemetry()
        }
    }

    fun selectRuleCategory(category: RuleCategory) {
        localState.update { it.copy(selectedRuleCategory = category) }
    }

    fun selectLogFilter(filter: LogFilter) {
        localState.update { it.copy(selectedLogFilter = filter) }
    }

    fun openCreateRule() {
        localState.update { it.copy(isEditorOpen = true, editingRule = null) }
    }

    fun openEditRule(rule: BotRuleEntity) {
        localState.update { it.copy(isEditorOpen = true, editingRule = rule) }
    }

    fun closeRuleEditor() {
        localState.update { it.copy(isEditorOpen = false, editingRule = null) }
    }

    fun setDirectWhatsAppDialog(show: Boolean) {
        localState.update { it.copy(showDirectWhatsAppDialog = show) }
    }

    fun clearSnackbar() {
        localState.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(message: String) {
        localState.update { it.copy(snackbarMessage = message) }
    }

    fun saveRule(rule: BotRuleEntity) {
        viewModelScope.launch {
            repository.saveRule(rule)
            localState.update {
                it.copy(
                    isEditorOpen = false,
                    editingRule = null,
                    snackbarMessage = "Rule '${rule.name}' saved"
                )
            }
        }
    }

    fun toggleRuleEnabled(rule: BotRuleEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.setRuleEnabled(rule.id, enabled)
        }
    }

    fun deleteRule(rule: BotRuleEntity) {
        viewModelScope.launch {
            repository.deleteRule(rule.id)
            localState.update {
                it.copy(
                    isEditorOpen = false,
                    editingRule = null,
                    snackbarMessage = "Deleted '${rule.name}'"
                )
            }
        }
    }

    fun runSandboxCommand(sender: String, message: String, isGroup: Boolean) {
        val cleanMsg = message.trim()
        if (cleanMsg.isEmpty()) return
        val cleanSender = sender.trim().ifBlank { "Admin" }

        viewModelScope.launch {
            localState.update { it.copy(isSandboxRunning = true) }
            val outcome = ruleEngine.processIncomingMessage(
                sender = cleanSender,
                messageText = cleanMsg,
                isGroup = isGroup,
                source = LogSource.SANDBOX,
                bypassCooldown = true
            )
            val turn = if (outcome.matched) {
                SandboxTurn(
                    id = System.nanoTime(),
                    sender = cleanSender,
                    incomingMessage = cleanMsg,
                    matchedRuleName = outcome.ruleName,
                    actionSummary = outcome.actionSummary,
                    botReply = outcome.replyText,
                    status = outcome.status,
                    latencyMs = outcome.latencyMs
                )
            } else {
                SandboxTurn(
                    id = System.nanoTime(),
                    sender = cleanSender,
                    incomingMessage = cleanMsg,
                    matchedRuleName = null,
                    actionSummary = "No active rule matched this message",
                    botReply = "No rule triggered. Enable a matching rule or type /help.",
                    status = LogStatus.BLOCKED_FILTER,
                    latencyMs = outcome.latencyMs
                )
            }

            val updatedTelemetry = deviceExecutor.readTelemetry()
            localState.update { state ->
                state.copy(
                    isSandboxRunning = false,
                    telemetry = updatedTelemetry,
                    sandboxTurns = (listOf(turn) + state.sandboxTurns).take(20)
                )
            }
        }
    }

    fun triggerQuickRuleFromHub(rule: BotRuleEntity) {
        viewModelScope.launch {
            val sampleCommand = if (rule.requirePin) {
                "${rule.triggerPattern} #${uiState.value.settings.securityPin}"
            } else {
                rule.triggerPattern
            }
            val outcome = ruleEngine.processIncomingMessage(
                sender = "QuickDeck",
                messageText = sampleCommand,
                isGroup = false,
                source = LogSource.SANDBOX,
                bypassCooldown = true
            )
            val telemetry = deviceExecutor.readTelemetry()
            val notice = if (outcome.matched) {
                "${rule.name}: ${outcome.actionSummary}"
            } else {
                "Enable '${rule.name}' first to trigger it"
            }
            localState.update {
                it.copy(
                    telemetry = telemetry,
                    snackbarMessage = notice
                )
            }
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            repository.clearLogs()
            localState.update {
                it.copy(
                    sandboxTurns = emptyList(),
                    snackbarMessage = "Execution logs cleared"
                )
            }
        }
    }

    fun setBotEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setBotEnabled(enabled) }
    }

    fun setWatchWhatsApp(enabled: Boolean) {
        viewModelScope.launch { repository.setWatchWhatsApp(enabled) }
    }

    fun setWatchWhatsAppBusiness(enabled: Boolean) {
        viewModelScope.launch { repository.setWatchWhatsAppBusiness(enabled) }
    }

    fun setAllowGroupsMaster(enabled: Boolean) {
        viewModelScope.launch { repository.setAllowGroupsMaster(enabled) }
    }

    fun setSecurityPin(pin: String) {
        viewModelScope.launch {
            repository.setSecurityPin(pin)
            localState.update { it.copy(snackbarMessage = "Security PIN updated") }
        }
    }

    fun setCooldownSeconds(seconds: Int) {
        viewModelScope.launch { repository.setCooldownSeconds(seconds) }
    }

    fun setDarkTheme(dark: Boolean) {
        viewModelScope.launch { repository.setDarkTheme(dark) }
    }

    fun restoreStarterRules() {
        viewModelScope.launch {
            repository.restoreStarterRules()
            localState.update { it.copy(snackbarMessage = "Starter automation rules restored") }
        }
    }

    fun openNotificationListenerSettings() {
        deviceExecutor.launchNotificationListenerSettings()
    }

    fun openDndPolicySettings() {
        deviceExecutor.launchDndPolicySettings()
    }

    fun launchDirectWhatsApp(phone: String, message: String) {
        val currentSettings = uiState.value.settings
        val preferBusiness = !currentSettings.watchWhatsApp && currentSettings.watchWhatsAppBusiness
        val result = deviceExecutor.openDirectWhatsApp(phone, message, preferBusiness)
        localState.update {
            it.copy(
                showDirectWhatsAppDialog = false,
                snackbarMessage = result.fold(
                    onSuccess = { msg -> msg },
                    onFailure = { err -> err.message ?: "WhatsApp app not found" }
                )
            )
        }
    }

    class Factory(private val app: RelayBotApp) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return RelayBotViewModel(
                repository = app.repository,
                deviceExecutor = app.deviceExecutor,
                ruleEngine = app.ruleEngine
            ) as T
        }
    }
}
