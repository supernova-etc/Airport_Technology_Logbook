package com.atlogbook.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import com.atlogbook.app.data.local.LogbookEntity
import com.atlogbook.app.data.local.SyncStatus
import com.atlogbook.app.data.local.UserRole
import com.atlogbook.app.data.remote.ListLogbooksResponse
import com.atlogbook.app.data.repository.AuthRepository
import com.atlogbook.app.data.repository.LogbookRepository
import com.atlogbook.app.util.DateTimeUtils
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.ceil
import kotlin.math.max

data class LogbookDisplayItem(
    val uniqueKey: String,
    val localId: Long?,
    val peralatan: String,
    val kategori: String,
    val lokasi: String,
    val tindakan: String,
    val tglJamKerusakan: String,
    val tglJamSelesai: String,
    val durasiJam: Double?,
    val petugas: String,
    val submittedByName: String,
    val submittedByUsername: String?,
    val localImagePath: String?,
    val remoteImageUrl: String?,
    val syncStatus: SyncStatus,
    val errorMessage: String?,
    val rowNumber: Int?,
    val sheetName: String?
)

data class HistoryFilterAndPageState(
    val currentPage: Int = 1,
    val pageSize: Int = PAGE_SIZE,
    val startDate: String? = null,
    val endDate: String? = null
) {
    val hasDateFilter: Boolean
        get() = !startDate.isNullOrBlank() || !endDate.isNullOrBlank()

    companion object {
        const val PAGE_SIZE = 10
    }
}

data class HistoryUiSnapshot(
    val items: List<LogbookDisplayItem> = emptyList(),
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val totalCount: Int = 0,
    val startDate: String? = null,
    val endDate: String? = null
) {
    val hasDateFilter: Boolean
        get() = !startDate.isNullOrBlank() || !endDate.isNullOrBlank()
}

