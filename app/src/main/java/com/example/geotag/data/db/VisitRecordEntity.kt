package com.example.geotag.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One row per visit. This table is both the Activity history AND the offline queue:
 *
 *   queued  -> saved locally, not yet sent (offline / server unreachable)
 *   pending -> sent, server returned a job_id, we are polling get_job_status
 *   done    -> job finished, [distance] holds the result in meters
 *   failed  -> rejected or job failed, [error] says why
 */
@Entity(tableName = "visit_records")
data class VisitRecordEntity(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0,
    val jobId: Int?,
    val landmarkId: Int,
    val landmarkTitle: String,
    val userLat: Double,
    val userLon: Double,
    val status: String,
    val distance: Double?,
    val timestamp: Long = System.currentTimeMillis(),
    val error: String? = null
)

object VisitStatus {
    const val QUEUED = "queued"
    const val PENDING = "pending"
    const val DONE = "done"
    const val FAILED = "failed"
}
