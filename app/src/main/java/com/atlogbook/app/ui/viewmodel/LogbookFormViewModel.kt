package com.atlogbook.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlogbook.app.data.local.LogbookEntity
import com.atlogbook.app.data.local.SettingsDataStore
import com.atlogbook.app.data.local.SyncStatus
import com.atlogbook.app.data.local.UserSession
import com.atlogbook.app.data.repository.AuthRepository
import com.atlogbook.app.data.repository.LogbookRepository
import com.atlogbook.app.data.repository.SettingsRepository
import com.atlogbook.app.util.DateTimeUtils
import com.atlogbook.app.util.ImageProcessor
import com.atlogbook.app.util.LogbookConstants
import com.atlogbook.app.util.TechnicianFormatter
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
import java.io.File

data class LogbookFormUiState(
    val peralatan: String = "",
    val kategori: String = "",
    val lokasi: String = "",
    val tindakan: String = "",
    val kerusakanMillis: Long? = null,
    val selesaiMillis: Long? = null,
    val imageFilePath: String? = null,
    val imageSizeKb: Int? = null,
    val isProcessingImage: Boolean = false,
    val availableEquipments: List<String> = LogbookConstants.PERALATAN_OPTIONS,
    val availableCategories: List<String> = LogbookConstants.KATEGORI_OPTIONS,
    val availableTechnicians: List<String> = SettingsDataStore.DEFAULT_TECHNICIANS,
    val selectedTechnicians: Set<String> = emptySet(),
    val otherTechnicianText: String = "",
    val isSaving: Boolean = false,
    val peralatanError: String? = null,
    val kategoriError: String? = null,
    val lokasiError: String? = null,
    val tindakanError: String? = null,
    val kerusakanError: String? = null,
    val selesaiError: String? = null,
    val petugasError: String? = null
) {
    val kerusakanDisplay: String
        get() = kerusakanMillis?.let { DateTimeUtils.formatMillisForPayload(it) }.orEmpty()

    val selesaiDisplay: String
        get() = selesaiMillis?.let { DateTimeUtils.formatMillisForPayload(it) }.orEmpty()

    val isTimeOrderValid: Boolean
        get() {
            val start = kerusakanMillis ?: return true
            val end = selesaiMillis ?: return true
            return end >= start
        }

    val outageDurationText: String
        get() {
            val start = kerusakanMillis
            val end = selesaiMillis
            return if (start != null && end != null && end >= start) {
                DateTimeUtils.formatOutageHoursText(start, end)
            } else {
                "Estimasi Jam Ops.Terputus: 0.00 jam"
            }
        }

    val formattedPetugasPreview: String
        get() {
            val orderedSelected = availableTechnicians.filter { it in selectedTechnicians } +
                selectedTechnicians.filter { it !in availableTechnicians }
            return TechnicianFormatter.format(orderedSelected, otherTechnicianText)
        }
}

