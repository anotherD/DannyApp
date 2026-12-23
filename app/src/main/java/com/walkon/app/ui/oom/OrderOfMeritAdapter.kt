package com.walkon.app.ui.oom

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.walkon.app.R
import com.walkon.app.domain.model.OrderOfMeritEntry
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.model.PlayerUiInfo

class OrderOfMeritAdapter(
    private val onItemClick: (OrderOfMeritEntry) -> Unit
) : ListAdapter<OrderOfMeritEntry, OrderOfMeritAdapter.OomViewHolder>(OomDiffCallback) {

    class OomViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view.findViewById(R.id.cardOomItem)
        val tvRank: TextView = view.findViewById(R.id.tvRank)
        val tvPlayerName: TextView = view.findViewById(R.id.tvPlayerName)
        val tvPrizeMoney: TextView = view.findViewById(R.id.tvPrizeMoney)
        val ivTourCard: ImageView = view.findViewById(R.id.ivTourCard)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): OomViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_order_of_merit, parent, false)
        return OomViewHolder(view)
    }

    override fun onBindViewHolder(holder: OomViewHolder, position: Int) {
        val entry = getItem(position)
        val context = holder.itemView.context
        holder.tvRank.text = context.getString(R.string.rank_format, entry.rank)

        UIHelper.bindSmartPlayerName(
            holder.tvPlayerName,
            PlayerUiInfo(
                id = entry.playerId,
                name = entry.name,
                countryCode = entry.countryCode
            )
        )

        holder.tvPrizeMoney.text = context.getString(R.string.prize_money_format, entry.prizeMoney)

        if (entry.tourCardYear > 0) {
            holder.ivTourCard.visibility = View.VISIBLE
            holder.ivTourCard.setImageResource(if (entry.tourCardYear == 1) R.drawable.ic_tour_card_double else R.drawable.ic_tour_card_single)
        } else {
            holder.ivTourCard.visibility = View.GONE
        }

        holder.card.setOnClickListener { onItemClick(entry) }

        UIHelper.applyBevelCardBorder(
            holder.card,
            fillColorOverride = context.getColor(if (entry.isUser) R.color.match_card_user else R.color.card_bg),
            strokeColorOverride = context.getColor(if (entry.isUser) R.color.match_card_stroke_user else R.color.card_stroke)
        )
        if (entry.isUser) {
            holder.tvPlayerName.setTextColor(context.getColor(R.color.text_accent))
        } else {
            holder.tvPlayerName.setTextColor(context.getColor(R.color.text_primary))
        }
    }

    private object OomDiffCallback : DiffUtil.ItemCallback<OrderOfMeritEntry>() {
        override fun areItemsTheSame(oldItem: OrderOfMeritEntry, newItem: OrderOfMeritEntry): Boolean {
            return oldItem.playerId == newItem.playerId
        }

        override fun areContentsTheSame(oldItem: OrderOfMeritEntry, newItem: OrderOfMeritEntry): Boolean {
            return oldItem == newItem
        }
    }
}
