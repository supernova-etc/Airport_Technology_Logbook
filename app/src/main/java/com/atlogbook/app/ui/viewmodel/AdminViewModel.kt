package com.atlogbook.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlogbook.app.data.local.UserEntity
import com.atlogbook.app.data.local.UserRole
import com.atlogbook.app.data.repository.AuthRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AdminUiState(
    val newUsername: String = "",
    val newFullName: String = "",
    val newPassword: String = "",
    val selectedRole: UserRole = UserRole.USER,
    val isSubmitting: Boolean = false,
    val isSyncingUsers: Boolean = false
)

class AdminViewModel(
    private val authRepository: AuthRepository
) : ViewModel() {

    val users: StateFlow<List<UserEntity>> = authRepository.usersFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private val _uiState = MutableStateFlow(AdminUiState())
    val uiState: StateFlow<AdminUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>()
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    init {
        syncUsersFromServer(silent = true)
    }

    fun onNewUsernameChange(value: String) {
        _uiState.update { it.copy(newUsername = value) }
    }

    fun onNewFullNameChange(value: String) {
        _uiState.update { it.copy(newFullName = value) }
    }

    fun onNewPasswordChange(value: String) {
        _uiState.update { it.copy(newPassword = value) }
    }

    fun onRoleSelected(role: UserRole) {
        _uiState.update { it.copy(selectedRole = role) }
    }

    fun addUser() {
        val state = _uiState.value
        if (state.isSubmitting) return

        _uiState.update { it.copy(isSubmitting = true) }
        viewModelScope.launch {
            val result = authRepository.createUser(
                usernameInput = state.newUsername,
                fullNameInput = state.newFullName,
                passwordInput = state.newPassword,
                role = state.selectedRole
            )
            result.onSuccess { message ->
                _uiState.update {
                    it.copy(
                        newUsername = "",
                        newFullName = "",
                        newPassword = "",
                        selectedRole = UserRole.USER,
                        isSubmitting = false
                    )
                }
                _snackbarEvents.emit(message)
            }.onFailure { err ->
                _uiState.update { it.copy(isSubmitting = false) }
                _snackbarEvents.emit(err.message ?: "Gagal menambahkan user.")
            }
        }
    }

    fun changePassword(username: String, newPassword: String) {
        viewModelScope.launch {
            val result = authRepository.changePassword(username, newPassword)
            result.onSuccess { message ->
                _snackbarEvents.emit(message)
            }.onFailure { err ->
                _snackbarEvents.emit(err.message ?: "Gagal mengganti password.")
            }
        }
    }

    fun deleteUser(targetUsername: String, currentAdminUsername: String) {
        viewModelScope.launch {
            val result = authRepository.deleteUser(targetUsername, currentAdminUsername)
            result.onSuccess { message ->
                _snackbarEvents.emit(message)
            }.onFailure { err ->
                _snackbarEvents.emit(err.message ?: "Gagal menghapus user.")
            }
        }
    }

    fun syncUsersFromServer(silent: Boolean = false) {
        if (_uiState.value.isSyncingUsers) return
        _uiState.update { it.copy(isSyncingUsers = true) }
        viewModelScope.launch {
            val result = authRepository.syncUsersFromServer()
            _uiState.update { it.copy(isSyncingUsers = false) }
            if (!silent) {
                result.onSuccess { message ->
                    _snackbarEvents.emit(message)
                }.onFailure { err ->
                    _snackbarEvents.emit(err.message ?: "Gagal sinkronisasi daftar user.")
                }
            }
        }
    }
}

