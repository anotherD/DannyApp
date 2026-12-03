package com.danny.dannyapp.ui.match

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.danny.dannyapp.R

data class LegHistoryItem(
    val roundNumber: Int,
    val scoreText: String,
    val isLegStart: Boolean = false
)

class LegHistoryAdapter(
    private val items: List<LegHistoryItem>
) : RecyclerView.Adapter<LegHistoryAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvLegStart: TextView = view.findViewById(R.id.tvHistoryLegStart)
        val tvRound: TextView = view.findViewById(R.id.tvHistoryRound)
        val tvScore: TextView = view.findViewById(R.id.tvHistoryScore)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_live_match_history, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        if (item.isLegStart) {
            holder.tvLegStart.visibility = View.VISIBLE
            holder.tvLegStart.text = item.scoreText
            holder.tvRound.visibility = View.GONE
            holder.tvScore.visibility = View.GONE
        } else {
            holder.tvLegStart.visibility = View.GONE
            holder.tvRound.visibility = View.VISIBLE
            holder.tvRound.text = item.roundNumber.toString()
            holder.tvScore.visibility = View.VISIBLE
            holder.tvScore.text = item.scoreText
        }
    }

    override fun getItemCount(): Int = items.size
}
