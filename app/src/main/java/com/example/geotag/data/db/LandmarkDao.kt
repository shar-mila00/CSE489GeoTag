package com.example.geotag.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LandmarkDao {

    /** Everything the UI may show: soft-deleted landmarks are excluded. */
    @Query("SELECT * FROM landmarks WHERE isSoftDeletedLocally = 0 ORDER BY score DESC")
    fun observeVisible(): Flow<List<LandmarkEntity>>

    @Query("SELECT * FROM landmarks")
    suspend fun getAll(): List<LandmarkEntity>

    @Query("SELECT * FROM landmarks WHERE isSoftDeletedLocally = 1 ORDER BY title COLLATE NOCASE")
    suspend fun getDeleted(): List<LandmarkEntity>

    @Query("SELECT * FROM landmarks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Int): LandmarkEntity?

    @Query("SELECT * FROM landmarks WHERE deletePending = 1")
    suspend fun getPendingDeletes(): List<LandmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(landmarks: List<LandmarkEntity>)

    @Query("UPDATE landmarks SET isSoftDeletedLocally = 1, deletePending = 1 WHERE id = :id")
    suspend fun markDeleted(id: Int)

    @Query("UPDATE landmarks SET deletePending = 0 WHERE id = :id")
    suspend fun clearDeletePending(id: Int)

    @Query("UPDATE landmarks SET isSoftDeletedLocally = 0, deletePending = 0 WHERE id = :id")
    suspend fun markRestored(id: Int)

    @Query("DELETE FROM landmarks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Int>)
}
