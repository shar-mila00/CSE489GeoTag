package com.example.geotag.repository

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.example.geotag.data.api.RetrofitClient
import com.example.geotag.data.api.errorReason
import com.example.geotag.data.db.AppDatabase
import com.example.geotag.data.db.LandmarkEntity
import com.example.geotag.data.db.VisitRecordEntity
import com.example.geotag.data.db.VisitStatus
import com.example.geotag.data.model.Landmark
import com.example.geotag.data.model.VisitRequest
import com.example.geotag.util.NetworkUtils
import com.example.geotag.worker.SyncScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.Locale

/** Result of a landmark refresh. [fromServer] is false when we fell back to the cache. */
data class RefreshResult(val fromServer: Boolean, val message: String?)

/** Generic result of delete / restore / create. */
data class ActionResult(val success: Boolean, val message: String)

sealed class VisitOutcome {
    /** Sent; the server returned a job_id and a background worker is polling it. */
    object Submitted : VisitOutcome()

    /** Saved in the local queue; WorkManager sends it as soon as the network is back. */
    data class Queued(val message: String) : VisitOutcome()

    /** Rejected by the server (bad key, unknown landmark, ...). */
    data class Failed(val message: String) : VisitOutcome()
}

/** Outcome of one network attempt. */
sealed class Attempt {
    object Success : Attempt()
    data class RetryLater(val reason: String) : Attempt()
    data class Rejected(val message: String) : Attempt()
}

enum class SyncState { DONE, RETRY, FAILED }

/**
 * Single source of truth: the UI only ever observes Room. Network calls write into Room,
 * and the WorkManager worker (VisitWorker) calls [syncPending] to push queued visits /
 * deletes and to poll visit jobs.
 */
class LandmarkRepository private constructor(context: Context) {

    private val appContext: Context = context.applicationContext
    private val db = AppDatabase.getDatabase(appContext)
    private val landmarkDao = db.landmarkDao()
    private val visitDao = db.visitRecordDao()
    private val api = RetrofitClient.apiService

    private val key: String
        get() = RetrofitClient.apiKey

    val landmarksFlow: Flow<List<LandmarkEntity>> = landmarkDao.observeVisible()
    val visitsFlow: Flow<List<VisitRecordEntity>> = visitDao.observeRecent()

    fun hasApiKey(): Boolean = key.isNotBlank()

    // ------------------------------------------------------------------
    // Landmarks
    // ------------------------------------------------------------------

