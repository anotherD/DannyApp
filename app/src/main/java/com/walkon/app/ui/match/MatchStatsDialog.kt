package com.walkon.app.ui.match

import android.content.Context
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.StringRes
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.walkon.app.R
import com.walkon.app.data.db.MatchPlayerStatsEntity
import com.walkon.app.domain.model.HeadToHeadStats
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.util.DialogHelper
import java.util.Locale

object MatchStatsDialog {

    fun show(
        context: Context,
        player1Stats: MatchPlayerStatsEntity,
        player2Stats: MatchPlayerStatsEntity,
        player1Ui: PlayerUiInfo,
        player2Ui: PlayerUiInfo,
        winnerId: Long?,
        isSetFormat: Boolean,
        tournamentName: String,
        roundDisplayName: String,
        durationMillis: Long = 0L,
        @StringRes titleResId: Int = R.string.live_match_finished_title,
        onDismiss: (() -> Unit)? = null
    ) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_match_stats, null)

        val tvTitle = dialogView.findViewById<TextView>(R.id.tvMatchStatsTitle)
        tvTitle.setText(titleResId)

        val tvSubtitle = dialogView.findViewById<TextView>(R.id.tvMatchStatsSubtitle)
        tvSubtitle.text = context.getString(R.string.match_stats_subtitle_format, tournamentName, roundDisplayName)

        val tvMatchStatsDuration = dialogView.findViewById<TextView>(R.id.tvMatchStatsDuration)
        if (durationMillis > 0L) {
            val totalSeconds = durationMillis / 1000L
            val minutes = totalSeconds / 60
            val seconds = totalSeconds % 60
            tvMatchStatsDuration.text = context.getString(R.string.match_stats_duration_format, minutes, seconds)
            tvMatchStatsDuration.visibility = View.VISIBLE
        } else {
            tvMatchStatsDuration.visibility = View.GONE
        }

        val tvP1 = dialogView.findViewById<TextView>(R.id.tvMatchStatsPlayer1)
        val tvP2 = dialogView.findViewById<TextView>(R.id.tvMatchStatsPlayer2)

        UIHelper.bindSmartPlayerName(tvP1, player1Ui, isLeft = true)
        UIHelper.bindSmartPlayerName(tvP2, player2Ui, isLeft = false)

        val tvMatchStatsScoreLeft = dialogView.findViewById<TextView>(R.id.tvMatchStatsScoreLeft)
        val tvMatchStatsScoreRight = dialogView.findViewById<TextView>(R.id.tvMatchStatsScoreRight)
        val scoreLeft = if (isSetFormat) player1Stats.setsWon else player1Stats.legsWon
        val scoreRight = if (isSetFormat) player2Stats.setsWon else player2Stats.legsWon
        tvMatchStatsScoreLeft.text = scoreLeft.toString()
        tvMatchStatsScoreRight.text = scoreRight.toString()

        UIHelper.loadPlayerPortrait(
            context,
            player1Ui.name,
            dialogView.findViewById(R.id.ivMatchStatsPlayer1Portrait),
            customAvatarPath = player1Ui.avatarPath
        )
        UIHelper.loadPlayerPortrait(
            context,
            player2Ui.name,
            dialogView.findViewById(R.id.ivMatchStatsPlayer2Portrait),
            customAvatarPath = player2Ui.avatarPath
        )

        if (winnerId != null) {
            if (winnerId == player1Ui.id) {
                tvP1.setTypeface(tvP1.typeface, Typeface.BOLD)
                tvP2.setTypeface(tvP2.typeface, Typeface.NORMAL)
            } else if (winnerId == player2Ui.id) {
                tvP1.setTypeface(tvP1.typeface, Typeface.NORMAL)
                tvP2.setTypeface(tvP2.typeface, Typeface.BOLD)
            } else {
                tvP1.setTypeface(tvP1.typeface, Typeface.NORMAL)
                tvP2.setTypeface(tvP2.typeface, Typeface.NORMAL)
            }
        } else {
            tvP1.setTypeface(tvP1.typeface, Typeface.NORMAL)
            tvP2.setTypeface(tvP2.typeface, Typeface.NORMAL)
        }

        val scrollMatchStats = dialogView.findViewById<ScrollView>(R.id.scrollMatchStats)
        UIHelper.attachVerticalEdgeFade(scrollMatchStats, R.color.dialog_bg)

        val inflater = LayoutInflater.from(context)

        val containerOverview = bindSectionCard(dialogView, R.id.cardSectionOverview, R.string.match_stats_section_overview)
        val containerResultLegs = bindSectionCard(dialogView, R.id.cardSectionResultLegs, R.string.match_stats_section_result_legs)
        val containerAverages = bindSectionCard(dialogView, R.id.cardSectionAverages, R.string.match_stats_section_averages)
        val containerScoring = bindSectionCard(dialogView, R.id.cardSectionScoring, R.string.match_stats_section_scoring)
        val containerCheckouts = bindSectionCard(dialogView, R.id.cardSectionCheckouts, R.string.match_stats_section_checkouts)

        // 1. Übersicht
        if (isSetFormat) {
            addStatRow(inflater, containerOverview, context.getString(R.string.match_stats_row_sets), player1Stats.setsWon.toString(), player2Stats.setsWon.toString())
        }
        addStatRow(inflater, containerOverview, context.getString(R.string.match_stats_row_legs), player1Stats.legsWon.toString(), player2Stats.legsWon.toString())
        addStatRow(inflater, containerOverview, context.getString(R.string.match_stats_row_avg_3dart), formatAvg(player1Stats.threeDartAverage), formatAvg(player2Stats.threeDartAverage))
        addStatRow(inflater, containerOverview, context.getString(R.string.match_stats_row_scoring_avg), formatScoringAvg(player1Stats.pointsTill170, player1Stats.dartsTill170), formatScoringAvg(player2Stats.pointsTill170, player2Stats.dartsTill170))
        addStatRow(inflater, containerOverview, context.getString(R.string.match_stats_row_checkout_rate), formatCheckoutRatio(player1Stats.checkoutsHit, player1Stats.checkoutAttempts), formatCheckoutRatio(player2Stats.checkoutsHit, player2Stats.checkoutAttempts))
        addStatRow(inflater, containerOverview, context.getString(R.string.live_match_checkout_percent_label), formatCheckoutPercent(player1Stats.checkoutsHit, player1Stats.checkoutAttempts), formatCheckoutPercent(player2Stats.checkoutsHit, player2Stats.checkoutAttempts))
        addStatRow(inflater, containerOverview, context.getString(R.string.match_stats_row_best_leg), formatDarts(player1Stats.bestLegDarts, context), formatDarts(player2Stats.bestLegDarts, context))
        addStatRow(inflater, containerOverview, context.getString(R.string.match_stats_row_100_plus_finishes), player1Stats.count100PlusFinishes.toString(), player2Stats.count100PlusFinishes.toString())

        // 2. Ergebnis & Legs
        if (isSetFormat) {
            addStatRow(inflater, containerResultLegs, context.getString(R.string.match_stats_row_sets), player1Stats.setsWon.toString(), player2Stats.setsWon.toString())
        }
        addStatRow(inflater, containerResultLegs, context.getString(R.string.match_stats_row_legs), player1Stats.legsWon.toString(), player2Stats.legsWon.toString())
        addStatRow(inflater, containerResultLegs, context.getString(R.string.match_stats_row_breaks), player1Stats.legsWonAgainstThrow.toString(), player2Stats.legsWonAgainstThrow.toString())
        addStatRow(inflater, containerResultLegs, context.getString(R.string.match_stats_row_best_leg), formatDarts(player1Stats.bestLegDarts, context), formatDarts(player2Stats.bestLegDarts, context))
        addStatRow(inflater, containerResultLegs, context.getString(R.string.match_stats_row_worst_leg), formatDarts(player1Stats.worstLegDarts, context), formatDarts(player2Stats.worstLegDarts, context))

        // 3. Averages
        addStatRow(inflater, containerAverages, context.getString(R.string.match_stats_row_avg_3dart), formatAvg(player1Stats.threeDartAverage), formatAvg(player2Stats.threeDartAverage))
        addStatRow(inflater, containerAverages, context.getString(R.string.match_stats_row_avg_first9), formatAvg(player1Stats.first9Average), formatAvg(player2Stats.first9Average))
        addStatRow(inflater, containerAverages, context.getString(R.string.match_stats_row_score_till_170), formatScoringAvg(player1Stats.pointsTill170, player1Stats.dartsTill170), formatScoringAvg(player2Stats.pointsTill170, player2Stats.dartsTill170))
        addStatRow(inflater, containerAverages, context.getString(R.string.match_stats_row_score_till_100), formatScoringAvg(player1Stats.pointsTill100, player1Stats.dartsTill100), formatScoringAvg(player2Stats.pointsTill100, player2Stats.dartsTill100))

        // 4. Scoring
        addStatRow(inflater, containerScoring, context.getString(R.string.match_stats_row_180), player1Stats.count180.toString(), player2Stats.count180.toString())
        addStatRow(inflater, containerScoring, context.getString(R.string.match_stats_row_160_plus), player1Stats.count160Plus.toString(), player2Stats.count160Plus.toString())
        addStatRow(inflater, containerScoring, context.getString(R.string.match_stats_row_140_plus), player1Stats.count140Plus.toString(), player2Stats.count140Plus.toString())
        addStatRow(inflater, containerScoring, context.getString(R.string.match_stats_row_120_plus), player1Stats.count120Plus.toString(), player2Stats.count120Plus.toString())
        addStatRow(inflater, containerScoring, context.getString(R.string.match_stats_row_100_plus), player1Stats.count100Plus.toString(), player2Stats.count100Plus.toString())
        addStatRow(inflater, containerScoring, context.getString(R.string.match_stats_row_80_plus), player1Stats.count80Plus.toString(), player2Stats.count80Plus.toString())
        addStatRow(inflater, containerScoring, context.getString(R.string.match_stats_row_60_plus), player1Stats.count60Plus.toString(), player2Stats.count60Plus.toString())

        // 5. Checkouts
        addStatRow(inflater, containerCheckouts, context.getString(R.string.match_stats_row_checkout_rate), formatCheckoutRatio(player1Stats.checkoutsHit, player1Stats.checkoutAttempts), formatCheckoutRatio(player2Stats.checkoutsHit, player2Stats.checkoutAttempts))
        addStatRow(inflater, containerCheckouts, context.getString(R.string.live_match_checkout_percent_label), formatCheckoutPercent(player1Stats.checkoutsHit, player1Stats.checkoutAttempts), formatCheckoutPercent(player2Stats.checkoutsHit, player2Stats.checkoutAttempts))
        addStatRow(inflater, containerCheckouts, context.getString(R.string.match_stats_row_high_finish), formatHighFinish(player1Stats.highFinish, context), formatHighFinish(player2Stats.highFinish, context))
        addStatRow(inflater, containerCheckouts, context.getString(R.string.match_stats_row_100_plus_finishes), player1Stats.count100PlusFinishes.toString(), player2Stats.count100PlusFinishes.toString())

        val dialog = MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_WalkOn_MaterialAlertDialog)
            .setView(dialogView)
            .setOnDismissListener { onDismiss?.invoke() }
            .setCancelable(true)
            .create()

        dialogView.findViewById<View>(R.id.btnDialogClose).setOnClickListener { dialog.dismiss() }

        dialog.show()
        DialogHelper.configureDialogWindow(dialog)
    }

    /**
     * Zeigt den Head-to-Head-Vergleich zweier Spieler für ein anstehendes Match an.
     */
    fun showHeadToHead(
        context: Context,
        stats: HeadToHeadStats,
        player1Ui: PlayerUiInfo,
        player2Ui: PlayerUiInfo,
        tournamentName: String,
        roundDisplayName: String
    ) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_match_stats, null)

        val tvTitle = dialogView.findViewById<TextView>(R.id.tvMatchStatsTitle)
        tvTitle.setText(R.string.head_to_head_title)

        val tvSubtitle = dialogView.findViewById<TextView>(R.id.tvMatchStatsSubtitle)
        tvSubtitle.text = context.getString(R.string.match_stats_subtitle_format, tournamentName, roundDisplayName)

        val tvPlayer1 = dialogView.findViewById<TextView>(R.id.tvMatchStatsPlayer1)
        val tvPlayer2 = dialogView.findViewById<TextView>(R.id.tvMatchStatsPlayer2)

        UIHelper.bindSmartPlayerName(tvPlayer1, player1Ui, isLeft = true)
        UIHelper.bindSmartPlayerName(tvPlayer2, player2Ui, isLeft = false)
        tvPlayer1.setTypeface(tvPlayer1.typeface, Typeface.NORMAL)
        tvPlayer2.setTypeface(tvPlayer2.typeface, Typeface.NORMAL)

        dialogView.findViewById<TextView>(R.id.tvMatchStatsScoreLeft).visibility = View.GONE
        dialogView.findViewById<TextView>(R.id.tvMatchStatsScoreDivider).visibility = View.GONE
        dialogView.findViewById<TextView>(R.id.tvMatchStatsScoreRight).visibility = View.GONE
        dialogView.findViewById<TextView>(R.id.tvMatchStatsVs).visibility = View.VISIBLE

        UIHelper.loadPlayerPortrait(
            context,
            player1Ui.name,
            dialogView.findViewById(R.id.ivMatchStatsPlayer1Portrait),
            customAvatarPath = player1Ui.avatarPath
        )
        UIHelper.loadPlayerPortrait(
            context,
            player2Ui.name,
            dialogView.findViewById(R.id.ivMatchStatsPlayer2Portrait),
            customAvatarPath = player2Ui.avatarPath
        )

        val scrollMatchStats = dialogView.findViewById<ScrollView>(R.id.scrollMatchStats)
        UIHelper.attachVerticalEdgeFade(scrollMatchStats, R.color.dialog_bg)

        val inflater = LayoutInflater.from(context)

        val containerOverall = bindSectionCard(
            dialogView,
            R.id.cardSectionOverview,
            context.getString(R.string.head_to_head_section_overall)
        )
        val containerSeason = bindSectionCard(
            dialogView,
            R.id.cardSectionResultLegs,
            context.getString(R.string.head_to_head_section_season, stats.seasonNumber)
        )
        dialogView.findViewById<View>(R.id.cardSectionAverages).visibility = View.GONE
        dialogView.findViewById<View>(R.id.cardSectionScoring).visibility = View.GONE
        dialogView.findViewById<View>(R.id.cardSectionCheckouts).visibility = View.GONE

        val player1Summary = stats.player1
        val player2Summary = stats.player2
        val noneText = context.getString(R.string.match_stats_none)

        // 1. Gesamt
        addStatRow(
            inflater,
            containerOverall,
            context.getString(R.string.head_to_head_row_wins),
            player1Summary.headToHeadWins.toString(),
            player2Summary.headToHeadWins.toString()
        )
        addStatRow(
            inflater,
            containerOverall,
            context.getString(R.string.head_to_head_row_oom),
            player1Summary.oomRank?.let { context.getString(R.string.rank_format, it) } ?: noneText,
            player2Summary.oomRank?.let { context.getString(R.string.rank_format, it) } ?: noneText
        )
        addStatRow(
            inflater,
            containerOverall,
            context.getString(R.string.head_to_head_row_tournament_wins),
            player1Summary.careerTournamentWins.toString(),
            player2Summary.careerTournamentWins.toString()
        )

        // 2. Saison X
        addStatRow(
            inflater,
            containerSeason,
            context.getString(R.string.match_stats_row_avg_3dart),
            player1Summary.seasonThreeDartAverage?.let { formatAvg(it) } ?: noneText,
            player2Summary.seasonThreeDartAverage?.let { formatAvg(it) } ?: noneText
        )
        addStatRow(
            inflater,
            containerSeason,
            context.getString(R.string.match_stats_row_scoring_avg),
            player1Summary.seasonScoringAverageTill170?.let { formatAvg(it) } ?: noneText,
            player2Summary.seasonScoringAverageTill170?.let { formatAvg(it) } ?: noneText
        )
        addStatRow(
            inflater,
            containerSeason,
            context.getString(R.string.head_to_head_row_180s),
            player1Summary.season180s.toString(),
            player2Summary.season180s.toString()
        )
        addStatRow(
            inflater,
            containerSeason,
            context.getString(R.string.head_to_head_row_checkout_pct),
            if (player1Summary.seasonCheckoutAttempts > 0) {
                formatCheckoutPercent(player1Summary.seasonCheckoutsHit, player1Summary.seasonCheckoutAttempts)
            } else {
                noneText
            },
            if (player2Summary.seasonCheckoutAttempts > 0) {
                formatCheckoutPercent(player2Summary.seasonCheckoutsHit, player2Summary.seasonCheckoutAttempts)
            } else {
                noneText
            }
        )
        addStatRow(
            inflater,
            containerSeason,
            context.getString(R.string.match_stats_row_high_finish),
            formatHighFinish(player1Summary.seasonHighFinish ?: 0, context),
            formatHighFinish(player2Summary.seasonHighFinish ?: 0, context)
        )

        val dialog = MaterialAlertDialogBuilder(context, R.style.ThemeOverlay_WalkOn_MaterialAlertDialog)
            .setView(dialogView)
            .setCancelable(true)
            .create()

        dialogView.findViewById<View>(R.id.btnDialogClose).setOnClickListener { dialog.dismiss() }

        dialog.show()
        DialogHelper.configureDialogWindow(dialog)
    }

    private fun bindSectionCard(dialogView: View, cardId: Int, @StringRes titleResId: Int): LinearLayout {
        return bindSectionCard(dialogView, cardId, dialogView.context.getString(titleResId))
    }

    private fun bindSectionCard(dialogView: View, cardId: Int, title: String): LinearLayout {
        val cardView = dialogView.findViewById<View>(cardId)
        cardView.findViewById<TextView>(R.id.tvStatsCardTitle).text = title
        return cardView.findViewById(R.id.layoutStatsCardRows)
    }

    private fun addStatRow(
        inflater: LayoutInflater,
        container: ViewGroup,
        label: String,
        valLeft: String,
        valRight: String
    ) {
        val rowView = inflater.inflate(R.layout.item_match_stat_row, container, false)
        rowView.findViewById<TextView>(R.id.tvStatLabelCenter).text = label
        rowView.findViewById<TextView>(R.id.tvStatValueLeft).text = valLeft
        rowView.findViewById<TextView>(R.id.tvStatValueRight).text = valRight
        container.addView(rowView)
    }

    private fun formatAvg(value: Double): String {
        return String.format(Locale.US, "%.2f", value)
    }

    private fun formatScoringAvg(points: Int, darts: Int): String {
        if (darts <= 0) return "0.00"
        val avg = (points.toDouble() / darts.toDouble()) * 3.0
        return String.format(Locale.US, "%.2f", avg)
    }

    private fun formatCheckoutRatio(hit: Int, attempts: Int): String = "$hit/$attempts"

    private fun formatCheckoutPercent(hit: Int, attempts: Int): String {
        val pct = if (attempts > 0) Math.round((hit.toDouble() / attempts.toDouble()) * 100).toInt() else 0
        return "$pct %"
    }

    private fun formatDarts(darts: Int?, context: Context): String {
        return if (darts != null && darts > 0) {
            context.getString(R.string.match_stats_darts_format, darts)
        } else {
            context.getString(R.string.match_stats_none)
        }
    }

    private fun formatHighFinish(highFinish: Int, context: Context): String {
        return if (highFinish > 0) {
            highFinish.toString()
        } else {
            context.getString(R.string.match_stats_none)
        }
    }
}
