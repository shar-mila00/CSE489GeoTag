package com.example.geotag.data.model

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName

data class VisitRequest(
    @SerializedName("landmark_id")
    val landmark_id: Int,

    @SerializedName("user_lat")
    val user_lat: Double,

    @SerializedName("user_lon")
    val user_lon: Double
)

/** Used for both `visit_landmark` ({job_id,status}) and `get_job_status` ({job_id,status,distance|error}). */
data class VisitJobResponse(
    @SerializedName("job_id")
    val job_id: Int? = null,

    @SerializedName("status")
    val status: String? = null,

    @SerializedName("distance")
    val distance: Double? = null,

    @SerializedName("error")
    val error: String? = null
)

data class CreateLandmarkResponse(
    @SerializedName("id")
    val id: JsonElement? = null,

    @SerializedName("error")
    val error: String? = null
) {
    val idString: String?
        get() = when {
            id == null || id.isJsonNull -> null
            id.isJsonPrimitive -> id.asString
            else -> id.toString()
        }
}

data class StatusResponse(
    @SerializedName("status")
    val status: String? = null,

    @SerializedName("error")
    val error: String? = null
)

/** Shape of every error body, e.g. {"error":"invalid_or_expired_key"}. */
data class ErrorBody(
    @SerializedName("error")
    val error: String? = null
)
