package com.example.geotag.data.model

import com.google.gson.annotations.SerializedName

data class Landmark(

    @SerializedName("id")
    val id: Int = 0,

    @SerializedName("title")
    val title: String? = "",

    @SerializedName("lat")
    val lat: Double? = 0.0,

    @SerializedName("lon")
    val lon: Double? = 0.0,

    @SerializedName("image")
    val image: String? = null,

    @SerializedName("is_active")
    val isActive: Int? = 1,

    @SerializedName("visit_count")
    val visitCount: Int? = 0,

    @SerializedName("avg_distance")
    val avgDistance: Double? = 0.0,

    @SerializedName("score")
    val score: Double? = 0.0
)