package com.walkon.app.ui.settings

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.walkon.app.R
import com.walkon.app.data.db.Player
import com.walkon.app.domain.enums.SkillLevel
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.ui.toColorResId

/**
 * RecyclerView adapter for displaying players in the settings configuration screen.
 */
class SettingsPlayerAdapter(
    private val onPlayerClick: (Player) -> Unit = {}
) : ListAdapter<Player, SettingsPlayerAdapter.PlayerViewHolder>(PlayerDiffCallback) {

    class PlayerViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvPlayerName: TextView = view.findViewById(R.id.tvPlayerName)
        val tvPlayerSkill: TextView = view.findViewById(R.id.tvPlayerSkill)
        val ivTourCard: ImageView = view.findViewById(R.id.ivTourCard)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PlayerViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_config_player, parent, false)
        return PlayerViewHolder(view)
    }

    override fun onBindViewHolder(holder: PlayerViewHolder, position: Int) {
        val player = getItem(position)
        val context = holder.itemView.context

        holder.itemView.setOnClickListener {
            onPlayerClick(player)
        }

        UIHelper.bindSmartPlayerName(
            holder.tvPlayerName,
            PlayerUiInfo(
                id = player.id,
                name = player.name,
                countryCode = player.countryCode,
                skill = player.skill
            )
        )

        holder.tvPlayerSkill.text = context.getString(R.string.player_skill_short_format, player.skill)
        holder.tvPlayerSkill.background?.mutate()?.setTint(ContextCompat.getColor(context, R.color.anthrazit_container))

        val skillColor = getSkillColor(context, player.skill)
        holder.tvPlayerSkill.setTextColor(skillColor)
        //(holder.itemView as? com.google.android.material.card.MaterialCardView)?.strokeColor = skillColor

        if (player.hasTourCard) {
            holder.ivTourCard.visibility = View.VISIBLE
            holder.ivTourCard.setImageResource(if (player.tourCardYear == 1) R.drawable.ic_tour_card_double else R.drawable.ic_tour_card_single)
        } else {
            holder.ivTourCard.visibility = View.GONE
        }
    }

    private fun getSkillColor(context: android.content.Context, level: Int): Int {
        val skillLevel = SkillLevel.fromValue(level)
        return ContextCompat.getColor(context, skillLevel.toColorResId())
    }

    private object PlayerDiffCallback : DiffUtil.ItemCallback<Player>() {
        override fun areItemsTheSame(oldItem: Player, newItem: Player): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: Player, newItem: Player): Boolean {
            return oldItem == newItem
        }
    }
}
