package com.atlogbook.app.data.repository

import android.content.Context
import android.util.Base64
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.atlogbook.app.data.local.LogbookDao
import com.atlogbook.app.data.local.LogbookEntity
import com.atlogbook.app.data.local.SettingsDataStore
import com.atlogbook.app.data.local.SyncStatus
import com.atlogbook.app.data.remote.AppsScriptApiService
import com.atlogbook.app.data.remote.DeleteLogbookRequest
import com.atlogbook.app.data.remote.ListLogbooksRequest
import com.atlogbook.app.data.remote.ListLogbooksResponse
import com.atlogbook.app.data.remote.UpdateLogbookRequest
import com.atlogbook.app.worker.SyncLogbookWorker
import com.google.gson.JsonSyntaxException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class LogbookRepository(
    private val context: Context,
    private val logbookDao: LogbookDao,
    private val settingsDataStore: SettingsDataStore,
    private val apiService: AppsScriptApiService
) {
    private val workManager: WorkManager
        get() = WorkManager.getInstance(context.applicationContext)

    fun observeAllLogbooks(): Flow<List<LogbookEntity>> = logbookDao.observeAll()

    fun observeUnsyncedCount(): Flow<Int> = logbookDao.observeUnsyncedCount()

    fun observeSyncWorkInfo(): Flow<List<WorkInfo>> =
        workManager.getWorkInfosForUniqueWorkFlow(SYNC_WORK_NAME)

    suspend fun saveLogbookAndScheduleSync(entity: LogbookEntity): Long {
        val insertedId = logbookDao.insert(entity.copy(syncStatus = SyncStatus.PENDING))
        enqueueSync()
        return insertedId
    }

    suspend fun retryLogbook(id: Long) {
        logbookDao.updateSyncStatus(
            id = id,
            status = SyncStatus.PENDING,
            errorMessage = null,
            rowNumber = null
        )
        enqueueSync()
    }

    suspend fun updateEntry(
        localId: Long?,
        syncStatus: SyncStatus,
        originalRowNumber: Int?,
        originalSheetName: String?,
        originalPeralatan: String,
        originalTglJamKerusakan: String,
        peralatan: String,
        kategori: String,
        lokasi: String,
        tindakan: String,
        tglJamKerusakan: String,
        tglJamSelesai: String,
        petugas: String,
        imageAction: String,
        oldLocalImagePath: String?,
        newLocalImagePath: String?
    ): Result<String> {
        if (syncStatus == SyncStatus.SYNCED && originalRowNumber != null) {
            try {
                val base64Image = if (imageAction == "replace" && !newLocalImagePath.isNullOrBlank()) {
                    withContext(Dispatchers.IO) {
                        val file = File(newLocalImagePath)
                        if (file.exists() && file.isFile) {
                            Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
                        } else {
                            ""
                        }
                    }
                } else {
                    ""
                }

                val settings = settingsDataStore.getSettingsOnce()
                val response = withContext(Dispatchers.IO) {
                    apiService.updateLogbook(
                        url = settings.scriptUrl,
                        request = UpdateLogbookRequest(
                            apiKey = settings.apiKey,
                            originalRowNumber = originalRowNumber,
                            originalSheetName = originalSheetName,
                            originalPeralatan = originalPeralatan,
                            originalTglJamKerusakan = originalTglJamKerusakan,
                            peralatan = peralatan,
                            kategori = kategori,
                            lokasi = lokasi,
                            tindakan = tindakan,
                            tglJamKerusakan = tglJamKerusakan,
                            tglJamSelesai = tglJamSelesai,
                            petugas = petugas,
                            imageAction = imageAction,
                            dokumentasiBase64 = base64Image
                        )
                    )
                }

                if (!response.isSuccessful) {
                    val errText = runCatching { response.errorBody()?.string()?.take(200) }.getOrNull()
                    return Result.failure(
                        IllegalStateException(
                            "Gagal memperbarui Spreadsheet (HTTP ${response.code()})${if (!errText.isNullOrBlank()) ": $errText" else ""}"
                        )
                    )
                }

                val body = response.body()
                if (!body?.status.equals("success", ignoreCase = true)) {
                    return Result.failure(
                        IllegalStateException(
                            body?.message?.takeIf { it.isNotBlank() }
                                ?: "Apps Script gagal memperbarui data."
                        )
                    )
                }

                val finalLocalPath = when (imageAction) {
                    "replace" -> {
                        if (oldLocalImagePath != null && oldLocalImagePath != newLocalImagePath) {
                            runCatching { File(oldLocalImagePath).takeIf { it.exists() }?.delete() }
                        }
                        newLocalImagePath
                    }
                    "remove" -> {
                        oldLocalImagePath?.let { p ->
                            runCatching { File(p).takeIf { it.exists() }?.delete() }
                        }
                        null
                    }
                    else -> oldLocalImagePath
                }

                if (localId != null) {
                    logbookDao.getById(localId)?.let { existing ->
                        logbookDao.update(
                            existing.copy(
                                peralatan = peralatan,
                                kategori = kategori,
                                lokasi = lokasi,
                                tindakan = tindakan,
                                tglJamKerusakan = tglJamKerusakan,
                                tglJamSelesai = tglJamSelesai,
                                petugas = petugas,
                                collageFilePath = finalLocalPath,
                                rowNumber = body?.rowNumber ?: existing.rowNumber
                            )
                        )
                    }
                }

                return Result.success(
                    body?.message?.takeIf { it.isNotBlank() }
                        ?: "Data logbook berhasil diperbarui."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                return Result.failure(
                    IllegalStateException("Tidak dapat terhubung ke server untuk memperbarui data.")
                )
            } catch (e: JsonSyntaxException) {
                return Result.failure(
                    IllegalStateException("Respons server tidak valid. Pastikan Apps Script terbaru sudah di-deploy.")
                )
            } catch (e: Exception) {
                return Result.failure(
                    IllegalStateException(e.localizedMessage ?: "Gagal memperbarui logbook.")
                )
            }
        } else {
            // Update local PENDING / FAILED entry and re-enqueue sync
            val finalLocalPath = when (imageAction) {
                "replace" -> {
                    if (oldLocalImagePath != null && oldLocalImagePath != newLocalImagePath) {
                        runCatching { File(oldLocalImagePath).takeIf { it.exists() }?.delete() }
                    }
                    newLocalImagePath
                }
                "remove" -> {
                    oldLocalImagePath?.let { p ->
                        runCatching { File(p).takeIf { it.exists() }?.delete() }
                    }
                    null
                }
                else -> oldLocalImagePath
            }

            if (localId != null) {
                logbookDao.getById(localId)?.let { existing ->
                    logbookDao.update(
                        existing.copy(
                            peralatan = peralatan,
                            kategori = kategori,
                            lokasi = lokasi,
                            tindakan = tindakan,
                            tglJamKerusakan = tglJamKerusakan,
                            tglJamSelesai = tglJamSelesai,
                            petugas = petugas,
                            collageFilePath = finalLocalPath,
                            syncStatus = SyncStatus.PENDING,
                            errorMessage = null
                        )
                    )
                }
            }
            enqueueSync()
            return Result.success("Perubahan disimpan lokal & dijadwalkan untuk sinkronisasi.")
        }
    }

    suspend fun fetchRemoteLogbooks(
        page: Int = 1,
        pageSize: Int = 10,
        startDate: String? = null,
        endDate: String? = null,
        usernameFilter: String? = null
    ): Result<ListLogbooksResponse> {
        return try {
            val settings = settingsDataStore.getSettingsOnce()
            val response = withContext(Dispatchers.IO) {
                apiService.listLogbooks(
                    url = settings.scriptUrl,
                    request = ListLogbooksRequest(
                        apiKey = settings.apiKey,
                        page = page,
                        pageSize = pageSize,
                        startDate = startDate?.takeIf { it.isNotBlank() },
                        endDate = endDate?.takeIf { it.isNotBlank() },
                        username = usernameFilter?.takeIf { it.isNotBlank() }
                    )
                )
            }
            if (!response.isSuccessful) {
                return Result.failure(
                    IllegalStateException("HTTP ${response.code()} saat memuat data dari Spreadsheet.")
                )
            }
            val body = response.body()
            if (body?.status.equals("success", ignoreCase = true) && body?.logbooks != null) {
                Result.success(body)
            } else {
                Result.failure(
                    IllegalStateException(
                        body?.message?.takeIf { it.isNotBlank() }
                            ?: "Endpoint monitoring belum tersedia di Apps Script."
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.failure(IllegalStateException("Tidak dapat terhubung ke server (mode offline)."))
        } catch (e: JsonSyntaxException) {
            Result.failure(IllegalStateException("Respons server bukan JSON valid."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Gagal memuat riwayat server."))
        }
    }

    suspend fun deleteEntry(
        localId: Long?,
        syncStatus: SyncStatus,
        rowNumber: Int?,
        tglJamKerusakan: String,
        peralatan: String,
        localImagePath: String?
    ): Result<String> {
        if (syncStatus == SyncStatus.SYNCED && rowNumber != null) {
            try {
                val settings = settingsDataStore.getSettingsOnce()
                val response = withContext(Dispatchers.IO) {
                    apiService.deleteLogbook(
                        url = settings.scriptUrl,
                        request = DeleteLogbookRequest(
                            apiKey = settings.apiKey,
                            rowNumber = rowNumber,
                            tglJamKerusakan = tglJamKerusakan,
                            peralatan = peralatan
                        )
                    )
                }

                if (!response.isSuccessful) {
                    val errText = runCatching { response.errorBody()?.string()?.take(200) }.getOrNull()
                    return Result.failure(
                        IllegalStateException(
                            "Gagal menghapus baris Spreadsheet (HTTP ${response.code()})${if (!errText.isNullOrBlank()) ": $errText" else ""}"
                        )
                    )
                }

                val body = response.body()
                if (!body?.status.equals("success", ignoreCase = true)) {
                    return Result.failure(
                        IllegalStateException(
                            body?.message?.takeIf { it.isNotBlank() }
                                ?: "Apps Script gagal menghapus baris."
                        )
                    )
                }

                val actualDeletedRow = body?.rowNumber ?: rowNumber
                deleteLocalFileAndRecord(localId, localImagePath)
                if (tglJamKerusakan.length >= 7) {
                    logbookDao.decrementRowNumbersAfter(
                        deletedRowNumber = actualDeletedRow,
                        yearMonthPrefix = tglJamKerusakan.substring(0, 7)
                    )
                }
                return Result.success(
                    body?.message?.takeIf { it.isNotBlank() }
                        ?: "Logbook & baris Sheet #$actualDeletedRow berhasil dihapus."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                return Result.failure(
                    IllegalStateException("Tidak dapat terhubung ke server untuk menghapus baris Spreadsheet.")
                )
            } catch (e: JsonSyntaxException) {
                return Result.failure(
                    IllegalStateException("Respons server tidak valid. Pastikan kode Apps Script terbaru sudah di-deploy.")
                )
            } catch (e: Exception) {
                return Result.failure(
                    IllegalStateException(e.localizedMessage ?: "Gagal menghapus baris Spreadsheet.")
                )
            }
        } else {
            deleteLocalFileAndRecord(localId, localImagePath)
            return Result.success("Logbook '$peralatan' dihapus dari riwayat lokal.")
        }
    }

    private suspend fun deleteLocalFileAndRecord(localId: Long?, localImagePath: String?) {
        localImagePath?.let { path ->
            runCatching { File(path).takeIf { it.exists() }?.delete() }
        }
        if (localId != null) {
            logbookDao.deleteById(localId)
        }
    }

    fun enqueueSync() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<SyncLogbookWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                BACKOFF_DELAY_SECONDS,
                TimeUnit.SECONDS
            )
            .build()

        workManager.enqueueUniqueWork(
            SYNC_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }

    companion object {
        const val SYNC_WORK_NAME = "at_logbook_sync_work"
        private const val BACKOFF_DELAY_SECONDS = 30L
    }
}
