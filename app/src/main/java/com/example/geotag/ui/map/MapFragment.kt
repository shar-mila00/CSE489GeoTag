package com.example.geotag.ui.map

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.geotag.MainActivity
import com.example.geotag.R
import com.example.geotag.data.db.LandmarkEntity
import com.example.geotag.repository.LandmarkRepository
import com.example.geotag.util.Formatters
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.io.File

class MapFragment : Fragment() {

    private var mapView: MapView? = null
    private lateinit var repository: LandmarkRepository

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val ctx = requireContext().applicationContext
        val config = Configuration.getInstance()
        config.load(ctx, ctx.getSharedPreferences("osmdroid", Context.MODE_PRIVATE))
        config.userAgentValue = "GeoTagApp/1.0 (${ctx.packageName})"
        val base = File(ctx.cacheDir, "osmdroid")
        val tiles = File(base, "tiles")
        tiles.mkdirs()
        config.osmdroidBasePath = base
        config.osmdroidTileCache = tiles
        return inflater.inflate(R.layout.fragment_map, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        repository = LandmarkRepository.getInstance(requireContext())

        val map = view.findViewById<MapView>(R.id.mapView)
        mapView = map
        
        // MapTiler Streets vector-rendered tiles using key vTZfL5U846Zo6x4cJqLF
        val maptilerKey = "vTZfL5U846Zo6x4cJqLF"
        val mapTilerTileSource = XYTileSource(
            "MapTiler_Streets",
            1, 19, 256, ".png?key=$maptilerKey",
            arrayOf("https://api.maptiler.com/maps/streets-v2/256/"),
            "© MapTiler © OpenStreetMap contributors"
        )
        map.setTileSource(mapTilerTileSource)
        map.setMultiTouchControls(true)
        map.controller.setZoom(7.0)
        map.controller.setCenter(GeoPoint(BANGLADESH_LAT, BANGLADESH_LON)) // center on Bangladesh

        view.findViewById<View>(R.id.btnRefreshMap).setOnClickListener {
            refresh(showSuccess = true)
        }

        refresh(showSuccess = false)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                repository.landmarksFlow.collect { landmarks -> showMarkers(landmarks) }
            }
        }
    }

    private fun refresh(showSuccess: Boolean) {
        viewLifecycleOwner.lifecycleScope.launch {
            val result = repository.refreshLandmarks()
            val host = activity as? MainActivity ?: return@launch
            if (result.fromServer) {
                if (showSuccess) host.showMessage("Landmarks updated")
            } else if (showSuccess && result.message != null) {
                host.showMessage(result.message)
            }
        }
    }

    private fun showMarkers(landmarks: List<LandmarkEntity>) {
        val map = mapView ?: return

        // Colors are relative to the scores actually returned: lowest score = red, highest = green.
        val minScore = landmarks.minOfOrNull { it.score } ?: 0.0
        val maxScore = landmarks.maxOfOrNull { it.score } ?: 0.0
        val density = resources.displayMetrics.density

        map.overlays.clear()
        for (landmark in landmarks) {
            val marker = Marker(map)
            marker.position = GeoPoint(landmark.lat, landmark.lon)
            marker.title = landmark.title
            marker.snippet = "Score: ${Formatters.score(landmark.score)}"
            // Anchor the pointed tip of the pin directly over the geographic position.
            marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            marker.icon = MapPinDrawable(scoreColor(landmark.score, minScore, maxScore), density)
            marker.setOnMarkerClickListener { _, _ ->
                showLandmarkDialog(landmark)
                true
            }
            map.overlays.add(marker)
        }
        map.invalidate()
    }

    private fun scoreColor(score: Double, min: Double, max: Double): Int {
        val fraction = if (max > min) ((score - min) / (max - min)).toFloat() else 0.5f
        val hue = fraction.coerceIn(0f, 1f) * 120f // 0 = red (low) ... 120 = green (high)
        return Color.HSVToColor(floatArrayOf(hue, 0.85f, 0.80f))
    }

    private fun showLandmarkDialog(landmark: LandmarkEntity) {
        val ctx = context ?: return
        val details = buildString {
            append("Score: ${Formatters.score(landmark.score)}\n")
            append("Visits: ${landmark.visitCount}\n")
            append("Average distance: ${Formatters.distance(landmark.avgDistance)}\n")
            append("Location: ${Formatters.coordinate(landmark.lat)}, ${Formatters.coordinate(landmark.lon)}")
        }
        AlertDialog.Builder(ctx)
            .setTitle(landmark.title)
            .setMessage(details)
            .setPositiveButton("Visit") { _, _ ->
                (activity as? MainActivity)?.visitLandmark(landmark)
            }
            .setNegativeButton("Close", null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        mapView?.onResume()
    }

    override fun onPause() {
        super.onPause()
        mapView?.onPause()
    }

    override fun onDestroyView() {
        mapView = null
        super.onDestroyView()
    }

    companion object {
        private const val BANGLADESH_LAT = 23.6850
        private const val BANGLADESH_LON = 90.3563
    }

    /** Custom map pin (teardrop pointer shape with inner white circle) */
    private class MapPinDrawable(
        pinColor: Int,
        density: Float
    ) : Drawable() {

        private val intrinsicW = (32 * density).toInt()
        private val intrinsicH = (44 * density).toInt()

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = pinColor
        }

        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.WHITE
            strokeWidth = 2f * density
        }

        private val innerCirclePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }

        private val path = Path()

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return

            val w = b.width().toFloat()
            val cx = b.exactCenterX()
            val radius = (w / 2f) - 2f
            val cy = b.top + radius + 2f
            val tipY = b.bottom.toFloat() - 2f
            val dy = tipY - cy

            path.reset()
            path.moveTo(cx, tipY)
            path.cubicTo(
                cx - radius * 0.95f, tipY - dy * 0.45f,
                cx - radius, cy + radius * 0.5f,
                cx - radius, cy
            )
            path.arcTo(
                cx - radius, cy - radius,
                cx + radius, cy + radius,
                180f, 180f, false
            )
            path.cubicTo(
                cx + radius, cy + radius * 0.5f,
                cx + radius * 0.95f, tipY - dy * 0.45f,
                cx, tipY
            )
            path.close()

            canvas.drawPath(path, fillPaint)
            canvas.drawPath(path, strokePaint)
            canvas.drawCircle(cx, cy, radius * 0.38f, innerCirclePaint)
        }

        override fun getIntrinsicWidth(): Int = intrinsicW
        override fun getIntrinsicHeight(): Int = intrinsicH

        override fun setAlpha(alpha: Int) {
            fillPaint.alpha = alpha
            strokePaint.alpha = alpha
            innerCirclePaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            fillPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java", ReplaceWith("PixelFormat.TRANSLUCENT"))
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
