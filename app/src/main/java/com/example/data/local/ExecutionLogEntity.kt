package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.model.ActionType
import com.example.data.model.LogSource
import com.example.data.model.LogStatus

@Entity(tableName = "execution_logs")
data class ExecutionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val ruleId: Long?,
    val ruleName: String,
    val actionType: String,
    val sender: String,
    val incomingMessage: String,
    val actionResult: String,
    val replySent: String,
    val source: String = LogSource.SANDBOX.name,
    val status: String = LogStatus.SUCCESS.name,
    val latencyMs: Long = 0L,
    val timestamp: Long = System.currentTimeMillis()
) {
    fun parsedActionType(): ActionType = ActionType.fromName(actionType)
    fun parsedSource(): LogSource = LogSource.fromName(source)
    fun parsedStatus(): LogStatus = LogStatus.fromName(status)
}