class HistoryViewModel(
    private val logbookRepository: LogbookRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _filterPageState = MutableStateFlow(HistoryFilterAndPageState())
    private val _remoteResponse = MutableStateFlow<ListLogbooksResponse?>(null)

    private val _isLoadingRemote = MutableStateFlow(false)
    val isLoadingRemote: StateFlow<Boolean> = _isLoadingRemote.asStateFlow()

    private val _remoteWarning = MutableStateFlow<String?>(null)
    val remoteWarning: StateFlow<String?> = _remoteWarning.asStateFlow()

    private val _deletingKeys = MutableStateFlow<Set<String>>(emptySet())
    val deletingKeys: StateFlow<Set<String>> = _deletingKeys.asStateFlow()

    private val _selectedItemKey = MutableStateFlow<String?>(null)

    val uiSnapshot: StateFlow<HistoryUiSnapshot> = combine(
        logbookRepository.observeAllLogbooks(),
        _remoteResponse,
        _filterPageState,
        authRepository.sessionFlow
    ) { localEntries, remoteResp, filterPage, session ->
        if (session == null) {
            return@combine HistoryUiSnapshot()
        }

        val isAdmin = session.role == UserRole.ADMIN
        val scopedLocal = localEntries.filter { entry ->
            val matchesRole = isAdmin ||
                entry.submittedByUsername.equals(session.username, ignoreCase = true)
            val matchesDate = matchesDateRange(
                entry.tglJamKerusakan,
                filterPage.startDate,
                filterPage.endDate
            )
            matchesRole && matchesDate
        }

        if (remoteResp == null) {
            // Offline fallback: paginate local entries 10 per page
            val totalCount = scopedLocal.size
            val totalPages = max(1, ceil(totalCount.toDouble() / filterPage.pageSize).toInt())
            val safePage = filterPage.currentPage.coerceIn(1, totalPages)
            val startIdx = (safePage - 1) * filterPage.pageSize
            val pageSlice = scopedLocal.drop(startIdx).take(filterPage.pageSize)

            HistoryUiSnapshot(
                items = pageSlice.map { it.toDisplayItem() },
                currentPage = safePage,
                totalPages = totalPages,
                totalCount = totalCount,
                startDate = filterPage.startDate,
                endDate = filterPage.endDate
            )
        } else {
            val remoteList = remoteResp.logbooks.orEmpty()
            val remoteTotalCount = remoteResp.totalCount ?: remoteList.size
            val remoteTotalPages = max(1, remoteResp.totalPages ?: 1)
            val remotePage = (remoteResp.page ?: filterPage.currentPage).coerceIn(1, remoteTotalPages)

            val syncedLocalByMatch = scopedLocal.filter { it.syncStatus == SyncStatus.SYNCED }
            val remoteMapped = remoteList.mapIndexed { idx, dto ->
                val matchingLocal = syncedLocalByMatch.firstOrNull { local ->
                    local.rowNumber == dto.rowNumber &&
                        local.peralatan == dto.peralatan &&
                        local.tglJamKerusakan.take(16) == dto.tglJamKerusakan.orEmpty().take(16)
                }
                val localFile = matchingLocal?.collageFilePath?.takeIf { File(it).exists() }
                val submitterDisplay = dto.submittedByName?.takeIf { it.isNotBlank() }
                    ?: dto.submittedByUsername?.takeIf { it.isNotBlank() }
                    ?: matchingLocal?.submittedByName?.takeIf { it.isNotBlank() }
                    ?: matchingLocal?.submittedByUsername?.takeIf { it.isNotBlank() }
                    ?: "Tidak tercatat"

                LogbookDisplayItem(
                    uniqueKey = "remote_${dto.sheetName.orEmpty()}_${dto.rowNumber ?: idx}_${dto.peralatan.orEmpty()}",
                    localId = matchingLocal?.id,
                    peralatan = dto.peralatan.orEmpty(),
                    kategori = dto.kategori.orEmpty(),
                    lokasi = dto.lokasi ?: "-",
                    tindakan = dto.tindakan ?: "-",
                    tglJamKerusakan = dto.tglJamKerusakan.orEmpty(),
                    tglJamSelesai = dto.tglJamSelesai.orEmpty(),
                    durasiJam = dto.durasiJam,
                    petugas = dto.petugas ?: "-",
                    submittedByName = submitterDisplay,
                    submittedByUsername = dto.submittedByUsername ?: matchingLocal?.submittedByUsername,
                    localImagePath = localFile,
                    remoteImageUrl = dto.imageUrl,
                    syncStatus = SyncStatus.SYNCED,
                    errorMessage = null,
                    rowNumber = dto.rowNumber,
                    sheetName = dto.sheetName
                )
            }

            // Show pending/failed local queue items at top of Page 1 so nothing is hidden
            val unsyncedOnPageOne = if (remotePage == 1) {
                scopedLocal
                    .filter { it.syncStatus != SyncStatus.SYNCED }
                    .map { it.toDisplayItem() }
            } else {
                emptyList()
            }

            HistoryUiSnapshot(
                items = unsyncedOnPageOne + remoteMapped,
                currentPage = remotePage,
                totalPages = remoteTotalPages,
                totalCount = remoteTotalCount + if (remotePage == 1) unsyncedOnPageOne.size else 0,
                startDate = filterPage.startDate,
                endDate = filterPage.endDate
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HistoryUiSnapshot()
    )

    val selectedDetailItem: StateFlow<LogbookDisplayItem?> = combine(
        uiSnapshot,
        _selectedItemKey
    ) { snapshot, key ->
        if (key == null) null else snapshot.items.firstOrNull { it.uniqueKey == key }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null
    )

    val unsyncedCount: StateFlow<Int> = combine(
        logbookRepository.observeAllLogbooks(),
        authRepository.sessionFlow
    ) { entries, session ->
        if (session == null) {
            0
        } else {
            val isAdmin = session.role == UserRole.ADMIN
            entries.count { entry ->
                val isUnsynced = entry.syncStatus != SyncStatus.SYNCED
                val matchesScope = isAdmin ||
                    entry.submittedByUsername.equals(session.username, ignoreCase = true)
                isUnsynced && matchesScope
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = 0
    )

    val isSyncing: StateFlow<Boolean> = combine(
        logbookRepository.observeAllLogbooks(),
        logbookRepository.observeSyncWorkInfo(),
        _isLoadingRemote
    ) { entries, workInfos, loadingRemote ->
        val hasUploadingItem = entries.any { it.syncStatus == SyncStatus.UPLOADING }
        val workerRunning = workInfos.any { it.state == WorkInfo.State.RUNNING }
        hasUploadingItem || workerRunning || loadingRemote
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = false
    )

    private val _snackbarEvents = MutableSharedFlow<String>()
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    fun selectDetailItem(uniqueKey: String) {
        _selectedItemKey.value = uniqueKey
    }

    fun clearSelectedDetailItem() {
        _selectedItemKey.value = null
    }

    fun setStartDate(isoDate: String) {
        _filterPageState.update { state ->
            val currentEnd = state.endDate
            val nextEnd = if (currentEnd.isNullOrBlank() || currentEnd < isoDate) isoDate else currentEnd
            state.copy(
                currentPage = 1,
                startDate = isoDate,
                endDate = nextEnd
            )
        }
        refreshRemoteLogbooks(targetPage = 1)
    }

    fun setEndDate(isoDate: String) {
        _filterPageState.update { state ->
            val currentStart = state.startDate
            val nextStart = if (currentStart.isNullOrBlank() || currentStart > isoDate) isoDate else currentStart
            state.copy(
                currentPage = 1,
                startDate = nextStart,
                endDate = isoDate
            )
        }
        refreshRemoteLogbooks(targetPage = 1)
    }

    fun filterToday() {
        val today = DateTimeUtils.todayIsoDate()
        _filterPageState.update { state ->
            state.copy(
                currentPage = 1,
                startDate = today,
                endDate = today
            )
        }
        refreshRemoteLogbooks(targetPage = 1)
    }

    fun clearDateFilter() {
        _filterPageState.update { state ->
            state.copy(
                currentPage = 1,
                startDate = null,
                endDate = null
            )
        }
        refreshRemoteLogbooks(targetPage = 1)
    }

    fun goToPreviousPage() {
        val current = uiSnapshot.value.currentPage
        if (current <= 1 || _isLoadingRemote.value) return
        val prevPage = current - 1
        _filterPageState.update { it.copy(currentPage = prevPage) }
        refreshRemoteLogbooks(targetPage = prevPage)
    }

    fun goToNextPage() {
        val snap = uiSnapshot.value
        if (snap.currentPage >= snap.totalPages || _isLoadingRemote.value) return
        val nextPage = snap.currentPage + 1
        _filterPageState.update { it.copy(currentPage = nextPage) }
        refreshRemoteLogbooks(targetPage = nextPage)
    }

    fun refreshRemoteLogbooks(targetPage: Int = _filterPageState.value.currentPage) {
        _isLoadingRemote.value = true
        viewModelScope.launch {
            val session = authRepository.sessionFlow.first()
            val usernameFilter = if (session?.role == UserRole.ADMIN) null else session?.username
            val filter = _filterPageState.value

            val result = logbookRepository.fetchRemoteLogbooks(
                page = targetPage,
                pageSize = filter.pageSize,
                startDate = filter.startDate,
                endDate = filter.endDate,
                usernameFilter = usernameFilter
            )
            _isLoadingRemote.value = false
            result.onSuccess { response ->
                _remoteResponse.value = response
                _remoteWarning.value = null
                response.page?.let { actualPage ->
                    _filterPageState.update { it.copy(currentPage = actualPage) }
                }
            }.onFailure { err ->
                _remoteWarning.value = err.message
            }
        }
    }

    fun syncNow() {
        logbookRepository.enqueueSync()
        refreshRemoteLogbooks()
        viewModelScope.launch {
            _snackbarEvents.emit("Menyinkronkan & memuat halaman ${uiSnapshot.value.currentPage}...")
        }
    }

    fun retryItem(localId: Long) {
        viewModelScope.launch {
            logbookRepository.retryLogbook(localId)
            _snackbarEvents.emit("Mengulang sinkronisasi logbook...")
        }
    }

    fun deleteItem(item: LogbookDisplayItem, onDeletedNavigateBack: (() -> Unit)? = null) {
        if (item.uniqueKey in _deletingKeys.value) return
        _deletingKeys.update { it + item.uniqueKey }
        viewModelScope.launch {
            try {
                val result = logbookRepository.deleteEntry(
                    localId = item.localId,
                    syncStatus = item.syncStatus,
                    rowNumber = item.rowNumber,
                    tglJamKerusakan = item.tglJamKerusakan,
                    peralatan = item.peralatan,
                    localImagePath = item.localImagePath
                )
                result.onSuccess { message ->
                    if (_selectedItemKey.value == item.uniqueKey) {
                        _selectedItemKey.value = null
                    }
                    onDeletedNavigateBack?.invoke()
                    _snackbarEvents.emit(message)
                    refreshRemoteLogbooks()
                }.onFailure { error ->
                    _snackbarEvents.emit(error.message ?: "Gagal menghapus logbook.")
                }
            } finally {
                _deletingKeys.update { it - item.uniqueKey }
            }
        }
    }

    private fun matchesDateRange(
        tglJamKerusakan: String,
        startDate: String?,
        endDate: String?
    ): Boolean {
        if (startDate.isNullOrBlank() && endDate.isNullOrBlank()) return true
        val dateOnly = tglJamKerusakan.trim().take(10)
        if (dateOnly.length < 10) return false
        if (!startDate.isNullOrBlank() && dateOnly < startDate) return false
        if (!endDate.isNullOrBlank() && dateOnly > endDate) return false
        return true
    }

    private fun LogbookEntity.toDisplayItem(): LogbookDisplayItem {
        val submitterDisplay = submittedByName?.takeIf { it.isNotBlank() }
            ?: submittedByUsername?.takeIf { it.isNotBlank() }
            ?: "Perangkat Ini"
        return LogbookDisplayItem(
            uniqueKey = "local_$id",
            localId = id,
            peralatan = peralatan,
            kategori = kategori,
            lokasi = lokasi,
            tindakan = tindakan,
            tglJamKerusakan = tglJamKerusakan,
            tglJamSelesai = tglJamSelesai,
            durasiJam = null,
            petugas = petugas,
            submittedByName = submitterDisplay,
            submittedByUsername = submittedByUsername,
            localImagePath = collageFilePath?.takeIf { File(it).exists() },
            remoteImageUrl = null,
            syncStatus = syncStatus,
            errorMessage = errorMessage,
            rowNumber = rowNumber,
            sheetName = null
        )
    }
}
