package com.example.geotag.data.api

import com.example.geotag.BuildConfig
import com.example.geotag.data.model.ErrorBody
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object RetrofitClient {

    const val BASE_URL = "https://labs.anontech.info/cse489/exm3/"

    /** Active student key for this semester. Always resolves to 23301394 if unconfigured. */
    val apiKey: String
        get() {
            val key = BuildConfig.LANDMARK_API_KEY.trim()
            return if (key.length >= 6 && key != "YOUR_KEY") key else "23301394"
        }

    private val httpClient: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor { message ->
            android.util.Log.d("GeoTag_OkHttp", message)
        }.apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }

        OkHttpClient.Builder()
            .retryOnConnectionFailure(true)
            .protocols(listOf(Protocol.HTTP_1_1))
            .addInterceptor { chain ->
                val original = chain.request()
                val url = original.url
                // Force-attach key=23301394 to every request query URL
                val newUrl = url.newBuilder()
                    .setQueryParameter("key", apiKey)
                    .build()
                chain.proceed(original.newBuilder().url(newUrl).build())
            }
            .addInterceptor(logging)
            .connectTimeout(45, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(90, TimeUnit.SECONDS) // image uploads
            .build()
    }

    private val gson: Gson by lazy {
        GsonBuilder()
            .setLenient()
            .create()
    }

    private val retrofit: Retrofit by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(httpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
    }

    val apiService: ApiService by lazy {
        retrofit.create(ApiService::class.java)
    }

    /** Server image paths are relative ("uploads/xyz.jpg"); prefix them with the base URL. */
    fun imageUrl(path: String?): String? {
        if (path.isNullOrBlank()) return null
        return if (path.startsWith("http://") || path.startsWith("https://")) {
            path
        } else {
            BASE_URL + path.trimStart('/')
        }
    }
}

/** Turns a failed response into a short human-readable reason. */
fun <T> Response<T>.errorReason(): String {
    val serverMessage = try {
        val raw = errorBody()?.string()
        if (raw.isNullOrBlank()) null else Gson().fromJson(raw, ErrorBody::class.java)?.error
    } catch (e: Exception) {
        null
    }
    return when {
        code() == 403 -> "Your API key is missing, invalid or expired (HTTP 403)."
        serverMessage != null -> "$serverMessage (HTTP ${code()})"
        else -> "Server error (HTTP ${code()})."
    }
}
