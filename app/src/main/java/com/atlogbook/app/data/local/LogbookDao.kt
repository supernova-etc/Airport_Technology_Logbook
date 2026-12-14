package com.atlogbook.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface LogbookDao {

    @Query("SELECT * FROM logbooks ORDER BY createdAt DESC, id DESC")
    fun observeAll(): Flow<List<LogbookEntity>>

    @Query("SELECT COUNT(*) FROM logbooks WHERE syncStatus IN ('PENDING', 'FAILED', 'UPLOADING')")
    fun observeUnsyncedCount(): Flow<Int>

    @Query("SELECT * FROM logbooks WHERE syncStatus IN ('PENDING', 'FAILED') ORDER BY createdAt ASC, id ASC")
    suspend fun getPendingAndFailed(): List<LogbookEntity>

    @Query("SELECT * FROM logbooks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): LogbookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: LogbookEntity): Long

    @Update
    suspend fun update(entity: LogbookEntity)

    @Query(
        """
        UPDATE logbooks
        SET syncStatus = :status,
            errorMessage = :errorMessage,
            rowNumber = :rowNumber
        WHERE id = :id
        """
    )
    suspend fun updateSyncStatus(
        id: Long,
        status: SyncStatus,
        errorMessage: String? = null,
        rowNumber: Int? = null
    )

    @Query(
        """
        UPDATE logbooks
        SET syncStatus = 'FAILED',
            errorMessage = :errorMessage
        WHERE syncStatus = 'UPLOADING'
        """
    )
    suspend fun resetStuckUploading(errorMessage: String)

    @Query("DELETE FROM logbooks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query(
        """
        UPDATE logbooks
        SET rowNumber = rowNumber - 1
        WHERE syncStatus = 'SYNCED'
          AND rowNumber IS NOT NULL
          AND rowNumber > :deletedRowNumber
          AND substr(tglJamKerusakan, 1, 7) = :yearMonthPrefix
        """
    )
    suspend fun decrementRowNumbersAfter(deletedRowNumber: Int, yearMonthPrefix: String)
}

