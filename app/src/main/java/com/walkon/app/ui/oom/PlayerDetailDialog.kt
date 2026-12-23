package com.walkon.app.ui.oom

import android.content.Context
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.CompoundButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.divider.MaterialDivider
import com.walkon.app.R
import com.walkon.app.appContainer
import com.walkon.app.data.db.Player
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.OrderOfMeritType
import com.walkon.app.domain.model.PlayerRankingSummary
import com.walkon.app.domain.model.OrderOfMeritPlayerBreakdown
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.ui.tournament.TournamentUiHelper
import com.walkon.app.util.DialogHelper
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

object PlayerDetailDialog {

    fun showForCareerPlayer(
        activity: AppCompatActivity,
        careerId: Long,
        playerId: Long,
        initialType: OrderOfMeritType = OrderOfMeritType.OOM
    ) {
        if (careerId <= 0L || (playerId <= 0L && playerId != USER_ID)) return
        val dialogView = LayoutInflater.from(activity).inflate(R.layout.dialog_player_detail, null)
        val layoutLoadingOverlay = dialogView.findViewById<View>(R.id.layoutPlayerDetailLoadingOverlay)
        if (layoutLoadingOverlay != null) {
            UIHelper.bindLoadingOverlay(layoutLoadingOverlay, isVisible = true, message = activity.getString(R.string.loading))
        }

        val dialog = MaterialAlertDialogBuilder(activity)
            .setView(dialogView)
            .setPositiveButton(R.string.dialog_close, null)
            .create()

        dialog.setOnShowListener {
            DialogHelper.styleDialogButtons(dialog)
        }
        dialog.show()
        DialogHelper.configureDialogWindow(dialog)

        activity.lifecycleScope.launch {
            try {
                val breakdown = activity.appContainer.getOrderOfMeritUseCase.getPlayerBreakdown(careerId, playerId, initialType)
                if (!activity.isFinishing && !activity.isDestroyed && dialog.isShowing) {
                    populateDialogContent(activity, dialogView, breakdown)
                    if (layoutLoadingOverlay != null) {
                        UIHelper.bindLoadingOverlay(layoutLoadingOverlay, isVisible = false)
                    }
                }
            } catch (e: Exception) {
                if (dialog.isShowing) {
                    dialog.dismiss()
                }
                activity.appContainer.reportError("Spieler-Details laden", e)
            }
        }
    }

