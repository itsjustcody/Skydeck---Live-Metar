package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface StationDao {
    @Query("SELECT * FROM stations WHERE isFavorite = 1 ORDER BY icaoId ASC")
    fun observeFavorites(): Flow<List<StationEntity>>

    @Query("SELECT * FROM stations WHERE lastViewedAt > 0 ORDER BY lastViewedAt DESC LIMIT 12")
    fun observeRecents(): Flow<List<StationEntity>>

    @Query("SELECT * FROM stations WHERE icaoId = :icaoId LIMIT 1")
    suspend fun getStation(icaoId: String): StationEntity?

    @Query("SELECT isFavorite FROM stations WHERE icaoId = :icaoId LIMIT 1")
    fun observeIsFavorite(icaoId: String): Flow<Boolean?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStation(station: StationEntity)

    @Query("UPDATE stations SET isFavorite = :isFavorite WHERE icaoId = :icaoId")
    suspend fun updateFavorite(icaoId: String, isFavorite: Boolean)

    @Query("UPDATE stations SET lastViewedAt = 0 WHERE icaoId = :icaoId")
    suspend fun clearFromRecent(icaoId: String)

    @Query("DELETE FROM stations WHERE isFavorite = 0 AND lastViewedAt = 0")
    suspend fun pruneUnused()
}
