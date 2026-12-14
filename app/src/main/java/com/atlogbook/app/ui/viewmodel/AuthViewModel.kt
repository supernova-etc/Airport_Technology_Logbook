package com.atlogbook.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlogbook.app.data.local.UserSession
import com.atlogbook.app.data.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface AuthState {
    data object Loading : AuthState
    data object Unauthenticated : AuthState
    data class Authenticated(val session: UserSession) : AuthState
}

data class LoginUiState(
    val username: String = "",
    val password: String = "",
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

class AuthViewModel(
    private val authRepository: AuthRepository
) : ViewModel() {

    val authState: StateFlow<AuthState> = authRepository.sessionFlow
        .map { session ->
            if (session == null) {
                AuthState.Unauthenticated
            } else {
                AuthState.Authenticated(session)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AuthState.Loading
        )

    private val _loginUiState = MutableStateFlow(LoginUiState())
    val loginUiState: StateFlow<LoginUiState> = _loginUiState.asStateFlow()

    fun onUsernameChange(value: String) {
        _loginUiState.update { it.copy(username = value, errorMessage = null) }
    }

    fun onPasswordChange(value: String) {
        _loginUiState.update { it.copy(password = value, errorMessage = null) }
    }

    fun login() {
        val state = _loginUiState.value
        if (state.isLoading) return

        _loginUiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            val result = authRepository.login(state.username, state.password)
            result.onSuccess {
                _loginUiState.value = LoginUiState()
            }.onFailure { err ->
                _loginUiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Login gagal."
                    )
                }
            }
        }
    }

    fun sendHeartbeat(username: String) {
        viewModelScope.launch {
            authRepository.sendHeartbeat(username)
        }
    }

    fun logout() {
        viewModelScope.launch {
            authRepository.logout()
            _loginUiState.value = LoginUiState()
        }
    }
}