class LogbookFormViewModel(
    private val logbookRepository: LogbookRepository,
    private val settingsRepository: SettingsRepository,
    private val authRepository: AuthRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(LogbookFormUiState())
    val uiState: StateFlow<LogbookFormUiState> = _uiState.asStateFlow()

    val unsyncedCount: StateFlow<Int> = logbookRepository.observeUnsyncedCount()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = 0
        )

    private val _snackbarEvents = MutableSharedFlow<String>()
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    private var currentSession: UserSession? = null

    init {
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                _uiState.update { state ->
                    val validSelected = state.selectedTechnicians
                        .filter { name -> settings.defaultTechnicians.any { it.equals(name, ignoreCase = true) } }
                        .toSet()
                    state.copy(
                        availableEquipments = settings.allEquipments,
                        availableCategories = settings.allCategories,
                        availableTechnicians = settings.defaultTechnicians,
                        selectedTechnicians = validSelected
                    )
                }
            }
        }
        viewModelScope.launch {
            authRepository.sessionFlow.collect { session ->
                currentSession = session
            }
        }
    }

    fun onPeralatanChange(value: String) {
        _uiState.update { it.copy(peralatan = value, peralatanError = null) }
    }

    fun addCustomEquipment(name: String) {
        viewModelScope.launch {
            settingsRepository.addCustomEquipment(name)
        }
    }

    fun onKategoriChange(value: String) {
        _uiState.update { it.copy(kategori = value, kategoriError = null) }
    }

    fun addCustomCategory(name: String) {
        viewModelScope.launch {
            settingsRepository.addCustomCategory(name)
        }
    }

    fun onLokasiChange(value: String) {
        _uiState.update { it.copy(lokasi = value, lokasiError = null) }
    }

    fun onTindakanChange(value: String) {
        _uiState.update { it.copy(tindakan = value, tindakanError = null) }
    }

    fun onKerusakanSelected(millis: Long) {
        _uiState.update { state ->
            val timeError = validateTimeOrder(millis, state.selesaiMillis)
            state.copy(
                kerusakanMillis = millis,
                kerusakanError = null,
                selesaiError = timeError
            )
        }
    }

    fun setKerusakanNow() {
        onKerusakanSelected(System.currentTimeMillis())
    }

    fun onSelesaiSelected(millis: Long) {
        _uiState.update { state ->
            val timeError = validateTimeOrder(state.kerusakanMillis, millis)
            state.copy(
                selesaiMillis = millis,
                selesaiError = timeError
            )
        }
    }

    fun setSelesaiNow() {
        onSelesaiSelected(System.currentTimeMillis())
    }

    fun toggleTechnician(name: String) {
        _uiState.update { state ->
            val updated = if (name in state.selectedTechnicians) {
                state.selectedTechnicians - name
            } else {
                state.selectedTechnicians + name
            }
            state.copy(selectedTechnicians = updated, petugasError = null)
        }
    }

    fun onOtherTechnicianChange(value: String) {
        _uiState.update { it.copy(otherTechnicianText = value, petugasError = null) }
    }

    fun setPhoto(context: Context, uri: Uri) {
        val appContext = context.applicationContext
        val previousPath = _uiState.value.imageFilePath
        _uiState.update { it.copy(isProcessingImage = true) }

        viewModelScope.launch {
            runCatching {
                ImageProcessor.processSingleImage(appContext, uri)
            }.onSuccess { result ->
                if (previousPath != null && previousPath != result.file.absolutePath) {
                    deleteTempFileIfPresent(previousPath)
                }
                _uiState.update {
                    it.copy(
                        imageFilePath = result.file.absolutePath,
                        imageSizeKb = (result.sizeBytes / 1024).coerceAtLeast(1),
                        isProcessingImage = false
                    )
                }
            }.onFailure { error ->
                _uiState.update { it.copy(isProcessingImage = false) }
                _snackbarEvents.emit(
                    "Gagal memproses gambar: ${error.localizedMessage ?: "Format gambar tidak didukung"}"
                )
            }
        }
    }

    fun clearPhoto() {
        val oldPath = _uiState.value.imageFilePath
        deleteTempFileIfPresent(oldPath)
        _uiState.update {
            it.copy(
                imageFilePath = null,
                imageSizeKb = null,
                isProcessingImage = false
            )
        }
    }

    fun submitLogbook() {
        val state = _uiState.value
        if (state.isSaving || state.isProcessingImage) return

        val peralatanError = if (state.peralatan.isBlank()) "Peralatan wajib diisi" else null
        val kategoriError = if (state.kategori.isBlank()) "Kategori wajib diisi" else null
        val lokasiError = if (state.lokasi.isBlank()) "Lokasi wajib diisi" else null
        val tindakanError = if (state.tindakan.isBlank()) "Tindakan wajib diisi" else null
        val kerusakanError = if (state.kerusakanMillis == null) "Tgl/Jam Kerusakan wajib diisi" else null
        val selesaiError = when {
            state.selesaiMillis == null -> "Tgl/Jam Selesai wajib diisi"
            state.kerusakanMillis != null && state.selesaiMillis < state.kerusakanMillis ->
                "Tgl/Jam Selesai tidak boleh lebih awal dari Tgl/Jam Kerusakan"
            else -> null
        }

        val formattedPetugas = state.formattedPetugasPreview
        val petugasError = if (formattedPetugas.isBlank()) {
            "Pilih minimal 1 petugas atau isi Petugas Lainnya"
        } else {
            null
        }

        val hasError = listOf(
            peralatanError,
            kategoriError,
            lokasiError,
            tindakanError,
            kerusakanError,
            selesaiError,
            petugasError
        ).any { it != null }

        if (hasError) {
            _uiState.update {
                it.copy(
                    peralatanError = peralatanError,
                    kategoriError = kategoriError,
                    lokasiError = lokasiError,
                    tindakanError = tindakanError,
                    kerusakanError = kerusakanError,
                    selesaiError = selesaiError,
                    petugasError = petugasError
                )
            }
            viewModelScope.launch {
                _snackbarEvents.emit("Mohon lengkapi seluruh kolom wajib dengan benar.")
            }
            return
        }

        val cleanPeralatan = state.peralatan.trim()
        val cleanKategori = state.kategori.trim()
        val session = currentSession
        val entity = LogbookEntity(
            peralatan = cleanPeralatan,
            kategori = cleanKategori,
            lokasi = state.lokasi.trim(),
            tindakan = state.tindakan.trim(),
            tglJamKerusakan = DateTimeUtils.formatMillisForPayload(state.kerusakanMillis!!),
            tglJamSelesai = DateTimeUtils.formatMillisForPayload(state.selesaiMillis!!),
            petugas = formattedPetugas,
            collageFilePath = state.imageFilePath,
            syncStatus = SyncStatus.PENDING,
            errorMessage = null,
            createdAt = System.currentTimeMillis(),
            submittedByUsername = session?.username,
            submittedByName = session?.fullName
        )

        _uiState.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            runCatching {
                settingsRepository.addCustomEquipment(cleanPeralatan)
                settingsRepository.addCustomCategory(cleanKategori)
                logbookRepository.saveLogbookAndScheduleSync(entity)
            }.onSuccess {
                _uiState.update { current ->
                    LogbookFormUiState(
                        availableEquipments = current.availableEquipments,
                        availableCategories = current.availableCategories,
                        availableTechnicians = current.availableTechnicians
                    )
                }
                _snackbarEvents.emit("Logbook disimpan & dijadwalkan untuk sinkronisasi.")
            }.onFailure { err ->
                _uiState.update { it.copy(isSaving = false) }
                _snackbarEvents.emit(
                    "Gagal menyimpan logbook: ${err.localizedMessage ?: "Kesalahan database"}"
                )
            }
        }
    }

    private fun validateTimeOrder(startMillis: Long?, endMillis: Long?): String? {
        if (startMillis != null && endMillis != null && endMillis < startMillis) {
            return "Tgl/Jam Selesai tidak boleh lebih awal dari Tgl/Jam Kerusakan"
        }
        return null
    }

    private fun deleteTempFileIfPresent(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            File(path).takeIf { it.exists() }?.delete()
        }
    }
}
