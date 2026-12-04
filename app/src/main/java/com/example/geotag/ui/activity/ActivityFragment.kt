package com.example.geotag.ui.activity

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.geotag.MainActivity
import com.example.geotag.R
import com.example.geotag.repository.LandmarkRepository
import com.example.geotag.worker.SyncScheduler
import kotlinx.coroutines.launch

class ActivityFragment : Fragment() {

    private lateinit var repository: LandmarkRepository
    private lateinit var adapter: VisitAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        return inflater.inflate(R.layout.fragment_activity, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        repository = LandmarkRepository.getInstance(requireContext())

        val rvVisits = view.findViewById<RecyclerView>(R.id.rvVisits)
        val btnSync = view.findViewById<Button>(R.id.btnSyncVisits)
        val txtEmpty = view.findViewById<TextView>(R.id.txtEmptyVisits)

        adapter = VisitAdapter()
        rvVisits.layoutManager = LinearLayoutManager(requireContext())
        rvVisits.adapter = adapter

        btnSync.setOnClickListener {
            val host = activity as? MainActivity
            host?.showMessage("Syncing visits...")
            btnSync.isEnabled = false
            viewLifecycleOwner.lifecycleScope.launch {
                repository.syncPending()
                if (isAdded) btnSync.isEnabled = true
                host?.showMessage("Sync finished — visits updated!")
            }
            SyncScheduler.enqueue(requireContext())
        }

        // Room is the single source of truth. Automatically sync when opening the tab,
        // and observe changes reactively.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    repository.syncPending()
                }
                launch {
                    repository.visitsFlow.collect { visits ->
                        adapter.submitList(visits)
                        txtEmpty.visibility = if (visits.isEmpty()) View.VISIBLE else View.GONE
                    }
                }
            }
        }
    }
}
