package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.ActionType
import com.example.data.model.ChatScope
import com.example.data.model.MatchType

@Database(
    entities = [BotRuleEntity::class, ExecutionLogEntity::class, BotNoteEntity::class],
    version = 2,
    exportSchema = false
)
abstract class RelayBotDatabase : RoomDatabase() {
    abstract fun botRuleDao(): BotRuleDao
    abstract fun executionLogDao(): ExecutionLogDao
    abstract fun botNoteDao(): BotNoteDao

    companion object {
        @Volatile
        private var INSTANCE: RelayBotDatabase? = null

        fun getInstance(context: Context): RelayBotDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    RelayBotDatabase::class.java,
                    "relaybot_engine.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

object StarterRulesFactory {
    fun defaultRules(): List<BotRuleEntity> {
        val now = System.currentTimeMillis()
        return listOf(
            BotRuleEntity(
                name = "Device Status & Battery",
                triggerPattern = "/status",
                matchType = MatchType.COMMAND_PREFIX.name,
                actionType = ActionType.DEVICE_TELEMETRY.name,
                actionConfig = "FULL",
                replyTemplate = "RelayBot Status ({time})\n{action_result}",
                chatScope = ChatScope.ALL.name,
                requirePin = false,
                isEnabled = true,
                createdAt = now
            ),
            BotRuleEntity(
                name = "Remote Flashlight",
                triggerPattern = "/torch",
                matchType = MatchType.COMMAND_PREFIX.name,
                actionType = ActionType.TORCH_CONTROL.name,
                actionConfig = "TOGGLE",
                replyTemplate = "Flashlight updated: {action_result}",
                chatScope = ChatScope.DIRECT_ONLY.name,
                requirePin = false,
                isEnabled = true,
                createdAt = now + 1
            ),
            BotRuleEntity(
                name = "Phone Finder Buzz",
                triggerPattern = "/buzz",
                matchType = MatchType.COMMAND_PREFIX.name,
                actionType = ActionType.VIBRATE_ALERT.name,
                actionConfig = "SOS",
                replyTemplate = "Haptic signal sent: {action_result}",
                chatScope = ChatScope.DIRECT_ONLY.name,
                requirePin = false,
                isEnabled = true,
                createdAt = now + 2
            ),
            BotRuleEntity(
                name = "Audio & Finder Ring",
                triggerPattern = "/audio",
                matchType = MatchType.COMMAND_PREFIX.name,
                actionType = ActionType.AUDIO_CONTROL.name,
                actionConfig = "RING_FINDER",
                replyTemplate = "Audio control executed: {action_result}",
                chatScope = ChatScope.DIRECT_ONLY.name,
                requirePin = false,
                isEnabled = true,
                createdAt = now + 3
            ),
            BotRuleEntity(
                name = "Smart Webhook / IoT Relay",
                triggerPattern = "/webhook",
                matchType = MatchType.COMMAND_PREFIX.name,
                actionType = ActionType.HTTP_WEBHOOK.name,
                actionConfig = "POST",
                webhookUrl = "https://httpbin.org/post",
                webhookHeaders = "Content-Type: application/json",
                webhookBody = "{\"source\":\"RelayBot\",\"sender\":\"{sender}\",\"command\":\"{arg}\",\"battery\":\"{battery}\"}",
                replyTemplate = "Webhook dispatched -> {action_result}",
                chatScope = ChatScope.ALL.name,
                requirePin = false,
                isEnabled = true,
                createdAt = now + 4
            ),
            BotRuleEntity(
                name = "Bot Command Directory",
                triggerPattern = "/help",
                matchType = MatchType.COMMAND_PREFIX.name,
                actionType = ActionType.COMMAND_MENU.name,
                actionConfig = "",
                replyTemplate = "RelayBot Active Commands:\n{action_result}",
                chatScope = ChatScope.ALL.name,
                requirePin = false,
                isEnabled = true,
                createdAt = now + 5
            ),
            BotRuleEntity(
                name = "Away Auto-Responder",
                triggerPattern = "urgent",
                matchType = MatchType.CONTAINS.name,
                actionType = ActionType.AUTO_REPLY.name,
                actionConfig = "",
                replyTemplate = "Hi {sender}, I saw your urgent message at {time}. Phone battery is {battery} ({network}) — I will reply shortly.",
                chatScope = ChatScope.DIRECT_ONLY.name,
                requirePin = false,
                isEnabled = false,
                createdAt = now + 6
            )
        )
    }
}
