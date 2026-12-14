package com.atlogbook.app

import android.content.Context
import com.atlogbook.app.data.local.AppDatabase
import com.atlogbook.app.data.local.SettingsDataStore
import com.atlogbook.app.data.remote.AppsScriptApiService
import com.atlogbook.app.data.remote.RetrofitClient
import com.atlogbook.app.data.repository.AuthRepository
import com.atlogbook.app.data.repository.LogbookRepository
import com.atlogbook.app.data.repository.SettingsRepository

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AppDatabase by lazy {
        AppDatabase.getInstance(appContext)
    }

    val settingsDataStore: SettingsDataStore by lazy {
        SettingsDataStore(appContext)
    }

    val apiService: AppsScriptApiService by lazy {
        RetrofitClient.apiService
    }

    val logbookRepository: LogbookRepository by lazy {
        LogbookRepository(
            context = appContext,
            logbookDao = database.logbookDao(),
            settingsDataStore = settingsDataStore,
            apiService = apiService
        )
    }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(settingsDataStore = settingsDataStore)
    }

    val authRepository: AuthRepository by lazy {
        AuthRepository(
            userDao = database.userDao(),
            settingsDataStore = settingsDataStore,
            apiService = apiService
        )
    }
}

