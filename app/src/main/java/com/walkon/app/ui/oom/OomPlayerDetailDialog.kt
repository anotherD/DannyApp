package com.walkon.app.ui.oom

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.walkon.app.R
import com.walkon.app.domain.enums.OrderOfMeritType
import com.walkon.app.domain.model.OrderOfMeritPlayerBreakdown
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.ui.tournament.TournamentUiHelper
import com.walkon.app.util.DialogHelper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.divider.MaterialDivider

object OomPlayerDetailDialog {

    fun show(context: Context, breakdown: OrderOfMeritPlayerBreakdown) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_oom_player_detail, null)
        val tvPlayerName = dialogView.findViewById<TextView>(R.id.tvOomDetailPlayerName)
        val tvSubtitle = dialogView.findViewById<TextView>(R.id.tvOomDetailSubtitle)
        val scrollView = dialogView.findViewById<ScrollView>(R.id.scrollOomPlayerDetail)
        val container = dialogView.findViewById<LinearLayout>(R.id.layoutOomDetailContainer)
        val tvEmpty = dialogView.findViewById<TextView>(R.id.tvOomDetailEmpty)

        UIHelper.attachVerticalEdgeFade(scrollView, R.color.anthrazit_container_hoch)

        UIHelper.bindSmartPlayerName(
            tvPlayerName,
            PlayerUiInfo(
                id = breakdown.playerId,
                name = breakdown.playerName,
                countryCode = breakdown.countryCode
            )
        )

        val typeString = context.getString(
            when (breakdown.type) {
                OrderOfMeritType.OOM -> R.string.oom_tab_oom
                OrderOfMeritType.PT_OOM -> R.string.oom_tab_pt
                OrderOfMeritType.PC_OOM -> R.string.oom_tab_pc
                OrderOfMeritType.ET_OOM -> R.string.oom_tab_et
            }
        )
        tvSubtitle.text = context.getString(R.string.oom_player_detail_subtitle, typeString)

        if (breakdown.seasonGroups.isEmpty()) {
            tvEmpty.visibility = View.VISIBLE
        } else {
            tvEmpty.visibility = View.GONE
            breakdown.seasonGroups.forEachIndexed { seasonIndex, seasonGroup ->
                val groupView = LayoutInflater.from(context).inflate(R.layout.item_entrant_group, container, false)
                val divider = groupView.findViewById<MaterialDivider>(R.id.dividerEntrantGroup)
                val tvGroupTitle = groupView.findViewById<TextView>(R.id.tvEntrantGroupTitle)

                tvGroupTitle.text = context.getString(R.string.season_format, seasonGroup.seasonNumber)
                if (seasonIndex == 0) {
                    divider.visibility = View.GONE
                } else {
                    divider.visibility = View.VISIBLE
                }
                container.addView(groupView)

                seasonGroup.results.forEach { result ->
                    val resultView = LayoutInflater.from(context).inflate(R.layout.item_prize_money, container, false)
                    val tvRoundName = resultView.findViewById<TextView>(R.id.tvPrizeRoundName)
                    val tvMatchDistance = resultView.findViewById<TextView>(R.id.tvPrizeMatchDistance)
                    val tvMoney = resultView.findViewById<TextView>(R.id.tvPrizeMoney)

                    tvRoundName.text = result.tournamentName
                    if (result.reachedRoundKey != null && result.reachedRoundKey != "HISTORICAL") {
                        tvMatchDistance.text = TournamentUiHelper.getDisplayRoundName(result.reachedRoundKey, context)
                        tvMatchDistance.visibility = View.VISIBLE
                    } else {
                        tvMatchDistance.visibility = View.GONE
                    }
                    tvMoney.text = if (result.prizeMoney > 0.0) {
                        context.getString(R.string.prize_money_format, result.prizeMoney)
                    } else {
                        "£0"
                    }
                    container.addView(resultView)
                }
            }
        }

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
}
