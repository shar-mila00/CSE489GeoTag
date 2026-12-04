package com.example.geotag.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.geotag.data.model.Landmark

@Entity(tableName = "landmarks")
data class LandmarkEntity(
    @PrimaryKey val id: Int,
    val title: String,
    val lat: Double,
    val lon: Double,
    val image: String?,
    val isActive: Int,
    val visitCount: Int,
    val avgDistance: Double,
    val score: Double,
    /** Hidden from the list/map because the user soft-deleted it. */
    val isSoftDeletedLocally: Boolean = false,
    /** The delete has not reached the server yet (done offline); the sync worker will send it. */
    val deletePending: Boolean = false
) {
    companion object {
        fun fromLandmark(
            landmark: Landmark,
            softDeleted: Boolean = false,
            deletePending: Boolean = false
        ): LandmarkEntity {
            return LandmarkEntity(
                id = landmark.id,
                title = landmark.title?.takeIf { it.isNotBlank() } ?: "Untitled",
                lat = landmark.lat ?: 0.0,
                lon = landmark.lon ?: 0.0,
                image = landmark.image,
                isActive = landmark.isActive ?: 1,
                visitCount = landmark.visitCount ?: 0,
                avgDistance = landmark.avgDistance ?: 0.0,
                score = landmark.score ?: 0.0,
                isSoftDeletedLocally = softDeleted,
                deletePending = deletePending
            )
        }
    }
}
