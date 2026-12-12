package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.ActionType
import com.example.data.model.ChatScope
import com.example.data.model.MatchType

@Entity(tableName = "bot_rules")
data class BotRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val triggerPattern: String,
    val matchType: String = MatchType.COMMAND_PREFIX.name,
    val actionType: String = ActionType.AUTO_REPLY.name,
    val actionConfig: String = "",
    val webhookUrl: String = "",
    val webhookHeaders: String = "",
    val webhookBody: String = "",
    val replyTemplate: String = "",
    val chatScope: String = ChatScope.ALL.name,
    val allowedSenders: String = "",
    val requirePin: Boolean = false,
    val isEnabled: Boolean = true,
    val hitCount: Int = 0,
    val lastTriggeredAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun parsedMatchType(): MatchType =
        MatchType.entries.firstOrNull { it.name == matchType } ?: MatchType.COMMAND_PREFIX

    fun parsedActionType(): ActionType = ActionType.fromName(actionType)

    fun parsedChatScope(): ChatScope =
        ChatScope.entries.firstOrNull { it.name == chatScope } ?: ChatScope.ALL
}
