package com.example.engine

import com.example.data.local.BotRuleEntity
import com.example.data.local.ExecutionLogEntity
import com.example.data.model.ActionType
import com.example.data.model.BotSettings
import com.example.data.model.ChatScope
import com.example.data.model.LogSource
import com.example.data.model.LogStatus
import com.example.data.model.MatchType
import com.example.data.repository.BotRepository
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class BotExecutionOutcome(
    val matched: Boolean,
    val ruleName: String = "",
    val actionSummary: String = "",
    val replyText: String = "",
    val status: LogStatus = LogStatus.SUCCESS,
    val latencyMs: Long = 0L
)

class BotRuleEngine(
    private val repository: BotRepository,
    private val deviceExecutor: DeviceControlExecutor
) {
    private val cooldownMap = ConcurrentHashMap<String, Long>()
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    suspend fun processIncomingMessage(
        sender: String,
        messageText: String,
        isGroup: Boolean,
        source: LogSource,
        bypassCooldown: Boolean = false
    ): BotExecutionOutcome {
        val startMs = System.currentTimeMillis()
        val settings = repository.getSettingsSnapshot()
        val trimmedMsg = messageText.trim()
        if (trimmedMsg.isEmpty()) return BotExecutionOutcome(matched = false)

        val lower = trimmedMsg.lowercase(Locale.US)

        // Allow /resume even when bot is paused so user never needs to open the app
        val isResumeCmd = lower == "/resume" || lower.startsWith("/resume ") || lower.startsWith("/resume#")
        if (!settings.botEnabled && !isResumeCmd && source != LogSource.SANDBOX) {
            return BotExecutionOutcome(matched = false)
        }

        if (isGroup && !settings.allowGroupsMaster && source != LogSource.SANDBOX) {
            return BotExecutionOutcome(matched = false)
        }

        // 1. Check built-in WhatsApp Chat-OS commands (manage everything inside WhatsApp!)
        val builtInOutcome = tryHandleBuiltInChatCommand(
            sender = sender,
            rawMessage = trimmedMsg,
            settings = settings,
            source = source,
            startMs = startMs
        )
        if (builtInOutcome != null) {
            return builtInOutcome
        }

        // 2. Evaluate user-defined & starter automation rules stored in Room
        val activeRules = repository.getEnabledRulesSnapshot()
        if (activeRules.isEmpty()) {
            return BotExecutionOutcome(matched = false)
        }

        var matchedRule: BotRuleEntity? = null
        var extractedArg = ""

        for (rule in activeRules) {
            if (!matchesScope(rule.parsedChatScope(), isGroup)) continue
            if (!matchesSender(rule.allowedSenders, sender)) continue

            val matchResult = evaluateTrigger(rule, trimmedMsg)
            if (matchResult.first) {
                matchedRule = rule
                extractedArg = matchResult.second
                break
            }
        }

        val rule = matchedRule ?: return BotExecutionOutcome(matched = false)

        // Anti-loop cooldown protection for live WhatsApp messages
        if (!bypassCooldown && settings.cooldownSeconds > 0) {
            val key = "${sender.lowercase(Locale.US)}::${rule.id}"
            val lastRun = cooldownMap[key] ?: 0L
            val now = System.currentTimeMillis()
            if (now - lastRun < settings.cooldownSeconds * 1000L) {
                return BotExecutionOutcome(matched = false)
            }
            cooldownMap[key] = now
        }

        // Security PIN validation when required
        var cleanArg = extractedArg
        if (rule.requirePin) {
            val pinCheck = verifyAndStripPin(trimmedMsg, extractedArg, settings.securityPin)
            if (!pinCheck.first) {
                val elapsed = System.currentTimeMillis() - startMs
                val deniedReply = "PIN required for '${rule.name}'. Append #PIN to execute."
                repository.appendLog(
                    ExecutionLogEntity(
                        ruleId = rule.id,
                        ruleName = rule.name,
                        actionType = rule.actionType,
                        sender = sender,
                        incomingMessage = trimmedMsg,
                        actionResult = "Blocked: missing or invalid security PIN",
                        replySent = deniedReply,
                        source = source.name,
                        status = LogStatus.BLOCKED_PIN.name,
                        latencyMs = elapsed
                    )
                )
                return BotExecutionOutcome(
                    matched = true,
                    ruleName = rule.name,
                    actionSummary = "Blocked: Security PIN required",
                    replyText = deniedReply,
                    status = LogStatus.BLOCKED_PIN,
                    latencyMs = elapsed
                )
            }
            cleanArg = pinCheck.second
        }

        val telemetry = deviceExecutor.readTelemetry()
        val actionType = rule.parsedActionType()

        val executionResult: Result<String> = when (actionType) {
            ActionType.DEVICE_TELEMETRY -> {
                Result.success(deviceExecutor.formatTelemetryReport(telemetry))
            }
            ActionType.TORCH_CONTROL -> {
                deviceExecutor.executeTorch(rule.actionConfig, cleanArg)
            }
            ActionType.AUDIO_CONTROL -> {
                deviceExecutor.executeAudio(rule.actionConfig, cleanArg)
            }
            ActionType.VIBRATE_ALERT -> {
                deviceExecutor.executeVibrate(rule.actionConfig, cleanArg)
            }
            ActionType.HTTP_WEBHOOK -> {
                val renderedUrl = renderTemplate(
                    template = rule.webhookUrl,
                    sender = sender,
                    message = trimmedMsg,
                    arg = cleanArg,
                    battery = "${telemetry.batteryPercent}%",
                    network = telemetry.networkSummary,
                    actionResult = ""
                )
                val renderedBody = renderTemplate(
                    template = rule.webhookBody.ifBlank {
                        "{\"sender\":\"{sender}\",\"message\":\"{message}\",\"arg\":\"{arg}\"}"
                    },
                    sender = sender,
                    message = trimmedMsg,
                    arg = cleanArg,
                    battery = "${telemetry.batteryPercent}%",
                    network = telemetry.networkSummary,
                    actionResult = ""
                )
                deviceExecutor.executeWebhook(
                    urlRaw = renderedUrl,
                    methodRaw = rule.actionConfig.ifBlank { "POST" },
                    headersRaw = rule.webhookHeaders,
                    bodyRendered = renderedBody
                )
            }
            ActionType.COMMAND_MENU -> {
                Result.success(buildFullWhatsAppMenu(activeRules, settings))
            }
            ActionType.AUTO_REPLY -> {
                Result.success("Auto-reply dispatched")
            }
        }

        val actionSummary = executionResult.fold(
            onSuccess = { it },
            onFailure = { it.message ?: "Action failed" }
        )
        val status = if (executionResult.isSuccess) LogStatus.SUCCESS else LogStatus.ERROR

        val replyTemplate = rule.replyTemplate.ifBlank {
            if (executionResult.isSuccess) "{action_result}" else "Error: {action_result}"
        }
        val renderedReply = renderTemplate(
            template = replyTemplate,
            sender = sender,
            message = trimmedMsg,
            arg = cleanArg,
            battery = "${telemetry.batteryPercent}%",
            network = telemetry.networkSummary,
            actionResult = actionSummary
        )

        val elapsed = System.currentTimeMillis() - startMs
        repository.recordHit(rule.id)
        repository.appendLog(
            ExecutionLogEntity(
                ruleId = rule.id,
                ruleName = rule.name,
                actionType = rule.actionType,
                sender = sender,
                incomingMessage = trimmedMsg,
                actionResult = actionSummary,
                replySent = renderedReply,
                source = source.name,
                status = status.name,
                latencyMs = elapsed
            )
        )

        return BotExecutionOutcome(
            matched = true,
            ruleName = rule.name,
            actionSummary = actionSummary,
            replyText = renderedReply,
            status = status,
            latencyMs = elapsed
        )
    }

    private suspend fun tryHandleBuiltInChatCommand(
        sender: String,
        rawMessage: String,
        settings: BotSettings,
        source: LogSource,
        startMs: Long
    ): BotExecutionOutcome? {
        if (!rawMessage.startsWith("/")) return null
        val firstSpace = rawMessage.indexOf(' ')
        val cmd = (if (firstSpace == -1) rawMessage else rawMessage.substring(0, firstSpace))
            .lowercase(Locale.US)
        val arg = if (firstSpace == -1) "" else rawMessage.substring(firstSpace + 1).trim()

        suspend fun finish(
            ruleName: String,
            actionType: ActionType,
            summary: String,
            reply: String,
            status: LogStatus = LogStatus.SUCCESS
        ): BotExecutionOutcome {
            val elapsed = System.currentTimeMillis() - startMs
            repository.appendLog(
                ExecutionLogEntity(
                    ruleId = null,
                    ruleName = ruleName,
                    actionType = actionType.name,
                    sender = sender,
                    incomingMessage = rawMessage,
                    actionResult = summary,
                    replySent = reply,
                    source = source.name,
                    status = status.name,
                    latencyMs = elapsed
                )
            )
            return BotExecutionOutcome(
                matched = true,
                ruleName = ruleName,
                actionSummary = summary,
                replyText = reply,
                status = status,
                latencyMs = elapsed
            )
        }

        return when (cmd) {
            "/menu", "/help", "/start" -> {
                val rules = repository.getEnabledRulesSnapshot()
                val menu = buildFullWhatsAppMenu(rules, settings)
                finish("WhatsApp Menu", ActionType.COMMAND_MENU, "Sent full WhatsApp command menu", menu)
            }

            "/battery" -> {
                val report = deviceExecutor.formatTelemetryReport()
                finish("Device Battery", ActionType.DEVICE_TELEMETRY, "Read telemetry", "RelayBot Status (${timeFormat.format(Date())})\n$report")
            }

            "/ring", "/find" -> {
                val res = deviceExecutor.executeAudio("RING_FINDER", "")
                val msg = res.fold({ it }, { it.message ?: "Error" })
                val st = if (res.isSuccess) LogStatus.SUCCESS else LogStatus.ERROR
                finish("Phone Finder Ring", ActionType.AUDIO_CONTROL, msg, "Finder: $msg", st)
            }

            "/mute", "/max", "/silent", "/vibrate", "/normal" -> {
                val mode = cmd.removePrefix("/")
                val res = deviceExecutor.executeAudio(mode, mode)
                val msg = res.fold({ it }, { it.message ?: "Error" })
                val st = if (res.isSuccess) LogStatus.SUCCESS else LogStatus.ERROR
                finish("Audio Control", ActionType.AUDIO_CONTROL, msg, "Audio: $msg", st)
            }

            "/vol", "/volume" -> {
                val level = arg.filter { it.isDigit() }
                if (level.isEmpty()) {
                    finish("Volume Control", ActionType.AUDIO_CONTROL, "Missing level", "Usage: /vol 0-100 (example: /vol 60)", LogStatus.ERROR)
                } else {
                    val res = deviceExecutor.executeAudio(level, level)
                    val msg = res.fold({ it }, { it.message ?: "Error" })
                    val st = if (res.isSuccess) LogStatus.SUCCESS else LogStatus.ERROR
                    finish("Volume Control", ActionType.AUDIO_CONTROL, msg, "Audio: $msg", st)
                }
            }

            "/http", "/get" -> {
                if (arg.isBlank()) {
                    finish("HTTP GET", ActionType.HTTP_WEBHOOK, "Missing URL", "Usage: /http https://example.com/api", LogStatus.ERROR)
                } else {
                    val res = deviceExecutor.executeWebhook(arg, "GET", "", "")
                    val msg = res.fold({ it }, { it.message ?: "HTTP failed" })
                    val st = if (res.isSuccess) LogStatus.SUCCESS else LogStatus.ERROR
                    finish("HTTP GET", ActionType.HTTP_WEBHOOK, msg, "Webhook GET -> $msg", st)
                }
            }

            "/post" -> {
                val parts = arg.split(" ", limit = 2)
                val url = parts.getOrNull(0)?.trim().orEmpty()
                val body = parts.getOrNull(1)?.trim().orEmpty()
                    .ifBlank { "{\"source\":\"WhatsApp\",\"sender\":\"$sender\"}" }
                if (url.isBlank()) {
                    finish("HTTP POST", ActionType.HTTP_WEBHOOK, "Missing URL", "Usage: /post https://api.url {\"key\":\"val\"}", LogStatus.ERROR)
                } else {
                    val res = deviceExecutor.executeWebhook(url, "POST", "Content-Type: application/json", body)
                    val msg = res.fold({ it }, { it.message ?: "HTTP failed" })
                    val st = if (res.isSuccess) LogStatus.SUCCESS else LogStatus.ERROR
                    finish("HTTP POST", ActionType.HTTP_WEBHOOK, msg, "Webhook POST -> $msg", st)
                }
            }

            "/add" -> {
                val sepIdx = arg.indexOf('=')
                if (sepIdx <= 0 || sepIdx >= arg.length - 1) {
                    finish(
                        "Add Rule",
                        ActionType.AUTO_REPLY,
                        "Invalid syntax",
                        "Usage: /add <trigger> = <reply>\nExample: /add price = Our plan is Rs 499/mo",
                        LogStatus.ERROR
                    )
                } else {
                    val trigger = arg.substring(0, sepIdx).trim()
                    val reply = arg.substring(sepIdx + 1).trim()
                    val matchType = if (trigger.startsWith("/")) MatchType.COMMAND_PREFIX else MatchType.CONTAINS
                    val newId = repository.saveRule(
                        BotRuleEntity(
                            name = "WA Rule: $trigger",
                            triggerPattern = trigger,
                            matchType = matchType.name,
                            actionType = ActionType.AUTO_REPLY.name,
                            replyTemplate = reply,
                            chatScope = ChatScope.ALL.name,
                            isEnabled = true
                        )
                    )
                    finish(
                        "Add Rule",
                        ActionType.AUTO_REPLY,
                        "Created rule #$newId ($trigger)",
                        "Saved rule #$newId!\nTrigger: $trigger\nReply: $reply"
                    )
                }
            }

            "/addhook" -> {
                val sepIdx = arg.indexOf('=')
                if (sepIdx <= 0 || sepIdx >= arg.length - 1) {
                    finish(
                        "Add Webhook Rule",
                        ActionType.HTTP_WEBHOOK,
                        "Invalid syntax",
                        "Usage: /addhook </cmd> = <https://url>\nExample: /addhook /light = https://maker.ifttt.com/...",
                        LogStatus.ERROR
                    )
                } else {
                    val trigger = arg.substring(0, sepIdx).trim()
                    val url = arg.substring(sepIdx + 1).trim()
                    val newId = repository.saveRule(
                        BotRuleEntity(
                            name = "Hook: $trigger",
                            triggerPattern = trigger,
                            matchType = MatchType.COMMAND_PREFIX.name,
                            actionType = ActionType.HTTP_WEBHOOK.name,
                            actionConfig = "POST",
                            webhookUrl = url,
                            webhookHeaders = "Content-Type: application/json",
                            webhookBody = "{\"sender\":\"{sender}\",\"command\":\"{arg}\",\"battery\":\"{battery}\"}",
                            replyTemplate = "Webhook $trigger -> {action_result}",
                            chatScope = ChatScope.ALL.name,
                            isEnabled = true
                        )
                    )
                    finish(
                        "Add Webhook Rule",
                        ActionType.HTTP_WEBHOOK,
                        "Created webhook #$newId ($trigger)",
                        "Saved webhook rule #$newId!\nSend '$trigger' anytime to call:\n$url"
                    )
                }
            }

            "/rules" -> {
                val all = repository.getAllRulesSnapshot()
                val text = if (all.isEmpty()) {
                    "No rules saved yet. Use /add trigger = reply"
                } else {
                    buildString {
                        append("RelayBot Rules (${all.size}):\n")
                        all.forEach { r ->
                            val stateTag = if (r.isEnabled) "ON" else "OFF"
                            append("#${r.id} [$stateTag] ${r.triggerPattern} -> ${r.name}\n")
                        }
                        append("\nManage: /enable <id>, /disable <id>, /delete <id>")
                    }.trim()
                }
                finish("List Rules", ActionType.COMMAND_MENU, "Listed ${all.size} rules", text)
            }

            "/enable", "/disable" -> {
                val enable = cmd == "/enable"
                val target = findRuleByIdOrTrigger(arg)
                if (target == null) {
                    finish("Toggle Rule", ActionType.AUTO_REPLY, "Rule not found", "Rule '$arg' not found. Send /rules to see IDs.", LogStatus.ERROR)
                } else {
                    repository.setRuleEnabled(target.id, enable)
                    val label = if (enable) "ENABLED" else "DISABLED"
                    finish("Toggle Rule", ActionType.AUTO_REPLY, "$label #${target.id}", "Rule #${target.id} (${target.triggerPattern}) is now $label.")
                }
            }

            "/delete", "/del" -> {
                val target = findRuleByIdOrTrigger(arg)
                if (target == null) {
                    finish("Delete Rule", ActionType.AUTO_REPLY, "Rule not found", "Rule '$arg' not found. Send /rules to see IDs.", LogStatus.ERROR)
                } else {
                    repository.deleteRule(target.id)
                    finish("Delete Rule", ActionType.AUTO_REPLY, "Deleted #${target.id}", "Deleted rule #${target.id} (${target.triggerPattern}).")
                }
            }

            "/pause" -> {
                repository.setBotEnabled(false)
                finish("Pause Bot", ActionType.AUTO_REPLY, "Bot paused via WhatsApp", "RelayBot is now PAUSED. Send /resume anytime in WhatsApp to wake it back up.")
            }

            "/resume" -> {
                repository.setBotEnabled(true)
                finish("Resume Bot", ActionType.AUTO_REPLY, "Bot resumed via WhatsApp", "RelayBot is ACTIVE again! Send /menu for all commands.")
            }

            "/groups" -> {
                val on = arg.equals("on", ignoreCase = true)
                val off = arg.equals("off", ignoreCase = true)
                if (!on && !off) {
                    val cur = if (settings.allowGroupsMaster) "ON" else "OFF"
                    finish("Group Setting", ActionType.AUTO_REPLY, "Groups currently $cur", "Group replies are currently $cur. Use /groups on or /groups off.")
                } else {
                    repository.setAllowGroupsMaster(on)
                    finish("Group Setting", ActionType.AUTO_REPLY, "Groups set to ${if (on) "ON" else "OFF"}", "WhatsApp group automation is now ${if (on) "ENABLED" else "DISABLED"}.")
                }
            }

            "/setpin" -> {
                val digits = arg.filter { it.isDigit() }
                if (digits.length !in 4..8) {
                    finish("Update PIN", ActionType.AUTO_REPLY, "Invalid PIN", "Usage: /setpin 1234 (4 to 8 digits)", LogStatus.ERROR)
                } else {
                    repository.setSecurityPin(digits)
                    finish("Update PIN", ActionType.AUTO_REPLY, "Security PIN updated", "Security PIN updated successfully.")
                }
            }

            "/logs" -> {
                val recent = repository.getRecentLogsSnapshot(5)
                val body = if (recent.isEmpty()) {
                    "No command logs recorded yet."
                } else {
                    buildString {
                        append("Last ${recent.size} Bot Runs:\n")
                        recent.forEach { log ->
                            append("• ${timeFormat.format(Date(log.timestamp))} [${log.parsedStatus().label}] ${log.incomingMessage} -> ${log.actionResult.take(48)}\n")
                        }
                    }.trim()
                }
                finish("Recent Logs", ActionType.DEVICE_TELEMETRY, "Fetched ${recent.size} logs", body)
            }

            "/note" -> {
                if (arg.isBlank()) {
                    finish("Quick Note", ActionType.AUTO_REPLY, "Empty note", "Usage: /note Buy milk at 6pm", LogStatus.ERROR)
                } else {
                    repository.addNote(sender, arg)
                    finish("Quick Note", ActionType.AUTO_REPLY, "Saved note", "Note saved: \"$arg\"\nSend /notes to read all saved notes.")
                }
            }

            "/notes" -> {
                val notes = repository.getRecentNotes()
                val text = if (notes.isEmpty()) {
                    "No saved notes yet. Send /note <text> to save one."
                } else {
                    buildString {
                        append("Saved WhatsApp Notes (${notes.size}):\n")
                        notes.forEachIndexed { i, n ->
                            append("${i + 1}. ${n.content}\n")
                        }
                        append("\nSend /clearnotes to clear.")
                    }.trim()
                }
                finish("List Notes", ActionType.AUTO_REPLY, "Listed ${notes.size} notes", text)
            }

            "/clearnotes" -> {
                repository.clearNotes()
                finish("Clear Notes", ActionType.AUTO_REPLY, "Cleared all notes", "All saved notes cleared.")
            }

            "/calc" -> {
                if (arg.isBlank()) {
                    finish("Calculator", ActionType.AUTO_REPLY, "Missing expression", "Usage: /calc (450 * 18) / 100", LogStatus.ERROR)
                } else {
                    val result = evaluateSimpleMath(arg)
                    if (result == null) {
                        finish("Calculator", ActionType.AUTO_REPLY, "Invalid expression", "Could not calculate '$arg'. Use numbers and + - * / ( )", LogStatus.ERROR)
                    } else {
                        val formatted = if (result % 1.0 == 0.0) result.toLong().toString()
                        else String.format(Locale.US, "%.4f", result).trimEnd('0').trimEnd('.')
                        finish("Calculator", ActionType.AUTO_REPLY, "$arg = $formatted", "$arg = $formatted")
                    }
                }
            }

            else -> null
        }
    }

    private suspend fun findRuleByIdOrTrigger(query: String): BotRuleEntity? {
        val clean = query.trim().removePrefix("#")
        if (clean.isEmpty()) return null
        val all = repository.getAllRulesSnapshot()
        val id = clean.toLongOrNull()
        if (id != null) {
            all.firstOrNull { it.id == id }?.let { return it }
        }
        return all.firstOrNull { it.triggerPattern.equals(clean, ignoreCase = true) }
            ?: all.firstOrNull { it.name.contains(clean, ignoreCase = true) }
    }

    private fun buildFullWhatsAppMenu(
        activeRules: List<BotRuleEntity>,
        settings: BotSettings
    ): String = buildString {
        val stateLabel = if (settings.botEnabled) "ACTIVE" else "PAUSED"
        append("RelayBot WhatsApp Control [$stateLabel]\n")
        append("(ಎಲ್ಲಾ ಕೆಲಸಗಳು ವಾಟ್ಸಪ್‌ನಲ್ಲೇ ನಿಯಂತ್ರಿಸಿ)\n\n")
        append("PHONE CONTROL:\n")
        append("• /status or /battery — Live device telemetry\n")
        append("• /torch [on|off] — Flashlight control\n")
        append("• /buzz [sos|pulse|long] — Vibrate phone\n")
        append("• /ring — Play phone finder alert\n")
        append("• /vol 0-100, /mute, /max, /silent, /vibrate\n\n")
        append("WEB & IOT CONTROL:\n")
        append("• /http <url> — Live HTTP GET call\n")
        append("• /post <url> <json> — Live HTTP POST webhook\n")
        append("• /addhook /cmd = <url> — Save IoT shortcut\n\n")
        append("MANAGE BOT IN WHATSAPP:\n")
        append("• /add <trigger> = <reply> — New auto-reply\n")
        append("• /rules — List all rules\n")
        append("• /enable <id>, /disable <id>, /delete <id>\n")
        append("• /pause, /resume, /groups on|off, /logs\n\n")
        append("UTILITIES:\n")
        append("• /note <text>, /notes, /calc 25*4\n")
        val customCount = activeRules.size
        append("\nActive saved rules: $customCount (send /rules)")
    }

    private fun evaluateSimpleMath(expr: String): Double? {
        val clean = expr.replace(" ", "")
        if (clean.isEmpty() || clean.any { it !in "0123456789.+-*/()" }) return null
        return try {
            object {
                var pos = 0
                fun parse(): Double {
                    val v = parseExpr()
                    if (pos != clean.length) throw IllegalArgumentException()
                    return v
                }

                fun parseExpr(): Double {
                    var x = parseTerm()
                    while (pos < clean.length) {
                        x = when (clean[pos]) {
                            '+' -> { pos++; x + parseTerm() }
                            '-' -> { pos++; x - parseTerm() }
                            else -> return x
                        }
                    }
                    return x
                }

                fun parseTerm(): Double {
                    var x = parseFactor()
                    while (pos < clean.length) {
                        x = when (clean[pos]) {
                            '*' -> { pos++; x * parseFactor() }
                            '/' -> {
                                pos++
                                val d = parseFactor()
                                if (d == 0.0) throw ArithmeticException()
                                x / d
                            }
                            else -> return x
                        }
                    }
                    return x
                }

                fun parseFactor(): Double {
                    if (pos < clean.length && clean[pos] == '+') { pos++; return parseFactor() }
                    if (pos < clean.length && clean[pos] == '-') { pos++; return -parseFactor() }
                    if (pos < clean.length && clean[pos] == '(') {
                        pos++
                        val x = parseExpr()
                        if (pos >= clean.length || clean[pos] != ')') throw IllegalArgumentException()
                        pos++
                        return x
                    }
                    val start = pos
                    while (pos < clean.length && (clean[pos].isDigit() || clean[pos] == '.')) pos++
                    if (start == pos) throw IllegalArgumentException()
                    return clean.substring(start, pos).toDouble()
                }
            }.parse()
        } catch (_: Exception) {
            null
        }
    }

    private fun matchesScope(scope: ChatScope, isGroup: Boolean): Boolean = when (scope) {
        ChatScope.ALL -> true
        ChatScope.DIRECT_ONLY -> !isGroup
        ChatScope.GROUPS_ONLY -> isGroup
    }

    private fun matchesSender(allowedSenders: String, sender: String): Boolean {
        val list = allowedSenders.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (list.isEmpty()) return true
        return list.any { allowed -> sender.contains(allowed, ignoreCase = true) }
    }

    private fun evaluateTrigger(rule: BotRuleEntity, message: String): Pair<Boolean, String> {
        val pattern = rule.triggerPattern.trim()
        return when (rule.parsedMatchType()) {
            MatchType.COMMAND_PREFIX -> {
                if (pattern.isEmpty()) return false to ""
                val lowerMsg = message.lowercase(Locale.US)
                val lowerPattern = pattern.lowercase(Locale.US)
                val matches = lowerMsg == lowerPattern ||
                    lowerMsg.startsWith("$lowerPattern ") ||
                    lowerMsg.startsWith("$lowerPattern#")
                if (matches) {
                    val arg = message.drop(pattern.length).trim()
                    true to arg
                } else {
                    false to ""
                }
            }
            MatchType.EXACT -> {
                val ok = pattern.isNotEmpty() && message.equals(pattern, ignoreCase = true)
                ok to ""
            }
            MatchType.CONTAINS -> {
                val ok = pattern.isNotEmpty() && message.contains(pattern, ignoreCase = true)
                ok to message
            }
            MatchType.REGEX -> {
                if (pattern.isEmpty()) return false to ""
                try {
                    val regex = Regex(pattern, RegexOption.IGNORE_CASE)
                    val match = regex.find(message)
                    if (match != null) {
                        val arg = match.groupValues.drop(1).joinToString(" ").ifBlank { message }
                        true to arg
                    } else {
                        false to ""
                    }
                } catch (_: Exception) {
                    false to ""
                }
            }
            MatchType.ANY -> true to message
        }
    }

    private fun verifyAndStripPin(
        fullMessage: String,
        arg: String,
        expectedPin: String
    ): Pair<Boolean, String> {
        if (expectedPin.isBlank()) return true to arg
        val hashToken = "#$expectedPin"
        return when {
            fullMessage.contains(hashToken) -> {
                true to arg.replace(hashToken, "").trim()
            }
            arg.startsWith("$expectedPin ") -> {
                true to arg.removePrefix(expectedPin).trim()
            }
            arg == expectedPin -> {
                true to ""
            }
            else -> false to arg
        }
    }

    private fun renderTemplate(
        template: String,
        sender: String,
        message: String,
        arg: String,
        battery: String,
        network: String,
        actionResult: String
    ): String {
        val timeNow = timeFormat.format(Date())
        return template
            .replace("{sender}", sender)
            .replace("{message}", message)
            .replace("{arg}", arg)
            .replace("{battery}", battery)
            .replace("{network}", network)
            .replace("{time}", timeNow)
            .replace("{action_result}", actionResult)
    }
}
