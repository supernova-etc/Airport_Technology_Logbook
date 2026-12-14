package com.atlogbook.app.data.repository

import com.atlogbook.app.data.local.AppSettings
import com.atlogbook.app.data.local.SettingsDataStore
import kotlinx.coroutines.flow.Flow

class SettingsRepository(
    private val settingsDataStore: SettingsDataStore
) {
    val settingsFlow: Flow<AppSettings> = settingsDataStore.settingsFlow

    suspend fun saveConnectionSettings(scriptUrl: String, apiKey: String) {
        settingsDataStore.saveConnectionSettings(scriptUrl, apiKey)
    }

    suspend fun resetConnectionSettings() {
        settingsDataStore.resetConnectionSettings()
    }

    suspend fun addTechnician(name: String) {
        settingsDataStore.addTechnician(name)
    }

    suspend fun removeTechnician(name: String) {
        settingsDataStore.removeTechnician(name)
    }

    suspend fun resetDefaultTechnicians() {
        settingsDataStore.resetDefaultTechnicians()
    }

    suspend fun addCustomEquipment(name: String) {
        settingsDataStore.addCustomEquipment(name)
    }

    suspend fun addCustomCategory(name: String) {
        settingsDataStore.addCustomCategory(name)
    }
}
