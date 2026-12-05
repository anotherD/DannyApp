package com.danny.dannyapp.ui.career

import android.content.Context
import android.graphics.Typeface
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.danny.dannyapp.R
import com.danny.dannyapp.domain.enums.MatchDistancePreset
import com.danny.dannyapp.domain.enums.MatchFormatType
import com.danny.dannyapp.domain.enums.TournamentEvent
import com.danny.dannyapp.ui.UIHelper
import com.danny.dannyapp.ui.tournament.TournamentUiHelper
import com.danny.dannyapp.util.DialogHelper
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Dialog displaying an overview of match distance rules across all tournament categories
 * in a compact 4-column comparison table.
 */
object CareerDistanceInfoDialog {

    private data class TournamentCategoryInfo(
        val titleResId: Int,
        val event: TournamentEvent,
        val noteResId: Int? = null
    )

    /**
     * Displays the match distance information dialog with the specified selected preset highlighted.
     */
    fun show(context: Context, selectedPreset: MatchDistancePreset = MatchDistancePreset.ORIGINAL) {
        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_distance_info, null)
        val scrollView = dialogView.findViewById<ScrollView>(R.id.scrollDistanceTable)
        val tableContainer = dialogView.findViewById<LinearLayout>(R.id.layoutDistanceTableContainer)

        UIHelper.attachVerticalEdgeFade(scrollView, R.color.anthrazit_container_hoch)

        val categories = listOf(
            TournamentCategoryInfo(R.string.career_distance_category_world_masters, TournamentEvent.WORLD_MASTERS),
            TournamentCategoryInfo(R.string.career_distance_category_players_championship, TournamentEvent.PLAYERS_CHAMPIONSHIP),
            TournamentCategoryInfo(R.string.career_distance_category_european_tour, TournamentEvent.EUROPEAN_TOUR),
            TournamentCategoryInfo(R.string.career_distance_category_qualifier, TournamentEvent.QUALIFIER_ET),
            TournamentCategoryInfo(R.string.career_distance_category_uk_open_european_open, TournamentEvent.UK_OPEN),
            TournamentCategoryInfo(R.string.career_distance_category_world_matchplay, TournamentEvent.WORLD_MATCHPLAY, R.string.match_distance_note_two_clear_legs),
            TournamentCategoryInfo(R.string.career_distance_category_world_grand_prix, TournamentEvent.WORLD_GRAND_PRIX, R.string.match_distance_note_double_in_out_two_clear),
            TournamentCategoryInfo(R.string.career_distance_category_euro_championship_pc_finals, TournamentEvent.EUROPEAN_CHAMPIONSHIP),
            TournamentCategoryInfo(R.string.career_distance_category_grand_slam, TournamentEvent.GRAND_SLAM_OF_DARTS),
            TournamentCategoryInfo(R.string.career_distance_category_world_championship, TournamentEvent.WORLD_CHAMPIONSHIP, R.string.match_distance_note_two_clear_legs)
        )

        val highlightColor = ContextCompat.getColor(context, R.color.rot_hell)

        categories.forEach { category ->
            val categoryView = LayoutInflater.from(context).inflate(R.layout.item_distance_category, tableContainer, false)
            val tvCategory = categoryView.findViewById<TextView>(R.id.tvDistanceCategoryTitle)
            val tvCategoryNote = categoryView.findViewById<TextView>(R.id.tvDistanceCategoryNote)

            tvCategory.text = context.getString(category.titleResId)
            if (category.noteResId != null) {
                tvCategoryNote.text = context.getString(category.noteResId)
                tvCategoryNote.visibility = View.VISIBLE
            } else {
                tvCategoryNote.visibility = View.GONE
            }
            tableContainer.addView(categoryView)

            val roundSequence = category.event.getRoundSequence()
            roundSequence.forEach { round ->
                val rowView = LayoutInflater.from(context).inflate(R.layout.item_distance_row, tableContainer, false)
                val tvRoundName = rowView.findViewById<TextView>(R.id.tvDistanceRoundName)
                val tvOriginal = rowView.findViewById<TextView>(R.id.tvDistanceOriginal)
                val tvShortened = rowView.findViewById<TextView>(R.id.tvDistanceShortened)
                val tvCompact = rowView.findViewById<TextView>(R.id.tvDistanceCompact)
                val tvRapid = rowView.findViewById<TextView>(R.id.tvDistanceRapid)

                tvRoundName.text = TournamentUiHelper.getDisplayRoundName(round.name, context)

                val presets = listOf(
                    MatchDistancePreset.ORIGINAL to tvOriginal,
                    MatchDistancePreset.SHORTENED to tvShortened,
                    MatchDistancePreset.COMPACT to tvCompact,
                    MatchDistancePreset.RAPID to tvRapid
                )

                presets.forEach { (preset, textView) ->
                    val distance = category.event.getMatchDistance(round, preset)
                    val text = if (distance.format == MatchFormatType.LEGS) {
                        distance.bestOf.toString()
                    } else {
                        context.getString(R.string.match_distance_sets_compact_format, distance.bestOf, distance.legsPerSet)
                    }
                    textView.text = text

                    if (preset == selectedPreset) {
                        textView.setTypeface(null, Typeface.BOLD)
                        textView.setTextColor(highlightColor)
                    } else {
                        textView.setTypeface(null, Typeface.NORMAL)
                    }
                }

                tableContainer.addView(rowView)
            }
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.match_distance_info_title))
            .setView(dialogView)
            .setPositiveButton(context.getString(R.string.dialog_close), null)
            .create()

        dialog.setOnShowListener {
            DialogHelper.styleDialogButtons(dialog)
        }
        dialog.show()
        DialogHelper.configureDialogWindow(dialog)
    }
}