    fun showStaticProfile(context: Context, player: Player) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_player_detail, null)
        val layoutLoadingOverlay = dialogView.findViewById<View>(R.id.layoutPlayerDetailLoadingOverlay)
        if (layoutLoadingOverlay != null) {
            UIHelper.bindLoadingOverlay(layoutLoadingOverlay, isVisible = false)
        }

        val tvPlayerName = dialogView.findViewById<TextView>(R.id.tvOomDetailPlayerName)
        val chipGroupTabs = dialogView.findViewById<ChipGroup>(R.id.chipGroupOomDetailTabs)
        val scrollProfile = dialogView.findViewById<ScrollView>(R.id.scrollOomTabProfile)
        val ivProfileImage = dialogView.findViewById<ImageView>(R.id.ivPlayerProfileImage)
        val layoutTabPrizes = dialogView.findViewById<LinearLayout>(R.id.layoutOomTabPrizes)

        val tvRankingLabelOom = dialogView.findViewById<TextView>(R.id.tvRankingLabelOom)
        val tvRankingValueOom = dialogView.findViewById<TextView>(R.id.tvRankingValueOom)
        val tvRankingLabelPt = dialogView.findViewById<TextView>(R.id.tvRankingLabelPt)
        val tvRankingLabelPc = dialogView.findViewById<TextView>(R.id.tvRankingLabelPc)
        val tvRankingValuePc = dialogView.findViewById<TextView>(R.id.tvRankingValuePc)
        val tvRankingLabelEt = dialogView.findViewById<TextView>(R.id.tvRankingLabelEt)
        val ivProfileTourCard = dialogView.findViewById<ImageView>(R.id.ivProfileTourCard)
        val tvRankingValueTourCard = dialogView.findViewById<TextView>(R.id.tvRankingValueTourCard)
        val tvProfileStatsTitle = dialogView.findViewById<TextView>(R.id.tvProfileStatsTitle)

        UIHelper.attachVerticalEdgeFade(scrollProfile, R.color.dialog_bg)

        UIHelper.bindSmartPlayerName(
            tvPlayerName,
            PlayerUiInfo(
                id = player.id,
                name = player.name,
                countryCode = player.countryCode,
                skill = player.skill
            )
        )

        UIHelper.loadPlayerPortrait(context, player.name, ivProfileImage)

        chipGroupTabs.visibility = View.GONE
        layoutTabPrizes.visibility = View.GONE
        scrollProfile.visibility = View.VISIBLE

        tvRankingLabelOom.text = context.getString(R.string.player_profile_static_skill)
        tvRankingValueOom.text = context.getString(R.string.player_skill_short_format, player.skill)

        bindTourCardStatus(ivProfileTourCard, tvRankingValueTourCard, player.tourCardYear)

        tvRankingLabelPc.text = context.getString(R.string.player_profile_static_prize)
        tvRankingValuePc.text = context.getString(R.string.prize_money_format, player.prizeMoney * 1000.0)

        (tvRankingLabelPt.parent as? View)?.visibility = View.GONE
        (tvRankingLabelEt.parent as? View)?.visibility = View.GONE
        (tvProfileStatsTitle.parent?.parent as? View)?.visibility = View.GONE

        val dialog = MaterialAlertDialogBuilder(context)
            .setView(dialogView)
            .setPositiveButton(R.string.dialog_close, null)
            .create()

        dialog.setOnShowListener {
            DialogHelper.styleDialogButtons(dialog)
        }
        dialog.show()
        DialogHelper.configureDialogWindow(dialog)
    }

    fun show(context: Context, breakdown: OrderOfMeritPlayerBreakdown) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_player_detail, null)
        val layoutLoadingOverlay = dialogView.findViewById<View>(R.id.layoutPlayerDetailLoadingOverlay)
        if (layoutLoadingOverlay != null) {
            UIHelper.bindLoadingOverlay(layoutLoadingOverlay, isVisible = false)
        }

        populateDialogContent(context, dialogView, breakdown)

        val dialog = MaterialAlertDialogBuilder(context)
            .setView(dialogView)
            .setPositiveButton(R.string.dialog_close, null)
            .create()

        dialog.setOnShowListener {
            DialogHelper.styleDialogButtons(dialog)
        }
        dialog.show()
        DialogHelper.configureDialogWindow(dialog)
    }

    private fun populateDialogContent(
        context: Context,
        dialogView: View,
        breakdown: OrderOfMeritPlayerBreakdown
    ) {
        val tvPlayerName = dialogView.findViewById<TextView>(R.id.tvOomDetailPlayerName)

        val chipGroupTabs = dialogView.findViewById<ChipGroup>(R.id.chipGroupOomDetailTabs)
        val chipTabProfile = dialogView.findViewById<Chip>(R.id.chipOomTabProfile)
        val chipTabPrizes = dialogView.findViewById<Chip>(R.id.chipOomTabPrizes)

        val scrollProfile = dialogView.findViewById<ScrollView>(R.id.scrollOomTabProfile)
        val ivProfileImage = dialogView.findViewById<ImageView>(R.id.ivPlayerProfileImage)
        val tvProfileStatsTitle = dialogView.findViewById<TextView>(R.id.tvProfileStatsTitle)
        val layoutProfileStatsRows = dialogView.findViewById<LinearLayout>(R.id.layoutProfileStatsRows)

        val layoutTabPrizes = dialogView.findViewById<LinearLayout>(R.id.layoutOomTabPrizes)
        val actvRanking = dialogView.findViewById<AutoCompleteTextView>(R.id.actvOomDetailRanking)
        val chipQualifiers = dialogView.findViewById<Chip>(R.id.chipOomFilterQualifiers)
        val chipZeroPrize = dialogView.findViewById<Chip>(R.id.chipOomFilterZeroPrize)
        val scrollPrizes = dialogView.findViewById<ScrollView>(R.id.scrollOomPlayerDetail)
        val containerPrizes = dialogView.findViewById<LinearLayout>(R.id.layoutOomDetailContainer)
        val tvPrizesEmpty = dialogView.findViewById<TextView>(R.id.tvOomDetailEmpty)

        UIHelper.attachVerticalEdgeFade(scrollProfile, R.color.dialog_bg)
        UIHelper.attachVerticalEdgeFade(scrollPrizes, R.color.dialog_bg)

        UIHelper.bindSmartPlayerName(
            tvPlayerName,
            PlayerUiInfo(
                id = breakdown.playerId,
                name = breakdown.playerName,
                countryCode = breakdown.countryCode,
            )
        )

        val updateTabSelection = { isProfile: Boolean ->
            scrollProfile.visibility = if (isProfile) View.VISIBLE else View.GONE
            layoutTabPrizes.visibility = if (isProfile) View.GONE else View.VISIBLE
            UIHelper.styleSelectionChip(chipTabProfile, isProfile)
            UIHelper.styleSelectionChip(chipTabPrizes, !isProfile)
        }

        chipGroupTabs.setOnCheckedStateChangeListener { _, checkedIds ->
            val isProfileSelected = checkedIds.contains(R.id.chipOomTabProfile)
            updateTabSelection(isProfileSelected)
        }
        updateTabSelection(true)

        UIHelper.loadPlayerPortrait(context, breakdown.playerName, ivProfileImage, customAvatarPath = breakdown.avatarPath)

        bindProfileRankings(context, dialogView, breakdown.rankings)
        bindTourCardStatus(
            dialogView.findViewById<ImageView>(R.id.ivProfileTourCard),
            dialogView.findViewById<TextView>(R.id.tvRankingValueTourCard),
            breakdown.tourCardYear
        )
        bindProfileStats(context, breakdown, tvProfileStatsTitle, layoutProfileStatsRows)

        var selectedRankingType = breakdown.type

        val getRankingTypeString = { type: OrderOfMeritType ->
            context.getString(
                when (type) {
                    OrderOfMeritType.OOM -> R.string.oom_tab_oom
                    OrderOfMeritType.PT_OOM -> R.string.oom_tab_pt
                    OrderOfMeritType.PC_OOM -> R.string.oom_tab_pc
                    OrderOfMeritType.ET_OOM -> R.string.oom_tab_et
                }
            )
        }

        val rankingLabels = OrderOfMeritType.entries.map { getRankingTypeString(it) }
        val dropdownAdapter = ArrayAdapter(context, R.layout.item_dropdown, rankingLabels)
        actvRanking.setAdapter(dropdownAdapter)
        actvRanking.setText(getRankingTypeString(selectedRankingType), false)
        UIHelper.setupDropdownAutoComplete(actvRanking)

        val updateQualifiersFilterVisibility = {
            if (selectedRankingType == OrderOfMeritType.OOM) {
                chipQualifiers.visibility = View.VISIBLE
            } else {
                chipQualifiers.visibility = View.GONE
                chipQualifiers.isChecked = false
            }
            UIHelper.styleSelectionChip(chipQualifiers, chipQualifiers.isChecked)
        }

        updateQualifiersFilterVisibility()
        UIHelper.styleSelectionChip(chipZeroPrize, chipZeroPrize.isChecked)

        val renderResults = {
            val viewsToRemove = mutableListOf<View>()
            for (i in 0 until containerPrizes.childCount) {
                val child = containerPrizes.getChildAt(i)
                if (child != tvPrizesEmpty) {
                    viewsToRemove.add(child)
                }
            }
            viewsToRemove.forEach { containerPrizes.removeView(it) }

            val seasonGroups = breakdown.breakdownsByType.getValue(selectedRankingType)
            val filteredSeasonGroups = seasonGroups.map { seasonGroup ->
                val filteredResults = seasonGroup.results.filter { result ->
                    if (result.isQualifier) {
                        chipQualifiers.isChecked
                    } else {
                        result.prizeMoney > 0.0 || chipZeroPrize.isChecked
                    }
                }
                seasonGroup.copy(results = filteredResults)
            }.filter { it.results.isNotEmpty() }

            if (filteredSeasonGroups.isEmpty()) {
                tvPrizesEmpty.visibility = View.VISIBLE
            } else {
                tvPrizesEmpty.visibility = View.GONE
                filteredSeasonGroups.forEachIndexed { seasonIndex, seasonGroup ->
                    val groupView = LayoutInflater.from(context).inflate(R.layout.item_entrant_group, containerPrizes, false)
                    val divider = groupView.findViewById<MaterialDivider>(R.id.dividerEntrantGroup)
                    val tvGroupTitle = groupView.findViewById<TextView>(R.id.tvEntrantGroupTitle)

                    tvGroupTitle.text = context.getString(R.string.season_format, seasonGroup.seasonNumber)
                    if (seasonIndex == 0) {
                        divider.visibility = View.GONE
                    } else {
                        divider.visibility = View.VISIBLE
                    }
                    containerPrizes.addView(groupView)

                    seasonGroup.results.forEach { result ->
                        val resultView = LayoutInflater.from(context).inflate(R.layout.item_prize_money, containerPrizes, false)
                        val tvRoundName = resultView.findViewById<TextView>(R.id.tvPrizeRoundName)
                        val tvMatchDistance = resultView.findViewById<TextView>(R.id.tvPrizeMatchDistance)
                        val tvMoney = resultView.findViewById<TextView>(R.id.tvPrizeMoney)

                        tvRoundName.text = result.tournamentName
                        when {
                            result.reachedRoundKey == "HISTORICAL" -> {
                                tvMatchDistance.text = context.getString(R.string.oom_player_detail_round_unknown)
                                tvMatchDistance.setTypeface(null, Typeface.ITALIC)
                                tvMatchDistance.visibility = View.VISIBLE
                            }
                            result.reachedRoundKey != null -> {
                                tvMatchDistance.text = TournamentUiHelper.getDisplayRoundName(result.reachedRoundKey, context)
                                tvMatchDistance.setTypeface(null, Typeface.NORMAL)
                                tvMatchDistance.visibility = View.VISIBLE
                            }
                            else -> {
                                tvMatchDistance.visibility = View.GONE
                            }
                        }
                        tvMoney.text = context.getString(R.string.prize_money_format, result.prizeMoney)
                        containerPrizes.addView(resultView)
                    }
                }
            }
        }

        actvRanking.setOnItemClickListener { _, _, position, _ ->
            val newType = OrderOfMeritType.entries.getOrNull(position) ?: return@setOnItemClickListener
            selectedRankingType = newType
            updateQualifiersFilterVisibility()
            renderResults()
        }

        val chipCheckedChangeListener = CompoundButton.OnCheckedChangeListener { buttonView, _ ->
            val chip = buttonView as? Chip ?: return@OnCheckedChangeListener
            UIHelper.styleSelectionChip(chip, chip.isChecked)
            renderResults()
        }

        chipQualifiers.setOnCheckedChangeListener(chipCheckedChangeListener)
        chipZeroPrize.setOnCheckedChangeListener(chipCheckedChangeListener)

        renderResults()
    }

    private fun bindProfileRankings(
        context: Context,
        dialogView: View,
        rankings: List<PlayerRankingSummary>
    ) {
        val rankingMap = rankings.associateBy { it.type }
        val mapping = listOf(
            OrderOfMeritType.OOM to R.id.tvRankingValueOom,
            OrderOfMeritType.PT_OOM to R.id.tvRankingValuePt,
            OrderOfMeritType.PC_OOM to R.id.tvRankingValuePc,
            OrderOfMeritType.ET_OOM to R.id.tvRankingValueEt
        )

        mapping.forEach { (type, valViewId) ->
            val tvVal = dialogView.findViewById<TextView>(valViewId)
            val summary = rankingMap[type]
            if (summary?.rank != null && summary.prizeMoney != null) {
                val rankText = context.getString(R.string.rank_format, summary.rank)
                val prizeText = context.getString(R.string.prize_money_format, summary.prizeMoney)
                tvVal.text = context.getString(R.string.career_overview_ranking_item_format, rankText, prizeText)
            } else {
                tvVal.text = context.getString(R.string.career_overview_rank_unranked)
            }
        }
    }

    private fun bindProfileStats(
        context: Context,
        breakdown: OrderOfMeritPlayerBreakdown,
        tvTitle: TextView,
        container: LinearLayout
    ) {
        tvTitle.text = context.getString(R.string.player_profile_season_stats_title, breakdown.seasonStats.seasonNumber)
        container.removeAllViews()

        val stats = breakdown.seasonStats
        val statsList = listOf(
            context.getString(R.string.player_profile_stat_tournament_wins) to stats.tournamentWins.toString(),
            context.getString(R.string.player_profile_stat_season_avg) to (stats.threeDartAverage?.let { context.getString(R.string.player_profile_avg_format, it) } ?: context.getString(R.string.match_stats_none)),
            context.getString(R.string.player_profile_stat_first9_avg) to (stats.first9Average?.let { context.getString(R.string.player_profile_avg_format, it) } ?: context.getString(R.string.match_stats_none)),
            context.getString(R.string.match_stats_row_score_till_170) to (stats.averageTill170?.let { context.getString(R.string.player_profile_avg_format, it) } ?: context.getString(R.string.match_stats_none)),
            context.getString(R.string.match_stats_row_score_till_100) to (stats.averageTill100?.let { context.getString(R.string.player_profile_avg_format, it) } ?: context.getString(R.string.match_stats_none)),
            context.getString(R.string.player_profile_stat_180s) to stats.total180s.toString(),
            context.getString(R.string.player_profile_stat_checkout_rate) to (if (stats.checkoutAttempts > 0) {
                val pct = ((stats.checkoutsHit.toDouble() / stats.checkoutAttempts.toDouble()) * 100).roundToInt()
                context.getString(R.string.match_stats_checkout_format, stats.checkoutsHit, stats.checkoutAttempts, pct)
            } else {
                context.getString(R.string.match_stats_none)
            }),
            context.getString(R.string.player_profile_stat_high_finish) to (stats.highFinish?.toString() ?: context.getString(R.string.match_stats_none))
        )

        val inflater = LayoutInflater.from(context)
        statsList.forEach { (label, value) ->
            val rowView = inflater.inflate(R.layout.item_level_info_row, container, false)
            rowView.findViewById<TextView>(R.id.tvLevelRowLabel).text = label
            rowView.findViewById<TextView>(R.id.tvLevelRowAvg).text = value
            container.addView(rowView)
        }
    }

    private fun bindTourCardStatus(
        ivTourCard: ImageView,
        tvNoTourCard: TextView,
        tourCardYear: Int
    ) {
        if (tourCardYear > 0) {
            ivTourCard.visibility = View.VISIBLE
            ivTourCard.setImageResource(
                if (tourCardYear == 1) R.drawable.ic_tour_card_double else R.drawable.ic_tour_card_single
            )
            tvNoTourCard.visibility = View.GONE
        } else {
            ivTourCard.visibility = View.GONE
            tvNoTourCard.visibility = View.VISIBLE
            tvNoTourCard.setText(R.string.player_profile_tourcard_none)
        }
    }
}