    /**
     * Downloads the landmark list and mirrors it into Room. Never throws: when the network
     * or server is unavailable the cached rows stay untouched and the reason is returned.
     */
    suspend fun refreshLandmarks(): RefreshResult {
        if (!hasApiKey()) return RefreshResult(false, MISSING_KEY_MESSAGE)
        return try {
            val response = api.getLandmarks(key)
            val body = response.body()
            if (response.isSuccessful && body != null) {
                saveServerLandmarks(body)
                RefreshResult(true, null)
            } else {
                RefreshResult(false, "${response.errorReason()} Showing saved landmarks.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.w(TAG, "refreshLandmarks: network error", e)
            RefreshResult(false, "Couldn't reach the server. Showing saved landmarks.")
        } catch (e: Exception) {
            Log.w(TAG, "refreshLandmarks: bad response", e)
            RefreshResult(false, "Unexpected response from the server. Showing saved landmarks.")
        }
    }

    private suspend fun saveServerLandmarks(serverList: List<Landmark>) {
        db.withTransaction {
            val local = landmarkDao.getAll().associateBy { it.id }
            val valid = serverList.filter { it.lat != null && it.lon != null }
            val serverIds = valid.map { it.id }.toSet()

            val entities = valid.map { landmark ->
                // A delete the user made offline hasn't reached the server yet: keep it hidden.
                val keepHidden = local[landmark.id]?.deletePending == true
                LandmarkEntity.fromLandmark(
                    landmark,
                    softDeleted = keepHidden,
                    deletePending = keepHidden
                )
            }
            landmarkDao.insertAll(entities)

            // The server only returns active landmarks. Anything it no longer returns was
            // deleted elsewhere, so drop it (rows the user deleted stay for "Recently deleted").
            val stale = local.values
                .filter { it.id !in serverIds && !it.isSoftDeletedLocally }
                .map { it.id }
            if (stale.isNotEmpty()) landmarkDao.deleteByIds(stale)
        }
    }

    suspend fun getDeletedLandmarks(): List<LandmarkEntity> = landmarkDao.getDeleted()

    /** Soft delete. Hidden immediately; synced now if online, otherwise by the worker later. */
    suspend fun deleteLandmark(id: Int): ActionResult {
        landmarkDao.markDeleted(id)
        if (!hasApiKey() || !NetworkUtils.isOnline(appContext)) {
            SyncScheduler.enqueue(appContext)
            return ActionResult(true, "Landmark deleted. It will be removed on the server once you're online.")
        }
        return when (val attempt = sendDelete(id)) {
            is Attempt.Success -> ActionResult(true, "Landmark deleted.")
            is Attempt.RetryLater -> {
                SyncScheduler.enqueue(appContext)
                ActionResult(true, "Landmark deleted locally. The server will be updated automatically.")
            }
            is Attempt.Rejected -> {
                refreshLandmarks()
                ActionResult(false, "The server rejected the delete: ${attempt.message}")
            }
        }
    }

    private suspend fun sendDelete(id: Int): Attempt {
        return try {
            val response = api.deleteLandmark(key = key, keyField = key, id = id)
            when {
                response.isSuccessful -> {
                    landmarkDao.clearDeletePending(id)
                    Attempt.Success
                }
                isRetryable(response.code()) -> Attempt.RetryLater("HTTP ${response.code()}")
                else -> {
                    // Can never succeed (e.g. 403/404): stop retrying; the next refresh reconciles.
                    landmarkDao.clearDeletePending(id)
                    Attempt.Rejected(response.errorReason())
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Attempt.RetryLater(e.message ?: "network error")
        } catch (e: Exception) {
            landmarkDao.clearDeletePending(id)
            Attempt.Rejected("Unexpected response: ${e.message}")
        }
    }

    suspend fun restoreLandmark(id: Int): ActionResult {
        val local = landmarkDao.getById(id) ?: return ActionResult(false, "Landmark not found.")
        if (local.deletePending) {
            // The delete never reached the server, so restoring is purely local.
            landmarkDao.markRestored(id)
            return ActionResult(true, "Landmark restored.")
        }
        if (!hasApiKey()) return ActionResult(false, MISSING_KEY_MESSAGE)
        return try {
            val response = api.restoreLandmark(key = key, keyField = key, id = id)
            if (response.isSuccessful) {
                landmarkDao.markRestored(id)
                refreshLandmarks()
                ActionResult(true, "Landmark restored.")
            } else {
                ActionResult(false, "Couldn't restore the landmark: ${response.errorReason()}")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            ActionResult(false, "Couldn't reach the server. Try again when you're online.")
        } catch (e: Exception) {
            ActionResult(false, "Unexpected response from the server.")
        }
    }

    /** multipart/form-data upload (the server reads the image from $_FILES). */
    suspend fun createLandmark(title: String, lat: Double, lon: Double, image: File?): ActionResult {
        if (!hasApiKey()) {
            image?.delete()
            return ActionResult(false, MISSING_KEY_MESSAGE)
        }
        return try {
            val builder = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("key", key)
                .addFormDataPart("title", title)
                .addFormDataPart("lat", String.format(Locale.US, "%.6f", lat))
                .addFormDataPart("lon", String.format(Locale.US, "%.6f", lon))

            if (image != null) {
                builder.addFormDataPart(
                    "image",
                    image.name,
                    image.asRequestBody("image/jpeg".toMediaType())
                )
            }

            val requestBody = builder.build()
            val response = api.createLandmark(key = key, body = requestBody)
            val body = response.body()
            when {
                response.isSuccessful && body != null && body.error == null -> {
                    refreshLandmarks()
                    ActionResult(true, "Landmark created (ID ${body.idString ?: "?"}).")
                }
                response.isSuccessful ->
                    ActionResult(false, "Couldn't create the landmark: ${body?.error ?: "empty response"}")
                else ->
                    ActionResult(false, "Couldn't create the landmark: ${response.errorReason()}")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            ActionResult(false, "Couldn't reach the server. Check your connection and try again.")
        } catch (e: Exception) {
            ActionResult(false, "Unexpected response from the server.")
        } finally {
            image?.delete()
        }
    }

    // ------------------------------------------------------------------
    // Visits
    // ------------------------------------------------------------------

    /**
     * Records the visit locally first (so it can never be lost), then tries to send it.
     * The distance is NOT in this response: the server returns a job_id and the worker
     * polls get_job_status until the job is done.
     */
    suspend fun submitVisit(landmarkId: Int, title: String, userLat: Double, userLon: Double): VisitOutcome {
        if (!hasApiKey()) return VisitOutcome.Failed(MISSING_KEY_MESSAGE)

        val record = VisitRecordEntity(
            jobId = null,
            landmarkId = landmarkId,
            landmarkTitle = title,
            userLat = userLat,
            userLon = userLon,
            status = VisitStatus.QUEUED,
            distance = null
        )
        val localId = visitDao.insert(record)

        return when (val attempt = sendVisit(record.copy(localId = localId))) {
            is Attempt.Success -> {
                SyncScheduler.enqueue(appContext) // starts background polling
                VisitOutcome.Submitted
            }
            is Attempt.RetryLater -> {
                SyncScheduler.enqueue(appContext)
                VisitOutcome.Queued(
                    "Couldn't reach the server (${attempt.reason}). The visit is saved and will be retried automatically."
                )
            }
            is Attempt.Rejected -> VisitOutcome.Failed(attempt.message)
        }
    }

    /** POSTs one stored visit. On success the row becomes 'pending' with its job_id. */
    private suspend fun sendVisit(record: VisitRecordEntity): Attempt {
        return try {
            val response = api.visitLandmark(
                key,
                VisitRequest(
                    landmark_id = record.landmarkId,
                    user_lat = record.userLat,
                    user_lon = record.userLon
                )
            )
            val jobId = response.body()?.job_id
            when {
                response.isSuccessful && jobId != null -> {
                    visitDao.markSubmitted(record.localId, jobId)
                    Attempt.Success
                }
                response.isSuccessful -> rejectVisit(record.localId, "The server did not return a job id.")
                isRetryable(response.code()) -> Attempt.RetryLater("HTTP ${response.code()}")
                else -> rejectVisit(record.localId, response.errorReason())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Attempt.RetryLater(e.message ?: "network error")
        } catch (e: Exception) {
            rejectVisit(record.localId, "Unexpected response: ${e.message}")
        }
    }

    private suspend fun rejectVisit(localId: Long, message: String): Attempt {
        visitDao.markFailed(localId, message)
        return Attempt.Rejected(message)
    }

    private sealed class PollResult {
        object Finished : PollResult()
        object StillPending : PollResult()
        object NetworkError : PollResult()
        data class Fatal(val message: String) : PollResult()
    }

    private suspend fun pollJob(record: VisitRecordEntity): PollResult {
        val jobId = record.jobId ?: return PollResult.Finished
        return try {
            val response = api.getJobStatus(key, jobId)
            val body = response.body()
            when {
                response.isSuccessful && body != null -> when (body.status?.lowercase(Locale.ROOT)) {
                    "done" -> {
                        visitDao.markDone(record.localId, body.distance)
                        PollResult.Finished
                    }
                    "failed" -> {
                        visitDao.markFailed(
                            record.localId,
                            body.error ?: "The server could not process this visit."
                        )
                        PollResult.Finished
                    }
                    else -> PollResult.StillPending
                }
                response.code() == 403 -> PollResult.Fatal(response.errorReason())
                response.code() == 400 || response.code() == 404 -> {
                    visitDao.markFailed(record.localId, response.errorReason())
                    PollResult.Finished
                }
                else -> PollResult.NetworkError
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            PollResult.NetworkError
        } catch (e: Exception) {
            Log.w(TAG, "pollJob: unexpected response for job $jobId", e)
            PollResult.StillPending
        }
    }

    // ------------------------------------------------------------------
    // Background sync (called from VisitWorker)
    // ------------------------------------------------------------------

    /**
     * 1. send visits that were queued offline, 2. send deletes made offline,
     * 3. poll get_job_status until every pending job is done/failed (every
     * [POLL_INTERVAL_MS], giving up after [MAX_POLL_ROUNDS] so WorkManager can back off).
     */
    suspend fun syncPending(): SyncState {
        if (!hasApiKey()) return SyncState.FAILED

        var needsRetry = false

        for (record in visitDao.getQueued()) {
            val attempt = sendVisit(record)
            if (attempt is Attempt.RetryLater) {
                needsRetry = true
                break // network is down; don't hammer it
            }
        }

        for (landmark in landmarkDao.getPendingDeletes()) {
            val attempt = sendDelete(landmark.id)
            if (attempt is Attempt.RetryLater) {
                needsRetry = true
                break
            }
        }

        var outcome = SyncState.DONE
        var finishedAny = false
        var rounds = 0

        polling@ while (true) {
            val pending = visitDao.getPendingJobs()
            if (pending.isEmpty()) break

            var stillPending = false
            for (record in pending) {
                when (pollJob(record)) {
                    is PollResult.Finished -> finishedAny = true
                    is PollResult.StillPending -> stillPending = true
                    is PollResult.NetworkError -> {
                        outcome = SyncState.RETRY
                        break@polling
                    }
                    is PollResult.Fatal -> {
                        outcome = SyncState.FAILED
                        break@polling
                    }
                }
            }

            if (stillPending) {
                rounds++
                if (rounds >= MAX_POLL_ROUNDS) {
                    outcome = SyncState.RETRY
                    break@polling
                }
                delay(POLL_INTERVAL_MS)
            }
        }

        // Finished visits change the server-computed score / visit_count / avg_distance.
        if (finishedAny) refreshLandmarks()

        return if (outcome == SyncState.DONE && needsRetry) SyncState.RETRY else outcome
    }

    private fun isRetryable(code: Int): Boolean {
        return code == 408 || code == 429 || code in 500..599
    }

    companion object {
        private const val TAG = "LandmarkRepository"
        private const val POLL_INTERVAL_MS = 2_500L
        private const val MAX_POLL_ROUNDS = 30

        const val MISSING_KEY_MESSAGE =
            "No API key is configured. Add LANDMARK_API_KEY=<your key> to local.properties and rebuild the app."

        @Volatile
        private var INSTANCE: LandmarkRepository? = null

        fun getInstance(context: Context): LandmarkRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: LandmarkRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
