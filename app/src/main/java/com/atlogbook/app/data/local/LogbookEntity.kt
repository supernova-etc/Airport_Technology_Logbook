package com.atlogbook.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "logbooks")
data class LogbookEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val peralatan: String,
    val kategori: String,
    val lokasi: String,
    val tindakan: String,
    val tglJamKerusakan: String,
    val tglJamSelesai: String,
    val petugas: String,
    val collageFilePath: String? = null,
    val syncStatus: SyncStatus = SyncStatus.PENDING,
    val errorMessage: String? = null,
    val rowNumber: Int? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val submittedByUsername: String? = null,
    val submittedByName: String? = null
)
