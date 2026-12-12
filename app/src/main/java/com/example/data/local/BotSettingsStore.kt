package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.BotSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.botSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "relaybot_settings"
)

class BotSettingsStore(private val context: Context) {

    private object Keys {
        val BOT_ENABLED = booleanPreferencesKey("bot_enabled")
        val WATCH_WHATSAPP = booleanPreferencesKey("watch_whatsapp")
        val WATCH_WHATSAPP_BUSINESS = booleanPreferencesKey("watch_whatsapp_business")
        val ALLOW_GROUPS_MASTER = booleanPreferencesKey("allow_groups_master")
        val SECURITY_PIN = stringPreferencesKey("security_pin")
        val COOLDOWN_SECONDS = intPreferencesKey("cooldown_seconds")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
    }

    val settingsFlow: Flow<BotSettings> = context.botSettingsDataStore.data.map { prefs ->
        BotSettings(
            botEnabled = prefs[Keys.BOT_ENABLED] ?: true,
            watchWhatsApp = prefs[Keys.WATCH_WHATSAPP] ?: true,
            watchWhatsAppBusiness = prefs[Keys.WATCH_WHATSAPP_BUSINESS] ?: true,
            allowGroupsMaster = prefs[Keys.ALLOW_GROUPS_MASTER] ?: false,
            securityPin = prefs[Keys.SECURITY_PIN] ?: "1234",
            cooldownSeconds = prefs[Keys.COOLDOWN_SECONDS] ?: 3,
            darkTheme = prefs[Keys.DARK_THEME] ?: true
        )
    }

    suspend fun getSnapshot(): BotSettings = settingsFlow.first()

    suspend fun setBotEnabled(enabled: Boolean) {
        context.botSettingsDataStore.edit { it[Keys.BOT_ENABLED] = enabled }
    }

    suspend fun setWatchWhatsApp(enabled: Boolean) {
        context.botSettingsDataStore.edit { it[Keys.WATCH_WHATSAPP] = enabled }
    }

    suspend fun setWatchWhatsAppBusiness(enabled: Boolean) {
        context.botSettingsDataStore.edit { it[Keys.WATCH_WHATSAPP_BUSINESS] = enabled }
    }

    suspend fun setAllowGroupsMaster(enabled: Boolean) {
        context.botSettingsDataStore.edit { it[Keys.ALLOW_GROUPS_MASTER] = enabled }
    }

    suspend fun setSecurityPin(pin: String) {
        val sanitized = pin.filter { it.isDigit() }.take(8).ifBlank { "1234" }
        context.botSettingsDataStore.edit { it[Keys.SECURITY_PIN] = sanitized }
    }

    suspend fun setCooldownSeconds(seconds: Int) {
        context.botSettingsDataStore.edit { it[Keys.COOLDOWN_SECONDS] = seconds.coerceIn(0, 60) }
    }

    suspend fun setDarkTheme(dark: Boolean) {
        context.botSettingsDataStore.edit { it[Keys.DARK_THEME] = dark }
    }
}
