package com.example.geotag.ui.add

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.ProgressBar
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import coil.load
import com.example.geotag.MainActivity
import com.example.geotag.R
import com.example.geotag.data.db.LandmarkEntity
import com.example.geotag.repository.LandmarkRepository
import com.example.geotag.util.Formatters
import com.example.geotag.util.ImageUtils
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/** "Add/View" tab: create a landmark (title, GPS coordinates, image) and restore deleted ones. */
class AddLandmarkFragment : Fragment() {

    private lateinit var repository: LandmarkRepository

    private var etTitle: EditText? = null
    private var etLat: EditText? = null
    private var etLon: EditText? = null
    private var imgPreview: ImageView? = null
    private var btnSubmit: Button? = null
    private var btnFetch: Button? = null
    private var progress: ProgressBar? = null

    private var selectedImageUri: Uri? = null

    // The system photo picker: no storage permission needed.
    private val pickImage = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            selectedImageUri = uri
            imgPreview?.load(uri)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_add_landmark, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        repository = LandmarkRepository.getInstance(requireContext())

        etTitle = view.findViewById(R.id.etTitle)
        etLat = view.findViewById(R.id.etLat)
        etLon = view.findViewById(R.id.etLon)
        imgPreview = view.findViewById(R.id.imgPreview)
        btnSubmit = view.findViewById(R.id.btnSubmitLandmark)
        btnFetch = view.findViewById(R.id.btnFetchLocation)
        progress = view.findViewById(R.id.progressSubmit)

        selectedImageUri?.let { imgPreview?.load(it) }

        btnFetch?.setOnClickListener { fillCurrentLocation(userInitiated = true) }
        view.findViewById<Button>(R.id.btnSelectImage).setOnClickListener {
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        btnSubmit?.setOnClickListener { submitLandmark() }
        view.findViewById<Button>(R.id.btnViewDeleted).setOnClickListener { showDeletedLandmarks() }

        // Auto-fetch the GPS position for a new entry when the screen first opens.
        if (savedInstanceState == null) {
            fillCurrentLocation(userInitiated = false)
        }
    }

    private fun fillCurrentLocation(userInitiated: Boolean) {
        val host = activity as? MainActivity ?: return
        btnFetch?.isEnabled = false
        host.fetchLocation { location ->
            btnFetch?.isEnabled = true
            if (location != null) {
                etLat?.setText(String.format(Locale.US, "%.6f", location.latitude))
                etLon?.setText(String.format(Locale.US, "%.6f", location.longitude))
            } else if (userInitiated) {
                host.showError(
                    "Location unavailable",
                    "Couldn't get your GPS location. Make sure location is switched on and the permission is granted, " +
                        "or type the coordinates by hand.\n\nOn the emulator: Extended controls (…) ▸ Location."
                )
            } else {
                host.showMessage("Couldn't get your GPS location — enter the coordinates manually.")
            }
        }
    }

    private fun submitLandmark() {
        val titleField = etTitle ?: return
        val latField = etLat ?: return
        val lonField = etLon ?: return

        val title = titleField.text.toString().trim()
        if (title.isEmpty()) {
            titleField.error = "Title is required"
            return
        }
        val lat = latField.text.toString().trim().toDoubleOrNull()
        if (lat == null || lat < -90.0 || lat > 90.0) {
            latField.error = "Latitude must be between -90 and 90"
            return
        }
        val lon = lonField.text.toString().trim().toDoubleOrNull()
        if (lon == null || lon < -180.0 || lon > 180.0) {
            lonField.error = "Longitude must be between -180 and 180"
            return
        }

        val host = activity as? MainActivity ?: return
        val appContext = requireContext().applicationContext
        val imageUri = selectedImageUri

        setBusy(true)
        // Run on the activity's scope so the upload finishes (and reports) even if the user
        // switches tabs while it is in progress.
        host.lifecycleScope.launch {
            var imageFile: File? = null
            if (imageUri != null) {
                imageFile = ImageUtils.prepareForUpload(appContext, imageUri)
                if (imageFile == null) {
                    setBusy(false)
                    host.showError(
                        "Image problem",
                        "The selected image couldn't be read. Choose a different image, or create the landmark without one."
                    )
                    return@launch
                }
            }

            val result = repository.createLandmark(title, lat, lon, imageFile)
            setBusy(false)
            if (result.success) {
                host.showMessage(result.message)
                clearForm()
            } else {
                host.showError("Couldn't add landmark", result.message)
            }
        }
    }

    private fun setBusy(busy: Boolean) {
        btnSubmit?.isEnabled = !busy
        btnSubmit?.text = if (busy) "Uploading…" else "Create landmark"
        progress?.visibility = if (busy) View.VISIBLE else View.GONE
    }

    private fun clearForm() {
        etTitle?.setText("")
        etLat?.setText("")
        etLon?.setText("")
        selectedImageUri = null
        imgPreview?.load(R.drawable.ic_image_placeholder)
    }

    private fun showDeletedLandmarks() {
        val host = activity as? MainActivity ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val deleted = repository.getDeletedLandmarks()
            val ctx = context ?: return@launch
            if (deleted.isEmpty()) {
                host.showMessage("No deleted landmarks.")
                return@launch
            }
            val names = deleted
                .map { "${it.title}  (score ${Formatters.score(it.score)})" }
                .toTypedArray()
            AlertDialog.Builder(ctx)
                .setTitle("Deleted landmarks — tap to restore")
                .setItems(names) { _, which -> restore(deleted[which]) }
                .setNegativeButton("Close", null)
                .show()
        }
    }

    private fun restore(landmark: LandmarkEntity) {
        val host = activity as? MainActivity ?: return
        host.lifecycleScope.launch {
            val result = repository.restoreLandmark(landmark.id)
            if (result.success) {
                host.showMessage("${landmark.title} restored.")
            } else {
                host.showError("Couldn't restore landmark", result.message)
            }
        }
    }

    override fun onDestroyView() {
        etTitle = null
        etLat = null
        etLon = null
        imgPreview = null
        btnSubmit = null
        btnFetch = null
        progress = null
        super.onDestroyView()
    }
}
