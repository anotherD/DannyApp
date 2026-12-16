package com.walkon.app.ui.stats

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.walkon.app.R
import com.walkon.app.domain.usecase.CareerPeriodStatsColumn
import com.walkon.app.domain.usecase.StatsPeriodGranularity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class PeriodStatsHeaderAdapter(
    private val granularity: StatsPeriodGranularity
) : ListAdapter<CareerPeriodStatsColumn, PeriodStatsHeaderAdapter.HeaderViewHolder>(StatsColumnDiffCallback) {

    private val zoneId = ZoneId.systemDefault()
    private val dayFormatter = DateTimeFormatter.ofPattern("dd.MM.yy", Locale.GERMAN)
    private val yearFormatter = DateTimeFormatter.ofPattern("yyyy", Locale.GERMAN)
    private val monthFormatter = DateTimeFormatter.ofPattern("MMM yy", Locale.GERMAN)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HeaderViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_period_stats_header, parent, false)
        return HeaderViewHolder(view)
    }

    override fun onBindViewHolder(holder: HeaderViewHolder, position: Int) {
        val item = getItem(position)
        val zonedDateTime = Instant.ofEpochMilli(item.epochStartMillis).atZone(zoneId)
        val formattedTitle = when (granularity) {
            StatsPeriodGranularity.DAY -> dayFormatter.format(zonedDateTime)
            StatsPeriodGranularity.MONTH -> monthFormatter.format(zonedDateTime).replace(".", "")
            StatsPeriodGranularity.YEAR -> yearFormatter.format(zonedDateTime)
        }
        holder.tvHeader.text = formattedTitle
    }

    class HeaderViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val tvHeader: TextView = itemView.findViewById(R.id.tvStatsPeriodHeader)
    }

    object StatsColumnDiffCallback : DiffUtil.ItemCallback<CareerPeriodStatsColumn>() {
        override fun areItemsTheSame(oldItem: CareerPeriodStatsColumn, newItem: CareerPeriodStatsColumn): Boolean {
            return oldItem.periodKey == newItem.periodKey
        }

        override fun areContentsTheSame(oldItem: CareerPeriodStatsColumn, newItem: CareerPeriodStatsColumn): Boolean {
            return oldItem == newItem
        }
    }
}
