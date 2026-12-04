package com.example.geotag.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VisitRecordDao {

    @Query("SELECT * FROM visit_records ORDER BY timestamp DESC LIMIT 100")
    fun observeRecent(): Flow<List<VisitRecordEntity>>

    @Query("SELECT * FROM visit_records WHERE status = 'queued' ORDER BY timestamp ASC")
    suspend fun getQueued(): List<VisitRecordEntity>

    @Query("SELECT * FROM visit_records WHERE status = 'pending' AND jobId IS NOT NULL ORDER BY timestamp ASC")
    suspend fun getPendingJobs(): List<VisitRecordEntity>

    @Insert
    suspend fun insert(record: VisitRecordEntity): Long

    @Query("UPDATE visit_records SET jobId = :jobId, status = 'pending', error = NULL WHERE localId = :localId")
    suspend fun markSubmitted(localId: Long, jobId: Int)

    @Query("UPDATE visit_records SET status = 'done', distance = :distance, error = NULL WHERE localId = :localId")
    suspend fun markDone(localId: Long, distance: Double?)

    @Query("UPDATE visit_records SET status = 'failed', error = :error WHERE localId = :localId")
    suspend fun markFailed(localId: Long, error: String)
}
