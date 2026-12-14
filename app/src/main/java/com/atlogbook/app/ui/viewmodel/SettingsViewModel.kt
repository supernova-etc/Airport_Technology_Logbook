package com.atlogbook.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlogbook.app.data.local.SettingsDataStore
import com.atlogbook.app.data.remote.AppsScriptConfig
import com.atlogbook.app.data.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsUiState(
    val scriptUrl: String = AppsScriptConfig.SCRIPT_URL,
    val apiKey: String = AppsScriptConfig.API_KEY,
    val isSavingConnection: Boolean = false,
    val defaultTechnicians: List<String> = SettingsDataStore.DEFAULT_TECHNICIANS,
    val newTechnicianName: String = ""
)

class SettingsViewModel(
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>()
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private var hasInitializedConnection = false

    init {
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                _uiState.update { current ->
                    if (!hasInitializedConnection) {
                        hasInitializedConnection = true
                        current.copy(
                            scriptUrl = settings.scriptUrl,
                            apiKey = settings.apiKey,
                            defaultTechnicians = settings.defaultTechnicians
                        )
                    } else {
                        current.copy(defaultTechnicians = settings.defaultTechnicians)
                    }
                }
            }
        }
    }

    fun onScriptUrlChange(value: String) {
        _uiState.update { it.copy(scriptUrl = value) }
    }

    fun onApiKeyChange(value: String) {
        _uiState.update { it.copy(apiKey = value) }
    }

    fun saveConnectionSettings() {
        val state = _uiState.value
        val trimmedUrl = state.scriptUrl.trim()
        val trimmedKey = state.apiKey.trim()

        if (!trimmedUrl.startsWith("https://", ignoreCase = true) &&
            !trimmedUrl.startsWith("http://", ignoreCase = true)
        ) {
            viewModelScope.launch {
                _snackbarEvents.emit("Endpoint Web App harus diawali https:// atau http://")
            }
            return
        }
        if (trimmedKey.isEmpty()) {
            viewModelScope.launch {
                _snackbarEvents.emit("API Key tidak boleh kosong.")
            }
            return
        }

        _uiState.update { it.copy(isSavingConnection = true) }
        viewModelScope.launch {
            settingsRepository.saveConnectionSettings(trimmedUrl, trimmedKey)
            _uiState.update {
                it.copy(
                    scriptUrl = trimmedUrl,
                    apiKey = trimmedKey,
                    isSavingConnection = false
                )
            }
            _snackbarEvents.emit("Endpoint Web App & API Key berhasil disimpan.")
        }
    }

    fun resetConnectionSettings() {
        viewModelScope.launch {
            settingsRepository.resetConnectionSettings()
            _uiState.update {
                it.copy(
                    scriptUrl = AppsScriptConfig.SCRIPT_URL,
                    apiKey = AppsScriptConfig.API_KEY
                )
            }
            _snackbarEvents.emit("Koneksi dikembalikan ke pengaturan default.")
        }
    }

    fun onNewTechnicianNameChange(value: String) {
        _uiState.update { it.copy(newTechnicianName = value) }
    }

    fun addTechnician() {
        val name = _uiState.value.newTechnicianName.trim()
        if (name.isEmpty()) return

        if (_uiState.value.defaultTechnicians.any { it.equals(name, ignoreCase = true) }) {
            viewModelScope.launch {
                _snackbarEvents.emit("Teknisi '$name' sudah ada dalam daftar.")
            }
            return
        }

        viewModelScope.launch {
            settingsRepository.addTechnician(name)
            _uiState.update { it.copy(newTechnicianName = "") }
            _snackbarEvents.emit("Teknisi '$name' ditambahkan.")
        }
    }

    fun removeTechnician(name: String) {
        viewModelScope.launch {
            settingsRepository.removeTechnician(name)
            _snackbarEvents.emit("Teknisi '$name' dihapus dari daftar default.")
        }
    }

    fun resetDefaultTechnicians() {
        viewModelScope.launch {
            settingsRepository.resetDefaultTechnicians()
            _snackbarEvents.emit("Daftar teknisi dikembalikan ke default.")
        }
    }
}
