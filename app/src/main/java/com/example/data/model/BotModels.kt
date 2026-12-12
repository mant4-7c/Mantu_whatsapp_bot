package com.example.data.model

enum class RuleCategory(val label: String) {
    ALL("All"),
    DEVICE("Device"),
    WEBHOOK("Webhook"),
    TELEMETRY("Telemetry"),
    AUTO_REPLY("Reply")
}

enum class MatchType(val label: String, val hint: String) {
    COMMAND_PREFIX("Command Prefix", "Matches messages starting with trigger (e.g. /torch on)"),
    EXACT("Exact Match", "Matches message exactly (case-insensitive)"),
    CONTAINS("Contains", "Matches when message contains trigger text"),
    REGEX("Regex Pattern", "Advanced regular expression matching"),
    ANY("Any Message", "Triggers on every incoming message (fallback)")
}

enum class ChatScope(val label: String) {
    ALL("All Chats"),
    DIRECT_ONLY("Direct Only"),
    GROUPS_ONLY("Groups Only")
}

enum class ActionType(
    val label: String,
    val category: RuleCategory,
    val shortTag: String,
    val description: String
) {
    DEVICE_TELEMETRY(
        label = "Device Telemetry",
        category = RuleCategory.TELEMETRY,
        shortTag = "TELEMETRY",
        description = "Reads real battery, RAM, storage & network status and replies"
    ),
    TORCH_CONTROL(
        label = "Flashlight Control",
        category = RuleCategory.DEVICE,
        shortTag = "TORCH",
        description = "Turns phone camera LED flashlight ON, OFF, or TOGGLE"
    ),
    AUDIO_CONTROL(
        label = "Audio & Ringer",
        category = RuleCategory.DEVICE,
        shortTag = "AUDIO",
        description = "Controls ringer mode, media volume, or rings phone finder tone"
    ),
    VIBRATE_ALERT(
        label = "Haptic / Buzz Alert",
        category = RuleCategory.DEVICE,
        shortTag = "BUZZ",
        description = "Triggers real vibration pattern (SOS, Pulse, or Long)"
    ),
    HTTP_WEBHOOK(
        label = "HTTP Webhook / IoT",
        category = RuleCategory.WEBHOOK,
        shortTag = "WEBHOOK",
        description = "Sends real HTTP GET/POST to Home Assistant, n8n, IFTTT, or any API"
    ),
    AUTO_REPLY(
        label = "Smart Auto-Reply",
        category = RuleCategory.AUTO_REPLY,
        shortTag = "REPLY",
        description = "Replies automatically with dynamic template variables"
    ),
    COMMAND_MENU(
        label = "Command Help Menu",
        category = RuleCategory.AUTO_REPLY,
        shortTag = "HELP",
        description = "Auto-lists all active bot commands back to the sender"
    );

    companion object {
        fun fromName(name: String): ActionType =
            entries.firstOrNull { it.name == name } ?: AUTO_REPLY
    }
}

enum class LogSource(val label: String) {
    WHATSAPP("WhatsApp"),
    WHATSAPP_BUSINESS("WA Business"),
    SANDBOX("Sandbox");

    companion object {
        fun fromName(name: String): LogSource =
            entries.firstOrNull { it.name == name } ?: SANDBOX
    }
}

enum class LogStatus(val label: String) {
    SUCCESS("Executed"),
    ERROR("Error"),
    BLOCKED_PIN("PIN Required"),
    BLOCKED_FILTER("Filtered");

    companion object {
        fun fromName(name: String): LogStatus =
            entries.firstOrNull { it.name == name } ?: SUCCESS
    }
}

data class BotSettings(
    val botEnabled: Boolean = true,
    val watchWhatsApp: Boolean = true,
    val watchWhatsAppBusiness: Boolean = true,
    val allowGroupsMaster: Boolean = false,
    val securityPin: String = "1234",
    val cooldownSeconds: Int = 3,
    val darkTheme: Boolean = true
)

data class DeviceTelemetry(
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val batteryTempC: Float = 0f,
    val networkSummary: String = "Unknown",
    val ringerModeLabel: String = "Normal",
    val mediaVolumePercent: Int = 0,
    val availableRamMb: Long = 0L,
    val totalRamMb: Long = 0L,
    val freeStorageGb: Float = 0f,
    val torchAvailable: Boolean = false,
    val torchActive: Boolean = false,
    val deviceModel: String = ""
)

data class SystemStatusSnapshot(
    val notificationAccessGranted: Boolean = false,
    val dndPolicyGranted: Boolean = false,
    val whatsAppInstalled: Boolean = false,
    val whatsAppBusinessInstalled: Boolean = false,
    val listenerConnected: Boolean = false
)
