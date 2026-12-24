package com.walkon.app.ui.tournament

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.walkon.app.R
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.ui.CardStyleHelper
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.model.MatchUiModel

class TournamentMatchAdapter(
    private val onMatchClick: (MatchUiModel) -> Unit
) : ListAdapter<MatchUiModel, TournamentMatchAdapter.ViewHolder>(MatchDiffCallback) {

    var qualifierBoardCount: Int = 1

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
        val match = item.match
        val context = holder.itemView.context

        val roundKey = match.round
        val isQualifierRound = TournamentRound.isQualifierRoundKey(roundKey)

        if (isQualifierRound) {
            val boardCount = qualifierBoardCount.coerceAtLeast(1)
            val matchesPerBoard = (currentList.size / boardCount).coerceAtLeast(1)
            if (matchesPerBoard > 0 && match.matchIndex % matchesPerBoard == 0) {
                val boardIdx = match.matchIndex / matchesPerBoard
                holder.layoutBoardHeader.visibility = View.VISIBLE
                holder.tvBoardHeader.text = context.getString(R.string.bracket_board_format, boardIdx + 1)
            } else {
                holder.layoutBoardHeader.visibility = View.GONE
            }
        } else {
            holder.layoutBoardHeader.visibility = View.GONE
        }

        holder.tvMatchRoundIndex.text = TournamentUiHelper.formatMatchBadgeText(context, match)

        UIHelper.bindSmartPlayerName(holder.tvPlayer1Name, item.player1)
        UIHelper.bindSmartPlayerName(holder.tvPlayer2Name, item.player2, isLeft = false)

        CardStyleHelper.applyMatchCardStyle(
            card = holder.cardMatch,
            item = item,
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

    private object MatchDiffCallback : DiffUtil.ItemCallback<MatchUiModel>() {
        override fun areItemsTheSame(oldItem: MatchUiModel, newItem: MatchUiModel): Boolean {
            return oldItem.match.id == newItem.match.id
        }

        override fun areContentsTheSame(oldItem: MatchUiModel, newItem: MatchUiModel): Boolean {
            return oldItem == newItem
        }
    }
}
