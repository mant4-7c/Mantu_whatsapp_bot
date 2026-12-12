package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.RelayBotUiState
import com.example.ui.components.PulseSignalDot
import com.example.ui.components.StatusPillBadge
import com.example.ui.components.logStatusColor
import com.example.ui.theme.MonoCommandStyle

private data class CommandGuideItem(
    val command: String,
    val description: String
)

private val whatsappManageCommands = listOf(
    CommandGuideItem("/menu", "Full interactive WhatsApp command menu"),
    CommandGuideItem("/add hi = Hello! Busy right now", "Create auto-reply rule inside WhatsApp"),
    CommandGuideItem("/addhook /light = https://...", "Create smart home / IoT webhook command"),
    CommandGuideItem("/rules", "List all saved rules & IDs"),
    CommandGuideItem("/enable 1", "Turn a rule ON (or /disable 1, /delete 1)"),
    CommandGuideItem("/pause", "Pause bot (send /resume to wake up)"),
    CommandGuideItem("/groups on", "Enable or disable group replies (/groups off)"),
    CommandGuideItem("/logs", "See last 5 bot executions in WhatsApp")
)

private val whatsappControlCommands = listOf(
    CommandGuideItem("/status", "Live battery, RAM, storage & network report"),
    CommandGuideItem("/torch on", "Flashlight ON / OFF / TOGGLE"),
    CommandGuideItem("/buzz", "Vibrate phone (SOS, pulse, long)"),
    CommandGuideItem("/ring", "Play loud phone finder tone"),
    CommandGuideItem("/vol 50", "Set volume, /mute, /max, /silent, /vibrate"),
    CommandGuideItem("/http https://httpbin.org/get", "Trigger any URL / API / IoT GET call"),
    CommandGuideItem("/note Buy groceries", "Save notes (/notes to read, /clearnotes)"),
    CommandGuideItem("/calc 450 * 18 / 100", "Instant calculator inside WhatsApp")
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WhatsAppBridgeScreen(
    state: RelayBotUiState,
    onToggleBotMaster: (Boolean) -> Unit,
    onOpenNotificationAccess: () -> Unit,
    onOpenDndSettings: () -> Unit,
    onWatchWhatsAppChange: (Boolean) -> Unit,
    onWatchWhatsAppBusinessChange: (Boolean) -> Unit,
    onAllowGroupsChange: (Boolean) -> Unit,
    onOpenWhatsAppChat: (phone: String, command: String) -> Unit,
    onTestCommand: (command: String) -> Unit,
    onCopyFeedback: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val armed = state.settings.botEnabled
    val accessGranted = state.systemStatus.notificationAccessGranted

    var targetPhone by rememberSaveable { mutableStateOf("") }
    var showTestDrawer by rememberSaveable { mutableStateOf(false) }
    var testInput by rememberSaveable { mutableStateOf("/menu") }

    fun copyToClipboard(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("WhatsApp Command", text))
        onCopyFeedback("Copied: $text")
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Minimal Background Bridge Header Card
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF0B1218)),
                border = BorderStroke(
                    1.dp,
                    if (armed && accessGranted) cs.primary.copy(alpha = 0.55f) else cs.outline
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_bot_hero_1797042379288),
                        contentDescription = "WhatsApp bot bridge header",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0xF2090E12),
                                        Color(0xD9090E12),
                                        Color(0x88090E12)
                                    )
                                )
                            )
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PulseSignalDot(
                                    active = armed && accessGranted,
                                    color = if (armed && accessGranted) cs.primary else cs.tertiary
                                )
                                Text(
                                    text = when {
                                        !accessGranted -> "ONE-TIME SETUP NEEDED"
                                        armed -> "WHATSAPP BOT LIVE"
                                        else -> "BOT PAUSED (SEND /resume)"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (armed && accessGranted) cs.primary else cs.tertiary
                                )
                            }

                            Switch(
                                checked = armed,
                                onCheckedChange = onToggleBotMaster,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color(0xFF042416),
                                    checkedTrackColor = cs.primary
                                ),
                                modifier = Modifier.testTag("master_bot_switch")
                            )
                        }

                        Text(
                            text = "WhatsApp Bot Bridge",
                            style = MaterialTheme.typography.displaySmall,
                            color = Color(0xFFEDF4F8)
                        )

                        Text(
                            text = "ಎಲ್ಲಾ ಕೆಲಸಗಳು ವಾಟ್ಸಪ್ ಚಾಟ್‌ನಲ್ಲೇ ಮಾಡಿ.\nNo separate app needed — enable once below, then control everything by texting commands directly inside WhatsApp.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color(0xFFB5C7D6)
                        )
                    }
                }
            }
        }

        // 2. Step 1: One-Time WhatsApp Bridge Permission
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = cs.surfaceVariant),
                border = BorderStroke(
                    1.dp,
                    if (accessGranted) cs.primary.copy(alpha = 0.45f) else cs.tertiary.copy(alpha = 0.55f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(
                                    (if (accessGranted) cs.primary else cs.tertiary).copy(alpha = 0.16f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (accessGranted) Icons.Rounded.CheckCircle else Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = if (accessGranted) cs.primary else cs.tertiary
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (accessGranted) "Step 1: Connected to WhatsApp" else "Step 1: Connect to WhatsApp",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (accessGranted) {
                                    "Background bridge is active. You can close this app and use WhatsApp."
                                } else {
                                    "Allow Notification Access once so commands sent in WhatsApp run automatically."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant
                            )
                        }
                    }

                    if (!accessGranted) {
                        Button(
                            onClick = onOpenNotificationAccess,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = cs.tertiary,
                                contentColor = cs.onTertiary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("grant_notification_access_button")
                        ) {
                            Text("Enable WhatsApp Bridge Access")
                        }
                    }

                    // Compact bridge filters
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(
                            selected = state.settings.watchWhatsApp,
                            onClick = { onWatchWhatsAppChange(!state.settings.watchWhatsApp) },
                            label = { Text("WhatsApp") },
                            modifier = Modifier.testTag("chip_watch_whatsapp")
                        )
                        FilterChip(
                            selected = state.settings.watchWhatsAppBusiness,
                            onClick = { onWatchWhatsAppBusinessChange(!state.settings.watchWhatsAppBusiness) },
                            label = { Text("WA Business") },
                            modifier = Modifier.testTag("chip_watch_business")
                        )
                        FilterChip(
                            selected = state.settings.allowGroupsMaster,
                            onClick = { onAllowGroupsChange(!state.settings.allowGroupsMaster) },
                            label = { Text("Groups") },
                            modifier = Modifier.testTag("chip_allow_groups")
                        )
                        AssistChip(
                            onClick = onOpenDndSettings,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(if (state.systemStatus.dndPolicyGranted) "Silent Mode OK" else "Allow Silent Mode")
                            }
                        )
                    }
                }
            }
        }

        // 3. Step 2: Launch Straight Into WhatsApp
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = cs.surfaceVariant),
                border = BorderStroke(1.dp, cs.primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Step 2: Use Everything Inside WhatsApp",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Text /menu to this phone from another WhatsApp number or any chat to control the phone, add rules, fire webhooks, take notes, and more.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = targetPhone,
                        onValueChange = { targetPhone = it },
                        label = { Text("Optional: Your WhatsApp Number") },
                        placeholder = { Text("+91 98765 43210 (leave blank to pick chat)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bridge_whatsapp_phone_input")
                    )
                    Button(
                        onClick = { onOpenWhatsAppChat(targetPhone, "/menu") },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = cs.primary,
                            contentColor = cs.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("open_whatsapp_bot_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Open WhatsApp & Send /menu")
                    }
                }
            }
        }

        // 4. WhatsApp Chat Command Reference (Control Everything from Chat)
        item {
            CommandCheatSheetCard(
                title = "Manage Bot Inside WhatsApp",
                badge = "NO APP NEEDED",
                accent = cs.primary,
                items = whatsappManageCommands,
                onCopy = ::copyToClipboard,
                onSendInWhatsApp = { cmd -> onOpenWhatsAppChat(targetPhone, cmd) }
            )
        }

        item {
            CommandCheatSheetCard(
                title = "Control Anything From WhatsApp",
                badge = "DEVICE + IOT",
                accent = cs.secondary,
                items = whatsappControlCommands,
                onCopy = ::copyToClipboard,
                onSendInWhatsApp = { cmd -> onOpenWhatsAppChat(targetPhone, cmd) }
            )
        }

        // 5. Collapsible Quick Preview (Verify bot replies right here if WhatsApp isn't open yet)
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = cs.surfaceVariant),
                border = BorderStroke(1.dp, cs.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showTestDrawer = !showTestDrawer }
                            .testTag("toggle_quick_preview_row"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Terminal,
                                contentDescription = null,
                                tint = cs.primary
                            )
                            Column {
                                Text(
                                    text = "Quick Bot Reply Check",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Test any WhatsApp command before switching to WhatsApp",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            imageVector = if (showTestDrawer) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "Toggle preview"
                        )
                    }

                    AnimatedVisibility(visible = showTestDrawer) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            HorizontalDivider(color = cs.outlineVariant)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf("/menu", "/status", "/torch", "/buzz", "/rules", "/calc 250*12").forEach { quick ->
                                    AssistChip(
                                        onClick = {
                                            testInput = quick
                                            onTestCommand(quick)
                                        },
                                        label = { Text(quick, style = MonoCommandStyle) }
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = testInput,
                                    onValueChange = { testInput = it },
                                    placeholder = { Text("/add hi = Hello!") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("quick_test_input")
                                )
                                OutlinedButton(
                                    onClick = { onTestCommand(testInput) },
                                    enabled = testInput.isNotBlank() && !state.isSandboxRunning,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(52.dp)
                                        .testTag("quick_test_run_button")
                                ) {
                                    if (state.isSandboxRunning) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Run test"
                                        )
                                    }
                                }
                            }

                            val latest = state.sandboxTurns.firstOrNull()
                            if (latest != null) {
                                val accent = logStatusColor(latest.status)
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = accent.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.SmartToy,
                                                contentDescription = null,
                                                tint = accent,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "WhatsApp Reply (${latest.latencyMs}ms)",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = accent
                                            )
                                        }
                                        Text(
                                            text = latest.botReply,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun CommandCheatSheetCard(
    title: String,
    badge: String,
    accent: Color,
    items: List<CommandGuideItem>,
    onCopy: (String) -> Unit,
    onSendInWhatsApp: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cs.surfaceVariant),
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                StatusPillBadge(text = badge, accent = accent)
            }

            items.forEachIndexed { idx, item ->
                if (idx > 0) {
                    HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onCopy(item.command) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.command,
                            style = MonoCommandStyle,
                            color = accent
                        )
                        Text(
                            text = item.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { onCopy(item.command) }) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy ${item.command}",
                            tint = cs.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = { onSendInWhatsApp(item.command) }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send ${item.command} in WhatsApp",
                            tint = cs.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
