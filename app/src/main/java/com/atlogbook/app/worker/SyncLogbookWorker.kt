package com.atlogbook.app.worker

import android.content.Context
import android.util.Base64
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.atlogbook.app.ATLogbookApplication
import com.atlogbook.app.data.local.SyncStatus
import com.atlogbook.app.data.remote.LogbookRequest
import com.google.gson.JsonSyntaxException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class SyncLogbookWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as ATLogbookApplication).container
        val logbookDao = container.database.logbookDao()
        val settingsDataStore = container.settingsDataStore
        val apiService = container.apiService

        logbookDao.resetStuckUploading("Sinkronisasi terhenti sebelumnya. Silakan coba lagi.")

        val itemsToSync = logbookDao.getPendingAndFailed()
        if (itemsToSync.isEmpty()) {
            return Result.success()
        }

        val settings = settingsDataStore.getSettingsOnce()
        val scriptUrl = settings.scriptUrl
        val apiKey = settings.apiKey

        var shouldRetry = false

        for (item in itemsToSync) {
            logbookDao.updateSyncStatus(
                id = item.id,
                status = SyncStatus.UPLOADING,
                errorMessage = null,
                rowNumber = item.rowNumber
            )

            try {
                val base64Image = encodeImageToBase64(item.collageFilePath)
                val request = LogbookRequest(
                    apiKey = apiKey,
                    peralatan = item.peralatan,
                    kategori = item.kategori,
                    lokasi = item.lokasi,
                    tindakan = item.tindakan,
                    tglJamKerusakan = item.tglJamKerusakan,
                    tglJamSelesai = item.tglJamSelesai,
                    petugas = item.petugas,
                    dokumentasiBase64 = base64Image,
                    submittedByUsername = item.submittedByUsername.orEmpty(),
                    submittedByName = item.submittedByName.orEmpty()
                )

                val response = apiService.submitLogbook(
                    url = scriptUrl,
                    request = request
                )

                if (response.isSuccessful) {
                    val body = response.body()
                    if (body?.status.equals("success", ignoreCase = true)) {
                        logbookDao.updateSyncStatus(
                            id = item.id,
                            status = SyncStatus.SYNCED,
                            errorMessage = null,
                            rowNumber = body?.rowNumber
                        )
                    } else {
                        val serverMsg = body?.message?.takeIf { it.isNotBlank() }
                            ?: "Server menolak data (status: ${body?.status ?: "unknown"})"
                        logbookDao.updateSyncStatus(
                            id = item.id,
                            status = SyncStatus.FAILED,
                            errorMessage = serverMsg
                        )
                    }
                } else {
                    val errText = runCatching { response.errorBody()?.string()?.take(200) }.getOrNull()
                    val message = buildString {
                        append("HTTP ${response.code()}")
                        if (!errText.isNullOrBlank()) {
                            append(": $errText")
                        }
                    }
                    logbookDao.updateSyncStatus(
                        id = item.id,
                        status = SyncStatus.FAILED,
                        errorMessage = message
                    )
                    if (response.code() >= 500) {
                        shouldRetry = true
                    }
                }
            } catch (e: CancellationException) {
                logbookDao.updateSyncStatus(
                    id = item.id,
                    status = SyncStatus.PENDING,
                    errorMessage = null
                )
                throw e
            } catch (e: IOException) {
                logbookDao.updateSyncStatus(
                    id = item.id,
                    status = SyncStatus.FAILED,
                    errorMessage = "Gangguan jaringan/timeout: ${e.localizedMessage ?: "Coba lagi"}"
                )
                shouldRetry = true
            } catch (e: JsonSyntaxException) {
                logbookDao.updateSyncStatus(
                    id = item.id,
                    status = SyncStatus.FAILED,
                    errorMessage = "Respons server bukan JSON valid. Pastikan Apps Script Web App dapat diakses publik (Anyone)."
                )
            } catch (e: Exception) {
                logbookDao.updateSyncStatus(
                    id = item.id,
                    status = SyncStatus.FAILED,
                    errorMessage = e.localizedMessage ?: "Terjadi kesalahan saat mengunggah."
                )
            }
        }

        return if (shouldRetry && runAttemptCount < MAX_RETRY_ATTEMPTS) {
            Result.retry()
        } else {
            Result.success()
        }
    }

    private suspend fun encodeImageToBase64(filePath: String?): String = withContext(Dispatchers.IO) {
        if (filePath.isNullOrBlank()) return@withContext ""
        val file = File(filePath)
        if (!file.exists() || !file.isFile) return@withContext ""
        val bytes = file.readBytes()
        Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    companion object {
        private const val MAX_RETRY_ATTEMPTS = 3
    }
}

