package com.walkon.app.ui.oom

import android.content.Context
import android.graphics.BitmapFactory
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
import com.walkon.app.domain.model.OomPlayerRankingSummary
import com.walkon.app.domain.model.OrderOfMeritPlayerBreakdown
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.ui.tournament.TournamentUiHelper
import com.walkon.app.util.DialogHelper
import java.io.IOException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

object OomPlayerDetailDialog {

    fun showForCareerPlayer(
        activity: AppCompatActivity,
        careerId: Long,
        playerId: Long,
        initialType: OrderOfMeritType = OrderOfMeritType.OOM
    ) {
        if (careerId <= 0L || (playerId <= 0L && playerId != USER_ID)) return
        activity.lifecycleScope.launch {
            try {
                val breakdown = activity.appContainer.getOrderOfMeritUseCase.getPlayerBreakdown(careerId, playerId, initialType)
                if (!activity.isFinishing && !activity.isDestroyed) {
                    show(activity, breakdown)
                }
            } catch (e: Exception) {
                activity.appContainer.reportError("Spieler-Details laden", e)
            }
        }
    }

    fun showStaticProfile(context: Context, player: Player) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_oom_player_detail, null)
        val tvPlayerName = dialogView.findViewById<TextView>(R.id.tvOomDetailPlayerName)
        val chipGroupTabs = dialogView.findViewById<ChipGroup>(R.id.chipGroupOomDetailTabs)
        val scrollProfile = dialogView.findViewById<ScrollView>(R.id.scrollOomTabProfile)
        val ivProfileImage = dialogView.findViewById<ImageView>(R.id.ivPlayerProfileImage)
        val layoutTabPrizes = dialogView.findViewById<LinearLayout>(R.id.layoutOomTabPrizes)

        val tvRankingLabelOom = dialogView.findViewById<TextView>(R.id.tvRankingLabelOom)
        val tvRankingValueOom = dialogView.findViewById<TextView>(R.id.tvRankingValueOom)
        val tvRankingLabelPt = dialogView.findViewById<TextView>(R.id.tvRankingLabelPt)
        val tvRankingValuePt = dialogView.findViewById<TextView>(R.id.tvRankingValuePt)
        val tvRankingLabelPc = dialogView.findViewById<TextView>(R.id.tvRankingLabelPc)
        val tvRankingValuePc = dialogView.findViewById<TextView>(R.id.tvRankingValuePc)
        val tvRankingLabelEt = dialogView.findViewById<TextView>(R.id.tvRankingLabelEt)
        val tvProfileStatsTitle = dialogView.findViewById<TextView>(R.id.tvProfileStatsTitle)

        UIHelper.attachVerticalEdgeFade(scrollProfile, R.color.anthrazit_container_hoch)

        UIHelper.bindSmartPlayerName(
            tvPlayerName,
            PlayerUiInfo(
                id = player.id,
                name = player.name,
                countryCode = player.countryCode,
                skill = player.skill
            )
        )

        loadPlayerPortrait(context, player.name, ivProfileImage)

        chipGroupTabs.visibility = View.GONE
        layoutTabPrizes.visibility = View.GONE
        scrollProfile.visibility = View.VISIBLE

        tvRankingLabelOom.text = context.getString(R.string.player_profile_static_skill)
        tvRankingValueOom.text = context.getString(R.string.player_skill_short_format, player.skill)

        tvRankingLabelPt.text = context.getString(R.string.player_profile_static_tourcard)
        tvRankingValuePt.text = when (player.tourCardYear) {
            1 -> context.getString(R.string.player_profile_tourcard_year_1)
            2 -> context.getString(R.string.player_profile_tourcard_year_2)
            else -> context.getString(R.string.player_profile_tourcard_none)
        }

        tvRankingLabelPc.text = context.getString(R.string.player_profile_static_prize)
        tvRankingValuePc.text = context.getString(R.string.prize_money_format, player.prizeMoney * 1000.0)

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
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_oom_player_detail, null)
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

        UIHelper.attachVerticalEdgeFade(scrollProfile, R.color.anthrazit_container_hoch)
        UIHelper.attachVerticalEdgeFade(scrollPrizes, R.color.anthrazit_container_hoch)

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

        loadPlayerPortrait(context, breakdown.playerName, ivProfileImage)

        bindProfileRankings(context, dialogView, breakdown.rankings)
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

    private fun loadPlayerPortrait(context: Context, playerName: String, imageView: ImageView) {
        val slug = playerName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        val bitmap = try {
            context.assets.open("players/$slug.webp").use { inputStream ->
                BitmapFactory.decodeStream(inputStream)
            }
        } catch (_: IOException) {
            try {
                context.assets.open("players/anonymous.webp").use { inputStream ->
                    BitmapFactory.decodeStream(inputStream)
                }
            } catch (_: IOException) {
                null
            }
        }
        imageView.setImageBitmap(bitmap)
        if (bitmap != null) {
            imageView.post {
                if (imageView.width > 0 && imageView.height > 0) {
                    val scale = maxOf(imageView.width.toFloat() / bitmap.width.toFloat(), imageView.height.toFloat() / bitmap.height.toFloat())
                    val dx = (imageView.width.toFloat() - bitmap.width.toFloat() * scale) / 2f
                    imageView.imageMatrix = android.graphics.Matrix().apply { setScale(scale, scale); postTranslate(dx, 0f) }
                } else {
                    imageView.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                        override fun onLayoutChange(
                            v: View,
                            left: Int,
                            top: Int,
                            right: Int,
                            bottom: Int,
                            oldLeft: Int,
                            oldTop: Int,
                            oldRight: Int,
                            oldBottom: Int
                        ) {
                            imageView.removeOnLayoutChangeListener(this)
                            if (imageView.width > 0 && imageView.height > 0) {
                                val scale = maxOf(imageView.width.toFloat() / bitmap.width.toFloat(), imageView.height.toFloat() / bitmap.height.toFloat())
                                val dx = (imageView.width.toFloat() - bitmap.width.toFloat() * scale) / 2f
                                imageView.imageMatrix = android.graphics.Matrix().apply { setScale(scale, scale); postTranslate(dx, 0f) }
                            }
                        }
                    })
                }
            }
        }
    }

    private fun bindProfileRankings(
        context: Context,
        dialogView: View,
        rankings: List<OomPlayerRankingSummary>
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
                val rankStr = context.getString(R.string.rank_format, summary.rank)
                val moneyStr = context.getString(R.string.prize_money_format, summary.prizeMoney)
                tvVal.text = "$rankStr ($moneyStr)"
            } else {
                tvVal.text = context.getString(R.string.match_stats_none)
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
            context.getString(R.string.player_profile_stat_checkout_rate) to (if (stats.checkoutAttempts > 0) {
                val pct = ((stats.checkoutsHit.toDouble() / stats.checkoutAttempts.toDouble()) * 100).roundToInt()
                context.getString(R.string.match_stats_checkout_format, stats.checkoutsHit, stats.checkoutAttempts, pct)
            } else {
                context.getString(R.string.match_stats_none)
            }),
            context.getString(R.string.player_profile_stat_high_finish) to (stats.highFinish?.toString() ?: context.getString(R.string.match_stats_none)),
            context.getString(R.string.player_profile_stat_180s) to stats.total180s.toString()
        )

        val inflater = LayoutInflater.from(context)
        statsList.forEach { (label, value) ->
            val rowView = inflater.inflate(R.layout.item_level_info_row, container, false)
            rowView.findViewById<TextView>(R.id.tvLevelRowLabel).text = label
            rowView.findViewById<TextView>(R.id.tvLevelRowAvg).text = value
            container.addView(rowView)
        }
    }
}
