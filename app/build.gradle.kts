import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    // Room's code generator only runs on Kotlin code through KSP. The old
    // `annotationProcessor(...)` line silently skipped every Kotlin file, so
    // AppDatabase_Impl was never generated and the app crashed on launch.
    alias(libs.plugins.ksp)
}

val localProperties = Properties().apply {
    val propertiesFile = rootProject.file("local.properties")

    if (propertiesFile.exists()) {
        propertiesFile.inputStream().use {
            load(it)
        }
    }
}

// API key lookup order:
//   1. LANDMARK_API_KEY in local.properties (not committed to git)
//   2. LANDMARK_API_KEY in gradle.properties / -PLANDMARK_API_KEY=... on the command line
//   3. LANDMARK_API_KEY environment variable
val rawApiKey: String = localProperties.getProperty("LANDMARK_API_KEY")
    ?: (project.findProperty("LANDMARK_API_KEY") as String?)
    ?: System.getenv("LANDMARK_API_KEY")
    ?: ""

val landmarkApiKey = rawApiKey
    .trim()
    .replace("\\", "\\\\")
    .replace("\"", "\\\"")

android {
    namespace = "com.example.geotag"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.geotag"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "LANDMARK_API_KEY", "\"$landmarkApiKey\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)

    // Navigation component
    implementation("androidx.navigation:navigation-fragment-ktx:2.7.7")
    implementation("androidx.navigation:navigation-ui-ktx:2.7.7")

    // Retrofit & OkHttp
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // Coroutines & Lifecycle
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")

    // Room Database (needs 2.7+ for KSP2; 2.6.1 generates broken suspend DAOs under KSP2)
    val roomVersion = "2.7.2"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    // WorkManager
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // OpenStreetMap (osmdroid) for Map View
    implementation("org.osmdroid:osmdroid-android:6.1.18")

    // Coil for Image Loading
    implementation("io.coil-kt:coil:2.6.0")

    // Play Services Location (GPS)
    implementation("com.google.android.gms:play-services-location:21.3.0")
}
