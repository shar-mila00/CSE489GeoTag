package com.example.geotag.ui.landmarks

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.geotag.MainActivity
import com.example.geotag.R
import com.example.geotag.data.db.LandmarkEntity
import com.example.geotag.repository.LandmarkRepository
import kotlinx.coroutines.launch

class LandmarksListFragment : Fragment() {

    private lateinit var repository: LandmarkRepository
    private lateinit var adapter: LandmarkAdapter
    private var txtEmpty: TextView? = null

    private var allLandmarks: List<LandmarkEntity> = emptyList()
    private var searchQuery: String = ""
    private var minScoreFilter: Double? = null
    private var sortDescending: Boolean = true

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_landmarks_list, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        repository = LandmarkRepository.getInstance(requireContext())

        val rvLandmarks = view.findViewById<RecyclerView>(R.id.rvLandmarks)
        val etSearch = view.findViewById<EditText>(R.id.etSearch)
        val etMinScore = view.findViewById<EditText>(R.id.etMinScore)
        val btnSort = view.findViewById<Button>(R.id.btnSort)
        val btnRefresh = view.findViewById<Button>(R.id.btnRefreshList)
        txtEmpty = view.findViewById(R.id.txtEmpty)

        adapter = LandmarkAdapter(
            onVisitClick = { landmark -> (activity as? MainActivity)?.visitLandmark(landmark) },
            onDeleteClick = { landmark -> confirmDelete(landmark) }
        )
        rvLandmarks.layoutManager = LinearLayoutManager(requireContext())
        rvLandmarks.adapter = adapter

        etSearch.setText(searchQuery)
        etMinScore.setText(minScoreFilter?.let { it.toString() } ?: "")
        btnSort.text = sortLabel()

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim() ?: ""
                applyFiltersAndSort()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        etMinScore.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                minScoreFilter = s?.toString()?.trim()?.toDoubleOrNull()
                applyFiltersAndSort()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        btnSort.setOnClickListener {
            sortDescending = !sortDescending
            btnSort.text = sortLabel()
            applyFiltersAndSort()
        }

        btnRefresh.setOnClickListener { refresh(showSuccess = true) }

        refresh(showSuccess = false)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                repository.landmarksFlow.collect { landmarks ->
                    allLandmarks = landmarks
                    applyFiltersAndSort()
                }
            }
        }
    }

    private fun sortLabel(): String = if (sortDescending) "Score ↓" else "Score ↑"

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

    private fun applyFiltersAndSort() {
        var filtered = allLandmarks

        if (searchQuery.isNotEmpty()) {
            filtered = filtered.filter { it.title.contains(searchQuery, ignoreCase = true) }
        }

        val minScore = minScoreFilter
        if (minScore != null) {
            filtered = filtered.filter { it.score >= minScore }
        }

        filtered = if (sortDescending) {
            filtered.sortedByDescending { it.score }
        } else {
            filtered.sortedBy { it.score }
        }

        adapter.submitList(filtered)

        txtEmpty?.let { empty ->
            empty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
            empty.text = if (allLandmarks.isEmpty()) {
                "No landmarks yet.\nConnect to the internet and tap Refresh, or add one in the Add/View tab."
            } else {
                "No landmarks match your search / minimum score."
            }
        }
    }

    private fun confirmDelete(landmark: LandmarkEntity) {
        val ctx = context ?: return
        AlertDialog.Builder(ctx)
            .setTitle("Delete landmark")
            .setMessage("Delete '${landmark.title}'? You can undo this right after, or restore it later from the Add/View tab.")
            .setPositiveButton("Delete") { _, _ -> deleteLandmark(landmark) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteLandmark(landmark: LandmarkEntity) {
        // Launched on the host activity's scope so the result still shows if the user switches tabs.
        val host = activity as? MainActivity ?: return
        host.lifecycleScope.launch {
            val result = repository.deleteLandmark(landmark.id)
            if (result.success) {
                host.showMessage(result.message, "UNDO") {
                    host.lifecycleScope.launch {
                        val restored = repository.restoreLandmark(landmark.id)
                        host.showMessage(restored.message)
                    }
                }
            } else {
                host.showError("Delete failed", result.message)
            }
        }
    }

    override fun onDestroyView() {
        txtEmpty = null
        super.onDestroyView()
    }
}
