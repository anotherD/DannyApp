package com.walkon.app.ui.stats

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.walkon.app.R
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.tournament.TournamentUiHelper

class RecentMatchesAdapter(
    private val onMatchClick: (RecentMatchUiItem) -> Unit
) : ListAdapter<RecentMatchUiItem, RecentMatchesAdapter.ViewHolder>(RecentMatchDiffCallback) {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val cardMatch: MaterialCardView = view.findViewById(R.id.cardMatch)
        val tvMatchRoundIndex: TextView = view.findViewById(R.id.tvMatchRoundIndex)
        val tvPlayer1Name: TextView = view.findViewById(R.id.tvPlayer1Name)
        val tvPlayer1Score: TextView = view.findViewById(R.id.tvPlayer1Score)
        val tvScoreDivider: TextView = view.findViewById(R.id.tvScoreDivider)
        val tvPlayer2Name: TextView = view.findViewById(R.id.tvPlayer2Name)
        val tvPlayer2Score: TextView = view.findViewById(R.id.tvPlayer2Score)
        val layoutBoardHeader: View = view.findViewById(R.id.layoutBoardHeader)
        val tvBoardHeader: TextView = view.findViewById(R.id.tvBoardHeader)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_tournament_match, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = getItem(position)
        val context = holder.itemView.context

        if (item.showTournamentHeader) {
            holder.layoutBoardHeader.visibility = View.VISIBLE
            holder.tvBoardHeader.text = context.getString(
                R.string.stats_tournament_season_header,
                item.tournamentName,
                item.seasonNumber
            )
        } else {
            holder.layoutBoardHeader.visibility = View.GONE
        }

        holder.tvMatchRoundIndex.text = TournamentUiHelper.formatMatchBadgeText(context, item.matchUiModel.match)

        UIHelper.bindSmartPlayerName(holder.tvPlayer1Name, item.matchUiModel.player1)
        UIHelper.bindSmartPlayerName(holder.tvPlayer2Name, item.matchUiModel.player2, isLeft = false)

        UIHelper.applyMatchCardStyle(
            card = holder.cardMatch,
            item = item.matchUiModel,
            player1Name = holder.tvPlayer1Name,
            player1Score = holder.tvPlayer1Score,
            player2Name = holder.tvPlayer2Name,
            player2Score = holder.tvPlayer2Score,
            matchIndexBadge = holder.tvMatchRoundIndex,
            scoreDivider = holder.tvScoreDivider
        )

        holder.itemView.setOnClickListener {
            onMatchClick(item)
        }
    }

    private object RecentMatchDiffCallback : DiffUtil.ItemCallback<RecentMatchUiItem>() {
        override fun areItemsTheSame(oldItem: RecentMatchUiItem, newItem: RecentMatchUiItem): Boolean {
            return oldItem.matchUiModel.match.id == newItem.matchUiModel.match.id
        }

        override fun areContentsTheSame(oldItem: RecentMatchUiItem, newItem: RecentMatchUiItem): Boolean {
            return oldItem == newItem
        }
    }
}
