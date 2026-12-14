package com.atlogbook.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.atlogbook.app.AppContainer

class ATLogbookViewModelFactory(
    private val container: AppContainer
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when {
            modelClass.isAssignableFrom(AuthViewModel::class.java) -> {
                AuthViewModel(authRepository = container.authRepository) as T
            }
            modelClass.isAssignableFrom(AdminViewModel::class.java) -> {
                AdminViewModel(authRepository = container.authRepository) as T
            }
            modelClass.isAssignableFrom(LogbookFormViewModel::class.java) -> {
                LogbookFormViewModel(
                    logbookRepository = container.logbookRepository,
                    settingsRepository = container.settingsRepository,
                    authRepository = container.authRepository
                ) as T
            }
            modelClass.isAssignableFrom(EditLogbookViewModel::class.java) -> {
                EditLogbookViewModel(
                    logbookRepository = container.logbookRepository,
                    settingsRepository = container.settingsRepository
                ) as T
            }
            modelClass.isAssignableFrom(HistoryViewModel::class.java) -> {
                HistoryViewModel(
                    logbookRepository = container.logbookRepository,
                    authRepository = container.authRepository
                ) as T
            }
            modelClass.isAssignableFrom(SettingsViewModel::class.java) -> {
                SettingsViewModel(
                    settingsRepository = container.settingsRepository
                ) as T
            }
            else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
    }
}
