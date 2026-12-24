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
import com.walkon.app.data.db.USER_ID
import com.walkon.app.ui.CardStyleHelper
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.ui.tournament.TournamentUiHelper
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class StatsMatchesAdapter(
    private val onMatchClick: (StatsMatchUiItem) -> Unit
) : ListAdapter<StatsMatchUiItem, StatsMatchesAdapter.ViewHolder>(StatsMatchDiffCallback) {

    private val dateFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.GERMAN)

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val cardMatch: MaterialCardView = view.findViewById(R.id.cardMatch)
        val tvMatchRoundIndex: TextView = view.findViewById(R.id.tvMatchRoundIndex)
        val tvMatchDate: TextView = view.findViewById(R.id.tvMatchDate)
        val tvUserScore: TextView = view.findViewById(R.id.tvUserScore)
        val tvScoreDivider: TextView = view.findViewById(R.id.tvScoreDivider)
        val tvOpponentScore: TextView = view.findViewById(R.id.tvOpponentScore)
        val tvOpponentName: TextView = view.findViewById(R.id.tvOpponentName)
        val tvMatchDuration: TextView = view.findViewById(R.id.tvMatchDuration)
        val tvMatchAverage: TextView = view.findViewById(R.id.tvMatchAverage)
        val tvMatchCheckout: TextView = view.findViewById(R.id.tvMatchCheckout)
        val layoutTournamentHeader: View = view.findViewById(R.id.layoutTournamentHeader)
        val tvTournamentHeader: TextView = view.findViewById(R.id.tvTournamentHeader)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_stats_match, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = getItem(position)
        val context = holder.itemView.context

        if (item.showTournamentHeader) {
            holder.layoutTournamentHeader.visibility = View.VISIBLE
            holder.tvTournamentHeader.text = context.getString(
                R.string.stats_matches_tournament_season_header,
                item.tournamentName,
                item.seasonNumber
            )
        } else {
            holder.layoutTournamentHeader.visibility = View.GONE
        }

        holder.tvMatchRoundIndex.text = TournamentUiHelper.formatMatchBadgeText(context, item.matchUiModel.match)

        val syntheticMatch = item.matchUiModel.match.copy(
            player1Id = USER_ID,
            player2Id = item.opponentUi.id,
            player1Score = item.userScore,
            player2Score = item.opponentScore,
            winnerId = if (item.isUserWinner) USER_ID else item.opponentUi.id
        )

        val userPlayerInfo = PlayerUiInfo(
            id = USER_ID,
            name = "",
            countryCode = null,
            avatarPath = null
        )

        val syntheticItem = item.matchUiModel.copy(
            match = syntheticMatch,
            player1 = userPlayerInfo,
            player2 = item.opponentUi,
            isUserMatch = true
        )

        CardStyleHelper.applyMatchCardStyle(
            card = holder.cardMatch,
            item = syntheticItem,
            player1Name = holder.tvMatchDate,
            player1Score = holder.tvUserScore,
            player2Name = holder.tvOpponentName,
            player2Score = holder.tvOpponentScore,
            matchIndexBadge = holder.tvMatchRoundIndex,
            scoreDivider = holder.tvScoreDivider,
            highlightUserMatch = false
        )

        UIHelper.bindSmartPlayerName(holder.tvOpponentName, item.opponentUi, isLeft = false)

        holder.tvMatchDate.text = if (item.completedAt != null && item.completedAt > 0L) {
            val zonedDateTime = Instant.ofEpochMilli(item.completedAt).atZone(ZoneId.systemDefault())
            dateFormatter.format(zonedDateTime)
        } else {
            context.getString(R.string.match_stats_none)
        }

        holder.tvMatchDuration.text = if (item.durationMillis > 0L) {
            val totalSeconds = item.durationMillis / 1000L
            val minutes = totalSeconds / 60
            val seconds = totalSeconds % 60
            context.getString(R.string.stats_match_duration_format, minutes, seconds)
        } else {
            context.getString(R.string.stats_match_duration_none)
        }

        holder.tvMatchAverage.text = if (item.userThreeDartAverage != null) {
            context.getString(R.string.stats_match_avg_format, item.userThreeDartAverage)
        } else {
            context.getString(R.string.match_stats_none)
        }

        holder.tvMatchCheckout.text = if (item.userCheckoutPercentage != null) {
            context.getString(R.string.stats_match_checkout_format, item.userCheckoutPercentage)
        } else {
            context.getString(R.string.stats_match_checkout_none)
        }

        holder.itemView.setOnClickListener {
            onMatchClick(item)
        }
    }

    private object StatsMatchDiffCallback : DiffUtil.ItemCallback<StatsMatchUiItem>() {
        override fun areItemsTheSame(oldItem: StatsMatchUiItem, newItem: StatsMatchUiItem): Boolean {
            return oldItem.matchUiModel.match.id == newItem.matchUiModel.match.id
        }

        override fun areContentsTheSame(oldItem: StatsMatchUiItem, newItem: StatsMatchUiItem): Boolean {
            return oldItem == newItem
        }
    }
}
