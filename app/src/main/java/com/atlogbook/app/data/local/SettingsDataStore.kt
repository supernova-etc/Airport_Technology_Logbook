package com.atlogbook.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.atlogbook.app.data.remote.AppsScriptConfig
import com.atlogbook.app.util.LogbookConstants
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "at_logbook_settings"
)

data class UserSession(
    val username: String,
    val fullName: String,
    val role: UserRole
)

data class AppSettings(
    val scriptUrl: String = AppsScriptConfig.SCRIPT_URL,
    val apiKey: String = AppsScriptConfig.API_KEY,
    val defaultTechnicians: List<String> = SettingsDataStore.DEFAULT_TECHNICIANS,
    val customEquipments: List<String> = emptyList(),
    val customCategories: List<String> = emptyList(),
    val userSession: UserSession? = null
) {
    val allEquipments: List<String>
        get() = (LogbookConstants.PERALATAN_OPTIONS + customEquipments)
            .distinctBy { it.lowercase() }

    val allCategories: List<String>
        get() = (LogbookConstants.KATEGORI_OPTIONS + customCategories)
            .distinctBy { it.lowercase() }
}

class SettingsDataStore(private val context: Context) {

    private val gson = Gson()
    private val listType = object : TypeToken<List<String>>() {}.type

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val scriptUrl = prefs[KEY_SCRIPT_URL]?.trim()
                ?.takeIf { it.isNotEmpty() } ?: AppsScriptConfig.SCRIPT_URL
            val apiKey = prefs[KEY_API_KEY]?.trim()
                ?.takeIf { it.isNotEmpty() } ?: AppsScriptConfig.API_KEY

            val techniciansJson = prefs[KEY_DEFAULT_TECHNICIANS]
            val technicians = if (techniciansJson == null) {
                DEFAULT_TECHNICIANS
            } else {
                runCatching {
                    gson.fromJson<List<String>>(techniciansJson, listType)
                }.getOrDefault(DEFAULT_TECHNICIANS)
            }

            val customEquipments = parseStringList(prefs[KEY_CUSTOM_EQUIPMENTS])
            val customCategories = parseStringList(prefs[KEY_CUSTOM_CATEGORIES])

            val sessionUsername = prefs[KEY_SESSION_USERNAME]
            val sessionFullName = prefs[KEY_SESSION_FULL_NAME]
            val sessionRole = prefs[KEY_SESSION_ROLE]?.let { roleStr ->
                runCatching { UserRole.valueOf(roleStr) }.getOrNull()
            }

            val session = if (!sessionUsername.isNullOrBlank() && sessionRole != null) {
                UserSession(
                    username = sessionUsername,
                    fullName = sessionFullName?.takeIf { it.isNotBlank() } ?: sessionUsername,
                    role = sessionRole
                )
            } else {
                null
            }

            AppSettings(
                scriptUrl = scriptUrl,
                apiKey = apiKey,
                defaultTechnicians = technicians,
                customEquipments = customEquipments,
                customCategories = customCategories,
                userSession = session
            )
        }

    val sessionFlow: Flow<UserSession?> = settingsFlow.map { it.userSession }

    suspend fun getSettingsOnce(): AppSettings = settingsFlow.first()

    suspend fun saveConnectionSettings(scriptUrl: String, apiKey: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_SCRIPT_URL] = scriptUrl.trim()
            prefs[KEY_API_KEY] = apiKey.trim()
        }
    }

    suspend fun resetConnectionSettings() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(KEY_SCRIPT_URL)
            prefs.remove(KEY_API_KEY)
        }
    }

    suspend fun addCustomEquipment(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        if (LogbookConstants.PERALATAN_OPTIONS.any { it.equals(trimmed, ignoreCase = true) }) return
        val current = getSettingsOnce().customEquipments
        if (current.any { it.equals(trimmed, ignoreCase = true) }) return
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_CUSTOM_EQUIPMENTS] = gson.toJson(current + trimmed)
        }
    }

    suspend fun addCustomCategory(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        if (LogbookConstants.KATEGORI_OPTIONS.any { it.equals(trimmed, ignoreCase = true) }) return
        val current = getSettingsOnce().customCategories
        if (current.any { it.equals(trimmed, ignoreCase = true) }) return
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_CUSTOM_CATEGORIES] = gson.toJson(current + trimmed)
        }
    }

    suspend fun saveLoginSession(username: String, fullName: String, role: UserRole) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_SESSION_USERNAME] = username
            prefs[KEY_SESSION_FULL_NAME] = fullName
            prefs[KEY_SESSION_ROLE] = role.name
        }
    }

    suspend fun clearLoginSession() {
        context.settingsDataStore.edit { prefs ->
            prefs.remove(KEY_SESSION_USERNAME)
            prefs.remove(KEY_SESSION_FULL_NAME)
            prefs.remove(KEY_SESSION_ROLE)
        }
    }

    suspend fun saveDefaultTechnicians(technicians: List<String>) {
        val cleaned = technicians
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_DEFAULT_TECHNICIANS] = gson.toJson(cleaned)
        }
    }

    suspend fun addTechnician(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val current = getSettingsOnce().defaultTechnicians
        if (current.any { it.equals(trimmed, ignoreCase = true) }) return
        saveDefaultTechnicians(current + trimmed)
    }

    suspend fun removeTechnician(name: String) {
        val current = getSettingsOnce().defaultTechnicians
        val updated = current.filterNot { it.equals(name, ignoreCase = true) }
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_DEFAULT_TECHNICIANS] = gson.toJson(updated)
        }
    }

    suspend fun resetDefaultTechnicians() {
        saveDefaultTechnicians(DEFAULT_TECHNICIANS)
    }

    private fun parseStringList(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching { gson.fromJson<List<String>>(json, listType) }
            .getOrDefault(emptyList())
    }

    companion object {
        private val KEY_SCRIPT_URL = stringPreferencesKey("script_url")
        private val KEY_API_KEY = stringPreferencesKey("api_key")
        private val KEY_DEFAULT_TECHNICIANS = stringPreferencesKey("default_technicians")
        private val KEY_CUSTOM_EQUIPMENTS = stringPreferencesKey("custom_equipments")
        private val KEY_CUSTOM_CATEGORIES = stringPreferencesKey("custom_categories")
        private val KEY_SESSION_USERNAME = stringPreferencesKey("session_username")
        private val KEY_SESSION_FULL_NAME = stringPreferencesKey("session_full_name")
        private val KEY_SESSION_ROLE = stringPreferencesKey("session_role")

        val DEFAULT_TECHNICIANS: List<String> = listOf(
            "Arsadi",
            "Hamid",
            "Samsul",
            "Caesar",
            "Zulqadar",
            "Hapsak",
            "Ilham",
            "Satria"
        )
    }
}
