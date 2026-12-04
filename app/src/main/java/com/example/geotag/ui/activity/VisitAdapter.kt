package com.example.geotag.ui.activity

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.geotag.R
import com.example.geotag.data.db.VisitRecordEntity
import com.example.geotag.data.db.VisitStatus
import com.example.geotag.util.Formatters

class VisitAdapter : ListAdapter<VisitRecordEntity, VisitAdapter.VisitViewHolder>(DIFF_CALLBACK) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VisitViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_visit, parent, false)
        return VisitViewHolder(view)
    }

    override fun onBindViewHolder(holder: VisitViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class VisitViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val txtTitle: TextView = itemView.findViewById(R.id.txtVisitLandmarkTitle)
        private val txtStatus: TextView = itemView.findViewById(R.id.txtVisitStatus)
        private val txtTime: TextView = itemView.findViewById(R.id.txtVisitTime)
        private val txtDistance: TextView = itemView.findViewById(R.id.txtVisitDistance)

        fun bind(visit: VisitRecordEntity) {
            txtTitle.text = visit.landmarkTitle
            txtTime.text = "Visited: ${Formatters.dateTime(visit.timestamp)}"

            when (visit.status) {
                VisitStatus.DONE -> {
                    txtStatus.text = "Done"
                    txtStatus.setTextColor(Color.parseColor("#2E7D32"))
                    txtDistance.visibility = View.VISIBLE
                    txtDistance.setTextColor(Color.parseColor("#1B5E20"))
                    txtDistance.text = visit.distance?.let { "Distance: ${Formatters.distance(it)}" }
                        ?: "Distance: not reported"
                }
                VisitStatus.FAILED -> {
                    txtStatus.text = "Failed"
                    txtStatus.setTextColor(Color.parseColor("#D32F2F"))
                    txtDistance.visibility = View.VISIBLE
                    txtDistance.setTextColor(Color.parseColor("#D32F2F"))
                    txtDistance.text = visit.error ?: "Unknown error"
                }
                VisitStatus.QUEUED -> {
                    txtStatus.text = "Queued"
                    txtStatus.setTextColor(Color.parseColor("#757575"))
                    txtDistance.visibility = View.VISIBLE
                    txtDistance.setTextColor(Color.parseColor("#757575"))
                    txtDistance.text = "Waiting for a connection — will be sent automatically"
                }
                else -> {
                    txtStatus.text = "Calculating…"
                    txtStatus.setTextColor(Color.parseColor("#EF6C00"))
                    txtDistance.visibility = View.VISIBLE
                    txtDistance.setTextColor(Color.parseColor("#EF6C00"))
                    txtDistance.text = "Server job #${visit.jobId ?: "?"} is processing this visit"
                }
            }
        }
    }

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<VisitRecordEntity>() {
            override fun areItemsTheSame(oldItem: VisitRecordEntity, newItem: VisitRecordEntity): Boolean {
                return oldItem.localId == newItem.localId
            }

            override fun areContentsTheSame(oldItem: VisitRecordEntity, newItem: VisitRecordEntity): Boolean {
                return oldItem == newItem
            }
        }
    }
}
