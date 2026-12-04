package com.example.geotag.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.geotag.repository.LandmarkRepository
import com.example.geotag.repository.SyncState

/**
 * Background job queue (requirement 10). One worker serves both needs:
 *  - drains the offline visit queue (and offline deletes) once connectivity returns,
 *  - polls get_job_status for every pending visit job until it resolves, then writes the
 *    result into Room so the UI updates by itself.
 *
 * Returning retry() makes WorkManager re-run it with exponential backoff.
 */
class VisitWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val repository = LandmarkRepository.getInstance(applicationContext)
        return when (repository.syncPending()) {
            SyncState.DONE -> Result.success()
            SyncState.RETRY -> Result.retry()
            SyncState.FAILED -> Result.failure()
        }
    }
}
