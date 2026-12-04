package com.example.geotag.ui.landmarks

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.example.geotag.R
import com.example.geotag.data.api.RetrofitClient
import com.example.geotag.data.db.LandmarkEntity
import com.example.geotag.util.Formatters

class LandmarkAdapter(
    private val onVisitClick: (LandmarkEntity) -> Unit,
    private val onDeleteClick: (LandmarkEntity) -> Unit
) : ListAdapter<LandmarkEntity, LandmarkAdapter.LandmarkViewHolder>(DIFF_CALLBACK) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LandmarkViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_landmark, parent, false)
        return LandmarkViewHolder(view)
    }

    override fun onBindViewHolder(holder: LandmarkViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class LandmarkViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val imgLandmark: ImageView = itemView.findViewById(R.id.imgLandmark)
        private val txtTitle: TextView = itemView.findViewById(R.id.txtTitle)
        private val txtScore: TextView = itemView.findViewById(R.id.txtScore)
        private val txtDetails: TextView = itemView.findViewById(R.id.txtDetails)
        private val btnVisit: Button = itemView.findViewById(R.id.btnVisit)
        private val btnDelete: Button = itemView.findViewById(R.id.btnDelete)

        fun bind(landmark: LandmarkEntity) {
            txtTitle.text = landmark.title
            txtScore.text = "Score: ${Formatters.score(landmark.score)}"
            txtDetails.text = "Visits: ${landmark.visitCount} · " +
                "${Formatters.coordinate(landmark.lat)}, ${Formatters.coordinate(landmark.lon)}"

            val imageUrl = RetrofitClient.imageUrl(landmark.image)
            if (imageUrl != null) {
                imgLandmark.load(imageUrl) {
                    crossfade(true)
                    placeholder(R.drawable.ic_image_placeholder)
                    error(R.drawable.ic_image_placeholder)
                }
            } else {
                // Cancels any in-flight load from a recycled row, then shows the placeholder.
                imgLandmark.load(R.drawable.ic_image_placeholder)
            }

            btnVisit.setOnClickListener { onVisitClick(landmark) }
            btnDelete.setOnClickListener { onDeleteClick(landmark) }
        }
    }

    companion object {
        private val DIFF_CALLBACK = object : DiffUtil.ItemCallback<LandmarkEntity>() {
            override fun areItemsTheSame(oldItem: LandmarkEntity, newItem: LandmarkEntity): Boolean {
                return oldItem.id == newItem.id
            }

            override fun areContentsTheSame(oldItem: LandmarkEntity, newItem: LandmarkEntity): Boolean {
                return oldItem == newItem
            }
        }
    }
}
