package com.example.service

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.example.RelayBotApp
import com.example.data.model.LogSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class WhatsAppBotListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recentMessageHashes = ConcurrentHashMap<String, Long>()

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
        Log.i(TAG, "RelayBot NotificationListener connected")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
        Log.i(TAG, "RelayBot NotificationListener disconnected")
    }

    override fun onDestroy() {
        super.onDestroy()
        _isConnected.value = false
        serviceScope.cancel()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg != WHATSAPP_PKG && pkg != WHATSAPP_BUSINESS_PKG) return

        val notification = sbn.notification ?: return
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val replyAction = findReplyAction(notification) ?: return
        val extras = notification.extras ?: return

        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val rawText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (rawTitle.isEmpty() || rawText.isEmpty()) return

        // Detect WhatsApp group notifications (often formatted as "Group Name: Sender" or EXTRA_CONVERSATION_TITLE)
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
        val isGroup = !conversationTitle.isNullOrBlank() ||
            extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false) ||
            rawTitle.contains(": ")

        val sender = if (rawTitle.contains(": ")) {
            rawTitle.substringAfter(": ").trim().ifBlank { rawTitle }
        } else {
            rawTitle
        }

        // Deduplicate rapid notification updates for identical message payloads
        val dedupKey = "$pkg|$sender|$rawText"
        val now = System.currentTimeMillis()
        val lastSeen = recentMessageHashes[dedupKey] ?: 0L
        if (now - lastSeen < 3500L) return
        recentMessageHashes[dedupKey] = now
        if (recentMessageHashes.size > 100) {
            recentMessageHashes.entries.removeIf { now - it.value > 15_000L }
        }

        val app = application as? RelayBotApp ?: return

        serviceScope.launch {
            val settings = app.repository.getSettingsSnapshot()
            val isResume = rawText.lowercase().let {
                it == "/resume" || it.startsWith("/resume ") || it.startsWith("/resume#")
            }
            if (!settings.botEnabled && !isResume) return@launch
            if (pkg == WHATSAPP_PKG && !settings.watchWhatsApp) return@launch
            if (pkg == WHATSAPP_BUSINESS_PKG && !settings.watchWhatsAppBusiness) return@launch

            val source = if (pkg == WHATSAPP_BUSINESS_PKG) {
                LogSource.WHATSAPP_BUSINESS
            } else {
                LogSource.WHATSAPP
            }

            val outcome = app.ruleEngine.processIncomingMessage(
                sender = sender,
                messageText = rawText,
                isGroup = isGroup,
                source = source,
                bypassCooldown = false
            )

            if (outcome.matched && outcome.replyText.isNotBlank()) {
                sendQuickReply(replyAction, outcome.replyText)
            }
        }
    }

    private fun findReplyAction(notification: Notification): Notification.Action? {
        val actions = notification.actions ?: return null
        return actions.firstOrNull { action ->
            val inputs = action.remoteInputs
            inputs != null && inputs.isNotEmpty()
        }
    }

    private fun sendQuickReply(action: Notification.Action, replyText: String) {
        val remoteInputs = action.remoteInputs ?: return
        try {
            val replyIntent = Intent()
            val bundle = Bundle()
            for (input in remoteInputs) {
                bundle.putCharSequence(input.resultKey, replyText)
            }
            RemoteInput.addResultsToIntent(remoteInputs, replyIntent, bundle)
            action.actionIntent.send(applicationContext, 0, replyIntent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to dispatch WhatsApp quick-reply", e)
        }
    }

    companion object {
        private const val TAG = "RelayBotListener"
        const val WHATSAPP_PKG = "com.whatsapp"
        const val WHATSAPP_BUSINESS_PKG = "com.whatsapp.w4b"

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
    }
}
