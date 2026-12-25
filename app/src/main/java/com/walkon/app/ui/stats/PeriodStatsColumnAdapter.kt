package com.walkon.app.ui.stats

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.walkon.app.R
import com.walkon.app.domain.usecase.CareerPeriodStatsColumn
import java.util.Locale

class PeriodStatsColumnAdapter : ListAdapter<CareerPeriodStatsColumn, PeriodStatsColumnAdapter.ColumnViewHolder>(
    PeriodStatsHeaderAdapter.StatsColumnDiffCallback
) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ColumnViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_stats_period_column, parent, false)
        return ColumnViewHolder(view)
    }

    override fun onBindViewHolder(holder: ColumnViewHolder, position: Int) {
        val item = getItem(position)
        val context = holder.itemView.context
        val none = context.getString(R.string.match_stats_none)

        // Abschnitt Allgemein
        holder.tvValLegs.text = item.legsPlayed.toString()
        holder.tvValDarts.text = item.dartsThrown.toString()

        // Abschnitt Matches
        holder.tvValMatches.text = if (item.matchesPlayed > 0) item.matchesPlayed.toString() else none
        holder.tvValMatchesWon.text = formatCountWithPercent(item.matchesPlayed, item.matchesWon, item.matchWinPercentage, context, none)
        holder.tvValSets.text = if (item.setsPlayed > 0) item.setsPlayed.toString() else none
        holder.tvValSetsWon.text = formatCountWithPercent(item.setsPlayed, item.setsWon, item.setWinPercentage, context, none)
        holder.tvValMatchesLegs.text = if (item.legsPlayed > 0) item.legsPlayed.toString() else none
        holder.tvValLegsWon.text = formatCountWithPercent(item.legsPlayed, item.legsWon, item.legWinPercentage, context, none)
        holder.tvValHolds.text = formatPercent(item.holdPercentage, context, none)
        holder.tvValBreaks.text = formatPercent(item.breakPercentage, context, none)

        // Abschnitt Averages
        holder.tvValAvg.text = formatAvg(item.threeDartAverage, none)
        holder.tvValFirst9.text = formatAvg(item.first9Average, none)
        holder.tvValAvg170.text = formatAvg(item.averageTill170, none)
        holder.tvValAvg100.text = formatAvg(item.averageTill100, none)
        holder.tvValDartsPerLeg.text = formatDartsPerLeg(item.dartsPerLeg, none)
        holder.tvValDart1Avg.text = formatAvg(item.firstDartAverage, none)
        holder.tvValDart2Avg.text = formatAvg(item.secondDartAverage, none)
        holder.tvValDart3Avg.text = formatAvg(item.thirdDartAverage, none)
        holder.tvValBestLeg.text = if (item.bestLegDarts != null && item.bestLegDarts > 0) {
            context.getString(R.string.match_stats_darts_format, item.bestLegDarts)
        } else {
            none
        }
        holder.tvValBestLegAvg.text = formatAvg(item.bestLegAverage, none)
        holder.tvValHighscore.text = item.highestTurnScore?.toString() ?: none

        // Abschnitt Checkouts
        holder.tvValHighCheckout.text = item.highestCheckout?.toString() ?: none
        holder.tvValDoubles.text = if (item.checkoutAttempts > 0 && item.checkoutPercentage != null) {
            val ratio = context.getString(R.string.stats_ratio_format, item.checkoutsHit, item.checkoutAttempts)
            context.getString(
                R.string.stats_value_with_percent_format,
                ratio,
                item.checkoutPercentage
            )
        } else {
            none
        }
        holder.tvValAvgCheckout.text = formatOneDecimal(item.averageCheckoutScore, none)
        holder.tvValTopCheckouts.text = formatTopCheckouts(item, context, none)
        holder.tvValCheckDart1.text = if (item.checkoutPercentDart1 != null) {
            context.getString(R.string.stats_percent_format, item.checkoutPercentDart1)
        } else {
            none
        }
        holder.tvValCheckDart2.text = if (item.checkoutPercentDart2 != null) {
            context.getString(R.string.stats_percent_format, item.checkoutPercentDart2)
        } else {
            none
        }
        holder.tvValCheckDart3.text = if (item.checkoutPercentDart3 != null) {
            context.getString(R.string.stats_percent_format, item.checkoutPercentDart3)
        } else {
            none
        }

        // Abschnitt Sonstiges
        holder.tvValPlayDuration.text = formatDuration(item.totalDurationMillis, context, none)
    }

    private fun formatAvg(value: Double?, noneText: String): String {
        return if (value != null) String.format(Locale.US, "%.2f", value) else noneText
    }

    private fun formatDartsPerLeg(value: Double?, noneText: String): String {
        return if (value != null) String.format(Locale.US, "%.1f", value) else noneText
    }

    private fun formatOneDecimal(value: Double?, noneText: String): String {
        return if (value != null) String.format(Locale.US, "%.1f", value) else noneText
    }

    private fun formatCountWithPercent(total: Int, won: Int, percentage: Int?, context: Context, noneText: String): String {
        return if (total > 0 && percentage != null) {
            context.getString(R.string.stats_value_with_percent_format, won.toString(), percentage)
        } else {
            noneText
        }
    }

    private fun formatPercent(percentage: Int?, context: Context, noneText: String): String {
        return if (percentage != null) {
            context.getString(R.string.stats_percent_format, percentage)
        } else {
            noneText
        }
    }

    private fun formatTopCheckouts(item: CareerPeriodStatsColumn, context: Context, noneText: String): String {
        if (item.topCheckoutDoubles.isEmpty()) return noneText
        return item.topCheckoutDoubles.joinToString("\n") { entry ->
            context.getString(R.string.stats_top_checkout_entry_format, entry.sector, entry.count)
        }
    }

    private fun formatDuration(millis: Long, context: Context, noneText: String): String {
        if (millis <= 0L) return noneText
        val totalMinutes = millis / 60000L
        return if (totalMinutes < 60L) {
            val minutes = if (totalMinutes == 0L) 1L else totalMinutes
            context.getString(R.string.stats_duration_minutes_format, minutes)
        } else {
            val hours = totalMinutes / 60L
            val minutes = totalMinutes % 60L
            context.getString(R.string.stats_duration_hours_minutes_format, hours, minutes)
        }
    }

    class ColumnViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val tvValLegs: TextView = itemView.findViewById(R.id.tvValLegs)
        val tvValDarts: TextView = itemView.findViewById(R.id.tvValDarts)
        val tvValMatches: TextView = itemView.findViewById(R.id.tvValMatches)
        val tvValMatchesWon: TextView = itemView.findViewById(R.id.tvValMatchesWon)
        val tvValSets: TextView = itemView.findViewById(R.id.tvValSets)
        val tvValSetsWon: TextView = itemView.findViewById(R.id.tvValSetsWon)
        val tvValMatchesLegs: TextView = itemView.findViewById(R.id.tvValMatchesLegs)
        val tvValLegsWon: TextView = itemView.findViewById(R.id.tvValLegsWon)
        val tvValHolds: TextView = itemView.findViewById(R.id.tvValHolds)
        val tvValBreaks: TextView = itemView.findViewById(R.id.tvValBreaks)
        val tvValAvg: TextView = itemView.findViewById(R.id.tvValAvg)
        val tvValFirst9: TextView = itemView.findViewById(R.id.tvValFirst9)
        val tvValAvg170: TextView = itemView.findViewById(R.id.tvValAvg170)
        val tvValAvg100: TextView = itemView.findViewById(R.id.tvValAvg100)
        val tvValDartsPerLeg: TextView = itemView.findViewById(R.id.tvValDartsPerLeg)
        val tvValDart1Avg: TextView = itemView.findViewById(R.id.tvValDart1Avg)
        val tvValDart2Avg: TextView = itemView.findViewById(R.id.tvValDart2Avg)
        val tvValDart3Avg: TextView = itemView.findViewById(R.id.tvValDart3Avg)
        val tvValBestLeg: TextView = itemView.findViewById(R.id.tvValBestLeg)
        val tvValBestLegAvg: TextView = itemView.findViewById(R.id.tvValBestLegAvg)
        val tvValHighscore: TextView = itemView.findViewById(R.id.tvValHighscore)
        val tvValHighCheckout: TextView = itemView.findViewById(R.id.tvValHighCheckout)
        val tvValDoubles: TextView = itemView.findViewById(R.id.tvValDoubles)
        val tvValAvgCheckout: TextView = itemView.findViewById(R.id.tvValAvgCheckout)
        val tvValTopCheckouts: TextView = itemView.findViewById(R.id.tvValTopCheckouts)
        val tvValCheckDart1: TextView = itemView.findViewById(R.id.tvValCheckDart1)
        val tvValCheckDart2: TextView = itemView.findViewById(R.id.tvValCheckDart2)
        val tvValCheckDart3: TextView = itemView.findViewById(R.id.tvValCheckDart3)
        val tvValPlayDuration: TextView = itemView.findViewById(R.id.tvValPlayDuration)
    }
}
