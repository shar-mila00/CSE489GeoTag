package com.example.geotag.data.api

import com.example.geotag.data.model.CreateLandmarkResponse
import com.example.geotag.data.model.Landmark
import com.example.geotag.data.model.StatusResponse
import com.example.geotag.data.model.VisitJobResponse
import com.example.geotag.data.model.VisitRequest
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * The backend is one script (api.php) that routes on the `action` query parameter,
 * so each action is baked into the path and `key` is sent as query/form parameter.
 */
interface ApiService {

    @GET("api.php?action=get_landmarks")
    suspend fun getLandmarks(
        @Query("key") key: String
    ): Response<List<Landmark>>

    /** Standard multipart/form-data POST body (the server reads title/lat/lon/key from $_POST and image from $_FILES). */
    @POST("api.php?action=create_landmark")
    suspend fun createLandmark(
        @Query("key") key: String,
        @Body body: RequestBody
    ): Response<CreateLandmarkResponse>

    @FormUrlEncoded
    @POST("api.php?action=delete_landmark")
    suspend fun deleteLandmark(
        @Query("key") key: String,
        @Field("key") keyField: String,
        @Field("id") id: Int
    ): Response<StatusResponse>

    @FormUrlEncoded
    @POST("api.php?action=restore_landmark")
    suspend fun restoreLandmark(
        @Query("key") key: String,
        @Field("key") keyField: String,
        @Field("id") id: Int
    ): Response<StatusResponse>

    /** Asynchronous: returns {job_id, status:"pending"}, NOT the distance. */
    @POST("api.php?action=visit_landmark")
    suspend fun visitLandmark(
        @Query("key") key: String,
        @Body request: VisitRequest
    ): Response<VisitJobResponse>

    @GET("api.php?action=get_job_status")
    suspend fun getJobStatus(
        @Query("key") key: String,
        @Query("job_id") jobId: Int
    ): Response<VisitJobResponse>
}
