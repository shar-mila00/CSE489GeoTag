package com.example.geotag

import android.Manifest
import android.content.Intent
import android.location.Location
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.geotag.data.db.LandmarkEntity
import com.example.geotag.data.db.VisitRecordEntity
import com.example.geotag.data.db.VisitStatus
import com.example.geotag.repository.LandmarkRepository
import com.example.geotag.repository.VisitOutcome
import com.example.geotag.ui.activity.ActivityFragment
import com.example.geotag.ui.add.AddLandmarkFragment
import com.example.geotag.ui.landmarks.LandmarksListFragment
import com.example.geotag.ui.map.MapFragment
import com.example.geotag.util.Formatters
import com.example.geotag.util.LocationHelper
import com.example.geotag.worker.SyncScheduler
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.launch

/**
 * Single activity hosting the four tabs. It also owns the things every tab needs:
 * the location permission + GPS lookup, the "visit a landmark" flow, and the
 * success / failure messages when a background visit job completes.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var repository: LandmarkRepository
    private lateinit var bottomNav: BottomNavigationView

    private var pendingLocationCallback: ((Location?) -> Unit)? = null

    /** Last status we saw for each visit row, used to detect pending -> done/failed. */
    private val knownVisitStatuses = HashMap<Long, String>()

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val callback = pendingLocationCallback
        pendingLocationCallback = null
        if (granted) {
            resolveLocation(callback)
        } else {
            showLocationPermissionDeniedDialog()
            callback?.invoke(null)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // targetSdk 35 forces edge-to-edge: opt in explicitly so every API level behaves the same,
        // then keep our content clear of the system bars / keyboard.
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        val root = findViewById<View>(R.id.root)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            // Consumed here so the bottom navigation doesn't add the same inset a second time.
            WindowInsetsCompat.CONSUMED
        }

        repository = LandmarkRepository.getInstance(applicationContext)
        bottomNav = findViewById(R.id.bottomNavigation)

        if (!repository.hasApiKey()) {
            showError("API key missing", LandmarkRepository.MISSING_KEY_MESSAGE)
        }

        // Resume anything still pending after an app restart (queued visits, running jobs).
        SyncScheduler.enqueue(applicationContext)

        if (savedInstanceState == null) {
            showFragment("MAP") { MapFragment() }
        }

        bottomNav.setOnItemSelectedListener { menuItem ->
            when (menuItem.itemId) {
                R.id.navigation_map -> showFragment("MAP") { MapFragment() }
                R.id.navigation_landmarks -> showFragment("LANDMARKS") { LandmarksListFragment() }
                R.id.navigation_activity -> showFragment("ACTIVITY") { ActivityFragment() }
                R.id.navigation_add -> showFragment("ADD") { AddLandmarkFragment() }
            }
            true
        }

        // Tell the user when a background visit job finishes (distance or error).
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                repository.visitsFlow.collect { visits -> announceFinishedVisits(visits) }
            }
        }
    }

    private fun showFragment(tag: String, createFragment: () -> Fragment) {
        val fragment = supportFragmentManager.findFragmentByTag(tag) ?: createFragment()
        supportFragmentManager.beginTransaction()
            .replace(R.id.fragmentContainer, fragment, tag)
            .commit()
    }

    // ------------------------------------------------------------------
    // Messages (used by all fragments)
    // ------------------------------------------------------------------

    fun showMessage(message: String, actionLabel: String? = null, action: (() -> Unit)? = null) {
        val snackbar = Snackbar.make(findViewById(R.id.root), message, Snackbar.LENGTH_LONG)
        snackbar.setAnchorView(bottomNav)
        if (actionLabel != null && action != null) {
            snackbar.setAction(actionLabel) { action() }
        }
        snackbar.show()
    }

    fun showError(title: String, message: String) {
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    // ------------------------------------------------------------------
    // GPS
    // ------------------------------------------------------------------

    /** Asks for the location permission if needed, then reports the current GPS fix (or null). */
    fun fetchLocation(onResult: (Location?) -> Unit) {
        if (LocationHelper.hasPermission(this)) {
            resolveLocation(onResult)
        } else {
            pendingLocationCallback = onResult
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    private fun resolveLocation(callback: ((Location?) -> Unit)?) {
        lifecycleScope.launch {
            val location = LocationHelper.getCurrentLocation(applicationContext)
            callback?.invoke(location)
        }
    }

    private fun showLocationPermissionDeniedDialog() {
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this)
            .setTitle("Location permission needed")
            .setMessage("GeoTag needs your GPS location to visit a landmark or to fill in coordinates for a new one.")
            .setPositiveButton("Open settings") { _, _ ->
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                intent.data = Uri.fromParts("package", packageName, null)
                startActivity(intent)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ------------------------------------------------------------------
    // Visit flow
    // ------------------------------------------------------------------

    /**
     * 1. get the current GPS location, 2. send visit_landmark (returns a job_id),
     * 3. WorkManager polls get_job_status in the background, 4. announceFinishedVisits()
     * shows the distance once the job is done.
     */
    fun visitLandmark(landmark: LandmarkEntity) {
        showMessage("Getting your GPS location…")
        fetchLocation { location ->
            if (location == null) {
                showError(
                    "Location unavailable",
                    "Couldn't get your GPS location. Make sure location is switched on and the permission is granted, then try again.\n\n" +
                        "On the emulator: open Extended controls (…) ▸ Location and set a position."
                )
                return@fetchLocation
            }
            lifecycleScope.launch {
                when (val outcome = repository.submitVisit(
                    landmarkId = landmark.id,
                    title = landmark.title,
                    userLat = location.latitude,
                    userLon = location.longitude
                )) {
                    is VisitOutcome.Submitted ->
                        showMessage("Visit to ${landmark.title} sent. Calculating distance…")
                    is VisitOutcome.Queued ->
                        showMessage(outcome.message)
                    is VisitOutcome.Failed ->
                        showError("Visit failed", outcome.message)
                }
            }
        }
    }

    private fun announceFinishedVisits(visits: List<VisitRecordEntity>) {
        for (visit in visits) {
            val previous = knownVisitStatuses[visit.localId]
            if (previous != null && previous != visit.status) {
                when (visit.status) {
                    VisitStatus.DONE -> {
                        val distance = visit.distance?.let { Formatters.distance(it) } ?: "unknown"
                        showMessage("Visit complete: ${visit.landmarkTitle} — distance $distance")
                    }
                    VisitStatus.FAILED -> showError(
                        "Visit failed",
                        "Your visit to ${visit.landmarkTitle} could not be completed.\n\n${visit.error ?: "Unknown error"}"
                    )
                }
            }
            knownVisitStatuses[visit.localId] = visit.status
        }
    }
}
