package com.walkon.app.ui.match

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.walkon.app.R

data class LegHistoryItem(
    val dartCount: Int,
    val scoreText: String,
    val isPlaceholder: Boolean = false,
    val turnIndex: Int = 0
)

class LegHistoryAdapter(
    private var items: List<LegHistoryItem> = emptyList(),
    private val isRightSide: Boolean = false
) : RecyclerView.Adapter<LegHistoryAdapter.ViewHolder>() {

    var onTurnLongClick: ((turnIndex: Int) -> Unit)? = null

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvRoundLeft: TextView = view.findViewById(R.id.tvHistoryRoundLeft)
        val tvRoundRight: TextView = view.findViewById(R.id.tvHistoryRoundRight)
        val tvScore: TextView = view.findViewById(R.id.tvHistoryScore)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_live_match_history, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        if (item.isPlaceholder) {
            holder.itemView.visibility = View.INVISIBLE
            holder.itemView.setOnLongClickListener(null)
            holder.itemView.isLongClickable = false
        } else {
            holder.itemView.visibility = View.VISIBLE
            holder.tvScore.text = item.scoreText
            if (isRightSide) {
                holder.tvRoundLeft.visibility = View.GONE
                holder.tvRoundRight.visibility = View.VISIBLE
                holder.tvRoundRight.text = item.dartCount.toString()
            } else {
                holder.tvRoundRight.visibility = View.GONE
                holder.tvRoundLeft.visibility = View.VISIBLE
                holder.tvRoundLeft.text = item.dartCount.toString()
            }

            val longClickListener = onTurnLongClick
            if (longClickListener != null) {
                holder.itemView.setOnLongClickListener {
                    longClickListener.invoke(item.turnIndex)
                    true
                }
            } else {
                holder.itemView.setOnLongClickListener(null)
                holder.itemView.isLongClickable = false
            }
        }
    }

    override fun getItemCount(): Int = items.size

    fun submitItems(newItems: List<LegHistoryItem>) {
        items = newItems
        notifyDataSetChanged()
    }
}
