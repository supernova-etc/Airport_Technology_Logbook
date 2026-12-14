package com.atlogbook.app.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.atlogbook.app.data.local.SyncStatus
import com.atlogbook.app.ui.components.LogbookHistoryCard
import com.atlogbook.app.ui.viewmodel.HistoryViewModel
import com.atlogbook.app.ui.viewmodel.LogbookDisplayItem
import com.atlogbook.app.util.DateTimeUtils

private enum class DateFilterTarget {
    START,
    END
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    isAdmin: Boolean,
    onItemClick: (LogbookDisplayItem) -> Unit,
    onEditClick: (LogbookDisplayItem) -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val snapshot by viewModel.uiSnapshot.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val isLoadingRemote by viewModel.isLoadingRemote.collectAsStateWithLifecycle()
    val deletingKeys by viewModel.deletingKeys.collectAsStateWithLifecycle()
    val remoteWarning by viewModel.remoteWarning.collectAsStateWithLifecycle()

    var previewImageModel by remember { mutableStateOf<Any?>(null) }
    var itemToDelete by remember { mutableStateOf<LogbookDisplayItem?>(null) }
    var activeDatePicker by remember { mutableStateOf<DateFilterTarget?>(null) }

    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        viewModel.refreshRemoteLogbooks()
        viewModel.snackbarEvents.collect { message ->
            onShowSnackbar(message)
        }
    }

    // Scroll back to top whenever page changes
    LaunchedEffect(snapshot.currentPage) {
        listState.scrollToItem(0)
    }

    val todayIso = remember { DateTimeUtils.todayIsoDate() }
    val isTodayFilter = snapshot.startDate == todayIso && snapshot.endDate == todayIso

    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                Column {
                    Text(
                        text = "Riwayat & Sync",
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isAdmin) {
                            "Monitoring seluruh akun (${snapshot.totalCount} data)"
                        } else {
                            "Riwayat input Anda (${snapshot.totalCount} data)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            actions = {
                FilledTonalButton(
                    onClick = viewModel::syncNow,
                    enabled = !isSyncing,
                    modifier = Modifier.padding(end = 12.dp)
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Syncing...")
                    } else {
                        Icon(
                            imageVector = Icons.Default.CloudSync,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sync Sekarang")
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        // Filter tanggal di bagian atas
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !snapshot.startDate.isNullOrBlank(),
                    onClick = { activeDatePicker = DateFilterTarget.START },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(
                            text = if (snapshot.startDate != null) {
                                "Dari: ${snapshot.startDate}"
                            } else {
                                "Dari Tanggal"
                            }
                        )
                    }
                )

                FilterChip(
                    selected = !snapshot.endDate.isNullOrBlank(),
                    onClick = { activeDatePicker = DateFilterTarget.END },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.CalendarMonth,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(
                            text = if (snapshot.endDate != null) {
                                "Sampai: ${snapshot.endDate}"
                            } else {
                                "Sampai Tanggal"
                            }
                        )
                    }
                )

                FilterChip(
                    selected = isTodayFilter,
                    onClick = viewModel::filterToday,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Today,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text("Hari Ini") }
                )

                if (snapshot.hasDateFilter) {
                    TextButton(
                        onClick = viewModel::clearDateFilter,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Reset filter",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reset")
                    }
                }
            }
        }

        if (isLoadingRemote) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            HorizontalDivider()
        }

        remoteWarning?.let { warning ->
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Menampilkan data lokal ($warning)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            if (snapshot.items.isEmpty() && !isLoadingRemote) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(56.dp)
                        )
                        Text(
                            text = if (snapshot.hasDateFilter) {
                                "Tidak ada data pada rentang tanggal ini"
                            } else {
                                "Belum ada riwayat logbook"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (snapshot.hasDateFilter) {
                                "Coba pilih tanggal lain atau tekan Reset untuk melihat semua data."
                            } else if (isAdmin) {
                                "Semua inputan logbook dari seluruh akun user akan tampil di sini."
                            } else {
                                "Entri logbook yang Anda simpan akan muncul di sini dan disinkronkan otomatis ke Google Sheets."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = snapshot.items,
                        key = { it.uniqueKey }
                    ) { entry ->
                        LogbookHistoryCard(
                            item = entry,
                            isDeleting = entry.uniqueKey in deletingKeys,
                            onCardClick = { onItemClick(entry) },
                            onEditClick = { onEditClick(entry) },
                            onRetryClick = { entry.localId?.let { viewModel.retryItem(it) } },
                            onDeleteClick = { itemToDelete = entry },
                            onImageClick = { model -> previewImageModel = model }
                        )
                    }
                }
            }
        }

        // Page navigation di bagian bawah (Prev / Next)
        Surface(
            tonalElevation = 3.dp,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = viewModel::goToPreviousPage,
                    enabled = snapshot.currentPage > 1 && !isLoadingRemote,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.NavigateBefore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Prev")
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Halaman ${snapshot.currentPage} / ${snapshot.totalPages}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Maks. 10 baris • Total ${snapshot.totalCount} data",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedButton(
                    onClick = viewModel::goToNextPage,
                    enabled = snapshot.currentPage < snapshot.totalPages && !isLoadingRemote,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Next")
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.NavigateNext,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }

    activeDatePicker?.let { target ->
        val existingIso = when (target) {
            DateFilterTarget.START -> snapshot.startDate
            DateFilterTarget.END -> snapshot.endDate
        }
        val initialUtcMillis = existingIso?.let { DateTimeUtils.isoDateToUtcMidnightMillis(it) }
            ?: DateTimeUtils.toUtcMidnightMillis(System.currentTimeMillis())
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)

        DatePickerDialog(
            onDismissRequest = { activeDatePicker = null },
            confirmButton = {
                TextButton(
                    onClick = {
                        val chosenMillis = datePickerState.selectedDateMillis
                        if (chosenMillis != null) {
                            val iso = DateTimeUtils.utcDateMillisToIsoDate(chosenMillis)
                            when (target) {
                                DateFilterTarget.START -> viewModel.setStartDate(iso)
                                DateFilterTarget.END -> viewModel.setEndDate(iso)
                            }
                        }
                        activeDatePicker = null
                    }
                ) {
                    Text("Pilih")
                }
            },
            dismissButton = {
                TextButton(onClick = { activeDatePicker = null }) {
                    Text("Batal")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    previewImageModel?.let { model ->
        Dialog(onDismissRequest = { previewImageModel = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AsyncImage(
                    model = model,
                    contentDescription = "Preview dokumentasi",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(onClick = { previewImageModel = null }) {
                    Text("Tutup")
                }
            }
        }
    }

    itemToDelete?.let { entry ->
        val isSyncedRow = entry.syncStatus == SyncStatus.SYNCED && entry.rowNumber != null
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Hapus Logbook?") },
            text = {
                Text(
                    if (isSyncedRow) {
                        "Entri '${entry.peralatan}' (Baris Sheet #${entry.rowNumber}) akan dihapus dari riwayat lokal dan Google Spreadsheet. Baris di bawahnya akan otomatis dinaikkan."
                    } else {
                        "Entri '${entry.peralatan}' akan dihapus dari riwayat lokal perangkat ini."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteItem(entry)
                        itemToDelete = null
                    }
                ) {
                    Text("Hapus", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text("Batal")
                }
            }
        )
    }
}
