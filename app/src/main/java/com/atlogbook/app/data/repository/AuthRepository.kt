package com.atlogbook.app.data.repository

import com.atlogbook.app.data.local.SettingsDataStore
import com.atlogbook.app.data.local.UserDao
import com.atlogbook.app.data.local.UserEntity
import com.atlogbook.app.data.local.UserRole
import com.atlogbook.app.data.local.UserSession
import com.atlogbook.app.data.remote.AppsScriptApiService
import com.atlogbook.app.data.remote.AuthActionRequest
import com.atlogbook.app.data.remote.RemoteUserDto
import com.atlogbook.app.util.DateTimeUtils
import com.atlogbook.app.util.PasswordUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class AuthRepository(
    private val userDao: UserDao,
    private val settingsDataStore: SettingsDataStore,
    private val apiService: AppsScriptApiService
) {
    val sessionFlow: Flow<UserSession?> = settingsDataStore.sessionFlow
    val usersFlow: Flow<List<UserEntity>> = userDao.observeAll()

    suspend fun ensureDefaultAdminExists() {
        if (userDao.countAdmins() == 0) {
            val defaultAdmin = UserEntity(
                username = PasswordUtils.DEFAULT_ADMIN_USERNAME,
                fullName = PasswordUtils.DEFAULT_ADMIN_FULL_NAME,
                passwordHash = PasswordUtils.sha256(PasswordUtils.DEFAULT_ADMIN_PASSWORD),
                role = UserRole.ADMIN
            )
            userDao.upsert(defaultAdmin)
        }
    }

    suspend fun login(usernameInput: String, passwordInput: String): Result<UserSession> {
        val username = usernameInput.trim()
        if (username.isEmpty() || passwordInput.isEmpty()) {
            return Result.failure(IllegalArgumentException("Username dan password wajib diisi."))
        }

        ensureDefaultAdminExists()
        val passwordHash = PasswordUtils.sha256(passwordInput)

        // Try remote Apps Script authentication first for multi-device account sync + online status
        val remoteResult = tryRemoteLogin(username, passwordHash)
        if (remoteResult != null) {
            return remoteResult
        }

        // Fallback to local Room database (offline or prior to Apps Script deployment)
        val localUser = userDao.getByUsername(username)
            ?: return Result.failure(IllegalStateException("Username '$username' tidak ditemukan."))

        if (localUser.passwordHash != passwordHash) {
            return Result.failure(IllegalStateException("Password salah."))
        }

        val nowStr = DateTimeUtils.formatMillisForPayload(System.currentTimeMillis())
        userDao.updateOnlineStatus(localUser.username, true, nowStr)

        val session = UserSession(
            username = localUser.username,
            fullName = localUser.fullName,
            role = localUser.role
        )
        settingsDataStore.saveLoginSession(session.username, session.fullName, session.role)
        return Result.success(session)
    }

    private suspend fun tryRemoteLogin(username: String, passwordHash: String): Result<UserSession>? {
        return try {
            val settings = settingsDataStore.getSettingsOnce()
            val response = withContext(Dispatchers.IO) {
                apiService.executeAuthAction(
                    url = settings.scriptUrl,
                    request = AuthActionRequest(
                        action = "login",
                        apiKey = settings.apiKey,
                        username = username,
                        passwordHash = passwordHash
                    )
                )
            }
            if (!response.isSuccessful) return null

            val body = response.body() ?: return null
            if (body.status.equals("success", ignoreCase = true) && body.user != null) {
                val nowStr = DateTimeUtils.formatMillisForPayload(System.currentTimeMillis())
                val entity = body.user.toEntity(passwordHash).copy(
                    isOnline = true,
                    lastActiveAt = body.user.lastActiveAt ?: nowStr
                )
                userDao.upsert(entity)
                val session = UserSession(entity.username, entity.fullName, entity.role)
                settingsDataStore.saveLoginSession(session.username, session.fullName, session.role)
                return Result.success(session)
            }

            val msg = body.message.orEmpty()
            val isLegacyEndpointError = msg.contains("peralatan", ignoreCase = true)
            if (!isLegacyEndpointError && msg.isNotBlank()) {
                return Result.failure(IllegalStateException(msg))
            }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun sendHeartbeat(username: String) {
        val nowStr = DateTimeUtils.formatMillisForPayload(System.currentTimeMillis())
        userDao.updateOnlineStatus(username, true, nowStr)
        val settings = settingsDataStore.getSettingsOnce()
        pushAuthAction(
            AuthActionRequest(
                action = "heartbeat",
                apiKey = settings.apiKey,
                username = username
            )
        )
    }

    suspend fun syncUsersFromServer(): Result<String> {
        ensureDefaultAdminExists()
        return try {
            val settings = settingsDataStore.getSettingsOnce()
            val response = withContext(Dispatchers.IO) {
                apiService.executeAuthAction(
                    url = settings.scriptUrl,
                    request = AuthActionRequest(
                        action = "list_users",
                        apiKey = settings.apiKey
                    )
                )
            }
            if (!response.isSuccessful) {
                return Result.failure(IllegalStateException("HTTP ${response.code()} saat sinkronisasi user."))
            }
            val body = response.body()
            if (body?.status.equals("success", ignoreCase = true) && body?.users != null) {
                val currentSession = sessionFlow.first()
                val entities = body.users.mapNotNull { dto ->
                    val hash = dto.passwordHash?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val entity = dto.toEntity(hash)
                    if (currentSession != null &&
                        entity.username.equals(currentSession.username, ignoreCase = true)
                    ) {
                        entity.copy(isOnline = true)
                    } else {
                        entity
                    }
                }
                if (entities.isNotEmpty()) {
                    userDao.upsertAll(entities)
                }
                Result.success("Daftar user disinkronkan (${entities.size} akun).")
            } else {
                Result.failure(
                    IllegalStateException(body?.message ?: "Endpoint user belum tersedia di Apps Script.")
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Gagal sinkronisasi user: ${e.localizedMessage ?: "Offline"}")
            )
        }
    }

    suspend fun createUser(
        usernameInput: String,
        fullNameInput: String,
        passwordInput: String,
        role: UserRole
    ): Result<String> {
        val username = usernameInput.trim()
        val fullName = fullNameInput.trim().ifEmpty { username }

        if (username.isEmpty() || username.contains(" ")) {
            return Result.failure(IllegalArgumentException("Username wajib diisi tanpa spasi."))
        }
        if (passwordInput.length < 4) {
            return Result.failure(IllegalArgumentException("Password minimal 4 karakter."))
        }

        val existing = userDao.getByUsername(username)
        if (existing != null) {
            return Result.failure(IllegalStateException("Username '$username' sudah terdaftar."))
        }

        val passwordHash = PasswordUtils.sha256(passwordInput)
        val newUser = UserEntity(
            username = username,
            fullName = fullName,
            passwordHash = passwordHash,
            role = role,
            isOnline = false,
            lastActiveAt = null
        )
        userDao.upsert(newUser)

        val settings = settingsDataStore.getSettingsOnce()
        val remoteSynced = pushAuthAction(
            AuthActionRequest(
                action = "create_user",
                apiKey = settings.apiKey,
                username = username,
                fullName = fullName,
                passwordHash = passwordHash,
                role = role.name
            )
        )

        return if (remoteSynced) {
            Result.success("Akun '$username' (${role.name}) berhasil dibuat & disinkronkan.")
        } else {
            Result.success("Akun '$username' (${role.name}) disimpan di perangkat.")
        }
    }

    suspend fun changePassword(usernameInput: String, newPassword: String): Result<String> {
        val username = usernameInput.trim()
        if (newPassword.length < 4) {
            return Result.failure(IllegalArgumentException("Password baru minimal 4 karakter."))
        }
        val existing = userDao.getByUsername(username)
            ?: return Result.failure(IllegalStateException("Akun '$username' tidak ditemukan."))

        val newHash = PasswordUtils.sha256(newPassword)
        userDao.updatePasswordHash(existing.username, newHash)

        val settings = settingsDataStore.getSettingsOnce()
        val remoteSynced = pushAuthAction(
            AuthActionRequest(
                action = "change_password",
                apiKey = settings.apiKey,
                username = existing.username,
                passwordHash = newHash
            )
        )

        return if (remoteSynced) {
            Result.success("Password untuk '${existing.username}' berhasil diperbarui.")
        } else {
            Result.success("Password untuk '${existing.username}' diperbarui di perangkat.")
        }
    }

    suspend fun deleteUser(targetUsername: String, currentUsername: String): Result<String> {
        if (targetUsername.equals(currentUsername, ignoreCase = true)) {
            return Result.failure(IllegalStateException("Tidak dapat menghapus akun yang sedang login."))
        }

        val target = userDao.getByUsername(targetUsername)
            ?: return Result.failure(IllegalStateException("Akun '$targetUsername' tidak ditemukan."))

        if (target.role == UserRole.ADMIN && userDao.countAdmins() <= 1) {
            return Result.failure(IllegalStateException("Minimal harus ada 1 akun ADMIN."))
        }

        userDao.deleteByUsername(target.username)
        val settings = settingsDataStore.getSettingsOnce()
        pushAuthAction(
            AuthActionRequest(
                action = "delete_user",
                apiKey = settings.apiKey,
                username = target.username
            )
        )
        return Result.success("Akun '${target.username}' berhasil dihapus.")
    }

    suspend fun logout() {
        val session = sessionFlow.first()
        settingsDataStore.clearLoginSession()
        if (session != null) {
            val nowStr = DateTimeUtils.formatMillisForPayload(System.currentTimeMillis())
            userDao.updateOnlineStatus(session.username, false, nowStr)
            val settings = settingsDataStore.getSettingsOnce()
            pushAuthAction(
                AuthActionRequest(
                    action = "logout",
                    apiKey = settings.apiKey,
                    username = session.username
                )
            )
        }
    }

    private suspend fun pushAuthAction(request: AuthActionRequest): Boolean {
        return try {
            val settings = settingsDataStore.getSettingsOnce()
            val response = withContext(Dispatchers.IO) {
                apiService.executeAuthAction(settings.scriptUrl, request)
            }
            response.isSuccessful && response.body()?.status.equals("success", ignoreCase = true)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private fun RemoteUserDto.toEntity(fallbackHash: String): UserEntity {
        val parsedRole = runCatching { UserRole.valueOf(role.uppercase()) }
            .getOrDefault(UserRole.USER)
        return UserEntity(
            username = username.trim(),
            fullName = fullName.trim().ifEmpty { username.trim() },
            passwordHash = passwordHash?.takeIf { it.isNotBlank() } ?: fallbackHash,
            role = parsedRole,
            isOnline = isOnline ?: false,
            lastActiveAt = lastActiveAt
        )
    }
}
