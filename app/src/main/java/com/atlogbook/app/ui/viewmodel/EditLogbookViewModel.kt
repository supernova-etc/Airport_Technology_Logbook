package com.atlogbook.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.atlogbook.app.data.local.SettingsDataStore
import com.atlogbook.app.data.local.SyncStatus
import com.atlogbook.app.data.repository.LogbookRepository
import com.atlogbook.app.data.repository.SettingsRepository
import com.atlogbook.app.util.DateTimeUtils
import com.atlogbook.app.util.ImageProcessor
import com.atlogbook.app.util.LogbookConstants
import com.atlogbook.app.util.TechnicianFormatter
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class EditLogbookUiState(
    val sourceItem: LogbookDisplayItem? = null,
    val peralatan: String = "",
    val kategori: String = "",
    val lokasi: String = "",
    val tindakan: String = "",
    val kerusakanMillis: Long? = null,
    val selesaiMillis: Long? = null,
    val existingLocalImagePath: String? = null,
    val existingRemoteImageUrl: String? = null,
    val newImageFilePath: String? = null,
    val newImageSizeKb: Int? = null,
    val removeExistingImage: Boolean = false,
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

    val displayedImageModel: Any?
        get() = when {
            newImageFilePath != null -> File(newImageFilePath).takeIf { it.exists() }
            removeExistingImage -> null
            existingLocalImagePath != null -> File(existingLocalImagePath).takeIf { it.exists() }
            !existingRemoteImageUrl.isNullOrBlank() -> existingRemoteImageUrl
            else -> null
        }

    val imageAction: String
        get() = when {
            newImageFilePath != null -> "replace"
            removeExistingImage -> "remove"
            else -> "keep"
        }
}

class EditLogbookViewModel(
    private val logbookRepository: LogbookRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(EditLogbookUiState())
    val uiState: StateFlow<EditLogbookUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>()
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                _uiState.update { state ->
                    state.copy(
                        availableEquipments = settings.allEquipments,
                        availableCategories = settings.allCategories,
                        availableTechnicians = settings.defaultTechnicians
                    )
                }
            }
        }
    }

    fun startEditing(item: LogbookDisplayItem) {
        deleteTempFileIfPresent(_uiState.value.newImageFilePath)
        val defaults = _uiState.value.availableTechnicians
        val (selectedChips, otherText) = TechnicianFormatter.parse(item.petugas, defaults)

        _uiState.update { current ->
            current.copy(
                sourceItem = item,
                peralatan = item.peralatan,
                kategori = item.kategori,
                lokasi = if (item.lokasi == "-") "" else item.lokasi,
                tindakan = if (item.tindakan == "-") "" else item.tindakan,
                kerusakanMillis = DateTimeUtils.parsePayloadToMillis(item.tglJamKerusakan),
                selesaiMillis = DateTimeUtils.parsePayloadToMillis(item.tglJamSelesai),
                existingLocalImagePath = item.localImagePath,
                existingRemoteImageUrl = item.remoteImageUrl,
                newImageFilePath = null,
                newImageSizeKb = null,
                removeExistingImage = false,
                isProcessingImage = false,
                selectedTechnicians = selectedChips,
                otherTechnicianText = otherText,
                isSaving = false,
                peralatanError = null,
                kategoriError = null,
                lokasiError = null,
                tindakanError = null,
                kerusakanError = null,
                selesaiError = null,
                petugasError = null
            )
        }
    }

    fun discardUnsavedTempImage() {
        deleteTempFileIfPresent(_uiState.value.newImageFilePath)
        _uiState.update { it.copy(newImageFilePath = null, newImageSizeKb = null) }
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
        val previousNewPath = _uiState.value.newImageFilePath
        _uiState.update { it.copy(isProcessingImage = true) }

        viewModelScope.launch {
            runCatching {
                ImageProcessor.processSingleImage(appContext, uri)
            }.onSuccess { result ->
                if (previousNewPath != null && previousNewPath != result.file.absolutePath) {
                    deleteTempFileIfPresent(previousNewPath)
                }
                _uiState.update {
                    it.copy(
                        newImageFilePath = result.file.absolutePath,
                        newImageSizeKb = (result.sizeBytes / 1024).coerceAtLeast(1),
                        removeExistingImage = false,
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
        deleteTempFileIfPresent(_uiState.value.newImageFilePath)
        _uiState.update {
            it.copy(
                newImageFilePath = null,
                newImageSizeKb = null,
                removeExistingImage = true,
                isProcessingImage = false
            )
        }
    }

    fun saveChanges(onSuccess: (String) -> Unit) {
        val state = _uiState.value
        val source = state.sourceItem ?: return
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

        _uiState.update { it.copy(isSaving = true) }

        viewModelScope.launch {
            settingsRepository.addCustomEquipment(cleanPeralatan)
            settingsRepository.addCustomCategory(cleanKategori)

            val result = logbookRepository.updateEntry(
                localId = source.localId,
                syncStatus = source.syncStatus,
                originalRowNumber = source.rowNumber,
                originalSheetName = source.sheetName,
                originalPeralatan = source.peralatan,
                originalTglJamKerusakan = source.tglJamKerusakan,
                peralatan = cleanPeralatan,
                kategori = cleanKategori,
                lokasi = state.lokasi.trim(),
                tindakan = state.tindakan.trim(),
                tglJamKerusakan = DateTimeUtils.formatMillisForPayload(state.kerusakanMillis!!),
                tglJamSelesai = DateTimeUtils.formatMillisForPayload(state.selesaiMillis!!),
                petugas = formattedPetugas,
                imageAction = state.imageAction,
                oldLocalImagePath = state.existingLocalImagePath,
                newLocalImagePath = state.newImageFilePath
            )

            _uiState.update { it.copy(isSaving = false) }
            result.onSuccess { message ->
                _uiState.update { it.copy(newImageFilePath = null) }
                onSuccess(message)
            }.onFailure { err ->
                _snackbarEvents.emit(err.message ?: "Gagal memperbarui aktivitas.")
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
