package com.danny.dannyapp.ui.match

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.danny.dannyapp.R

data class LegHistoryItem(
    val roundNumber: Int,
    val scoreText: String
)

class LegHistoryAdapter(
    private val items: List<LegHistoryItem>
) : RecyclerView.Adapter<LegHistoryAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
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
        holder.tvRound.text = item.roundNumber.toString()
        holder.tvScore.text = item.scoreText
    }

    override fun getItemCount(): Int = items.size
}
