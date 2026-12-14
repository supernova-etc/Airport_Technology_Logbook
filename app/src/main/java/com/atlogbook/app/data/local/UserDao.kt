package com.atlogbook.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface UserDao {

    @Query("SELECT * FROM users ORDER BY role ASC, username ASC")
    fun observeAll(): Flow<List<UserEntity>>

    @Query("SELECT * FROM users WHERE LOWER(username) = LOWER(:username) LIMIT 1")
    suspend fun getByUsername(username: String): UserEntity?

    @Query("SELECT COUNT(*) FROM users")
    suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM users WHERE role = 'ADMIN'")
    suspend fun countAdmins(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(user: UserEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(users: List<UserEntity>)

    @Query("UPDATE users SET passwordHash = :newPasswordHash WHERE LOWER(username) = LOWER(:username)")
    suspend fun updatePasswordHash(username: String, newPasswordHash: String)

    @Query("UPDATE users SET isOnline = :isOnline, lastActiveAt = :lastActiveAt WHERE LOWER(username) = LOWER(:username)")
    suspend fun updateOnlineStatus(username: String, isOnline: Boolean, lastActiveAt: String?)

    @Query("DELETE FROM users WHERE LOWER(username) = LOWER(:username)")
    suspend fun deleteByUsername(username: String)
}

