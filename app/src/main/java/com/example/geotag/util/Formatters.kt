package com.example.geotag.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {

    fun score(value: Double): String = String.format(Locale.US, "%.1f", value)

    /** The API reports distances in meters. */
    fun distance(meters: Double): String {
        return if (meters >= 1000.0) {
            String.format(Locale.US, "%.2f km", meters / 1000.0)
        } else {
            String.format(Locale.US, "%.2f m", meters)
        }
    }

    fun dateTime(timestamp: Long): String {
        return SimpleDateFormat("MMM dd, yyyy HH:mm:ss", Locale.getDefault()).format(Date(timestamp))
    }

    fun coordinate(value: Double): String = String.format(Locale.US, "%.5f", value)
}
