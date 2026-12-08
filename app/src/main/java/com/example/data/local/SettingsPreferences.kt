package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.SmartFilterLevel
import com.example.ui.i18n.AppLanguage
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.smartSmsDataStore: DataStore<Preferences> by preferencesDataStore(name = "black_sms_prefs")

@Serializable
data class MessageDraft(
    val text: String = "",
    val attachmentUri: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
data class ComposeDraft(
    val recipient: String = "",
    val body: String = "",
    val attachmentUri: String? = null
)

data class AppSettings(
    val smartFilterLevel: SmartFilterLevel = SmartFilterLevel.NORMAL,
    val appLanguage: AppLanguage = AppLanguage.FA,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val notificationsEnabled: Boolean = true,
    val deliveryReportsEnabled: Boolean = true,
    val lastSeenBlockedCount: Int = 0,
    val hasSeededInitialData: Boolean = false,
    val hasSeededDefaultPhrases: Boolean = false
)

class SettingsPreferences(private val context: Context) {

    private object Keys {
        val SMART_LEVEL = stringPreferencesKey("smart_filter_level")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val DELIVERY_REPORTS_ENABLED = booleanPreferencesKey("delivery_reports_enabled")
        val LAST_SEEN_BLOCKED_COUNT = intPreferencesKey("last_seen_blocked_count")
        val HAS_SEEDED = booleanPreferencesKey("has_seeded_initial_data")
        val HAS_SEEDED_DEFAULT_PHRASES = booleanPreferencesKey("has_seeded_default_phrases")
        val THREAD_DRAFTS_JSON = stringPreferencesKey("thread_drafts_json")
        val COMPOSE_DRAFT_JSON = stringPreferencesKey("compose_draft_json")
        val DELETED_SYSTEM_IDS = stringPreferencesKey("deleted_system_sms_ids")
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val settingsFlow: Flow<AppSettings> = context.smartSmsDataStore.data.map { prefs ->
        val levelName = prefs[Keys.SMART_LEVEL] ?: SmartFilterLevel.NORMAL.name
        val level = SmartFilterLevel.entries.firstOrNull { it.name == levelName } ?: SmartFilterLevel.NORMAL
        val langName = prefs[Keys.APP_LANGUAGE] ?: AppLanguage.FA.name
        val lang = AppLanguage.entries.firstOrNull { it.name == langName } ?: AppLanguage.FA
        val themeName = prefs[Keys.THEME_MODE] ?: AppThemeMode.DARK.name
        val theme = AppThemeMode.entries.firstOrNull { it.name == themeName } ?: AppThemeMode.DARK
        AppSettings(
            smartFilterLevel = level,
            appLanguage = lang,
            themeMode = theme,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS_ENABLED] ?: true,
            deliveryReportsEnabled = prefs[Keys.DELIVERY_REPORTS_ENABLED] ?: true,
            lastSeenBlockedCount = prefs[Keys.LAST_SEEN_BLOCKED_COUNT] ?: 0,
            hasSeededInitialData = prefs[Keys.HAS_SEEDED] ?: false,
            hasSeededDefaultPhrases = prefs[Keys.HAS_SEEDED_DEFAULT_PHRASES] ?: false
        )
    }

    val threadDraftsFlow: Flow<Map<String, MessageDraft>> = context.smartSmsDataStore.data.map { prefs ->
        val raw = prefs[Keys.THREAD_DRAFTS_JSON].orEmpty()
        if (raw.isBlank()) {
            emptyMap()
        } else {
            runCatching { json.decodeFromString<Map<String, MessageDraft>>(raw) }.getOrDefault(emptyMap())
        }
    }

    val composeDraftFlow: Flow<ComposeDraft?> = context.smartSmsDataStore.data.map { prefs ->
        val raw = prefs[Keys.COMPOSE_DRAFT_JSON].orEmpty()
        if (raw.isBlank()) {
            null
        } else {
            runCatching { json.decodeFromString<ComposeDraft>(raw) }
                .getOrNull()
                ?.takeIf { it.recipient.isNotBlank() || it.body.isNotBlank() || it.attachmentUri != null }
        }
    }

    suspend fun getSettingsOnce(): AppSettings = settingsFlow.first()

    suspend fun setSmartFilterLevel(level: SmartFilterLevel) {
        context.smartSmsDataStore.edit { it[Keys.SMART_LEVEL] = level.name }
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        context.smartSmsDataStore.edit { it[Keys.APP_LANGUAGE] = language.name }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.smartSmsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.smartSmsDataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setDeliveryReportsEnabled(enabled: Boolean) {
        context.smartSmsDataStore.edit { it[Keys.DELIVERY_REPORTS_ENABLED] = enabled }
    }

    suspend fun setLastSeenBlockedCount(count: Int) {
        context.smartSmsDataStore.edit { it[Keys.LAST_SEEN_BLOCKED_COUNT] = count.coerceAtLeast(0) }
    }

    suspend fun markSeeded() {
        context.smartSmsDataStore.edit { it[Keys.HAS_SEEDED] = true }
    }

    suspend fun markDefaultPhrasesSeeded() {
        context.smartSmsDataStore.edit { it[Keys.HAS_SEEDED_DEFAULT_PHRASES] = true }
    }

    suspend fun saveThreadDraft(threadKey: String, text: String, attachmentUri: String? = null) {
        if (threadKey.isBlank()) return
        context.smartSmsDataStore.edit { prefs ->
            val current = prefs[Keys.THREAD_DRAFTS_JSON]
                ?.takeIf { it.isNotBlank() }
                ?.let { raw -> runCatching { json.decodeFromString<Map<String, MessageDraft>>(raw) }.getOrNull() }
                ?.toMutableMap()
                ?: mutableMapOf()
            if (text.isBlank() && attachmentUri == null) {
                current.remove(threadKey)
            } else {
                current[threadKey] = MessageDraft(
                    text = text,
                    attachmentUri = attachmentUri,
                    updatedAt = System.currentTimeMillis()
                )
            }
            if (current.isEmpty()) {
                prefs.remove(Keys.THREAD_DRAFTS_JSON)
            } else {
                prefs[Keys.THREAD_DRAFTS_JSON] = json.encodeToString(current)
            }
        }
    }

    suspend fun clearThreadDraft(threadKey: String) {
        saveThreadDraft(threadKey, text = "", attachmentUri = null)
    }

    suspend fun saveComposeDraft(recipient: String, body: String, attachmentUri: String? = null) {
        context.smartSmsDataStore.edit { prefs ->
            if (recipient.isBlank() && body.isBlank() && attachmentUri == null) {
                prefs.remove(Keys.COMPOSE_DRAFT_JSON)
            } else {
                prefs[Keys.COMPOSE_DRAFT_JSON] = json.encodeToString(
                    ComposeDraft(
                        recipient = recipient,
                        body = body,
                        attachmentUri = attachmentUri
                    )
                )
            }
        }
    }

    suspend fun clearComposeDraft() {
        saveComposeDraft(recipient = "", body = "", attachmentUri = null)
    }

    suspend fun getDeletedSystemIdsOnce(): Set<Long> {
        val raw = context.smartSmsDataStore.data.first()[Keys.DELETED_SYSTEM_IDS].orEmpty()
        if (raw.isBlank()) return emptySet()
        return raw.split(',').mapNotNull { it.trim().toLongOrNull() }.toSet()
    }

    suspend fun addDeletedSystemIds(ids: Collection<Long>) {
        val valid = ids.filter { it != 0L }
        if (valid.isEmpty()) return
        context.smartSmsDataStore.edit { prefs ->
            val current = prefs[Keys.DELETED_SYSTEM_IDS]
                ?.split(',')
                ?.mapNotNull { it.trim().toLongOrNull() }
                ?.toMutableList()
                ?: mutableListOf()
            val seen = current.toHashSet()
            for (id in valid) {
                if (seen.add(id)) {
                    current.add(id)
                }
            }
            val bounded = if (current.size > 5000) current.takeLast(5000) else current
            prefs[Keys.DELETED_SYSTEM_IDS] = bounded.joinToString(",")
        }
    }
}
