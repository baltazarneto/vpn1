package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerProfileDao {
    @Query("SELECT * FROM server_profiles ORDER BY isBuiltIn DESC, isLeapDiscovered ASC, name ASC")
    fun observeAll(): Flow<List<ServerProfileEntity>>

    @Query("SELECT * FROM server_profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ServerProfileEntity?

    @Query("SELECT COUNT(*) FROM server_profiles")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: ServerProfileEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(profiles: List<ServerProfileEntity>)

    @Update
    suspend fun update(profile: ServerProfileEntity)

    @Query("UPDATE server_profiles SET lastLatencyMs = :latencyMs, lastError = :error, lastCheckedMs = :checkedAtMs WHERE id = :id")
    suspend fun updateProbeResult(id: Long, latencyMs: Long?, error: String?, checkedAtMs: Long)

    @Query("DELETE FROM server_profiles WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM server_profiles WHERE providerDomain = :domain AND isLeapDiscovered = 1")
    suspend fun deleteByLeapProvider(domain: String)
}
