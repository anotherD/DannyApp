package com.walkon.app.ui.career

import android.content.Context
import android.graphics.Typeface
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.walkon.app.R
import com.walkon.app.domain.enums.CareerLevel
import com.walkon.app.ui.UIHelper
import com.walkon.app.util.DialogHelper

/**
 * Dialog displaying an overview of all career levels (1–25) and their corresponding
 * reference 3-dart averages for Skill 5 players.
 */
object CareerLevelInfoDialog {

    /**
     * Displays the career level information dialog with the specified [selectedLevel] highlighted.
     */
    fun show(context: Context, selectedLevel: Int = CareerLevel.MIN_VALUE) {
        val inflater = LayoutInflater.from(context)
        val dialogView = inflater.inflate(R.layout.dialog_level_info, null)
        val scrollView = dialogView.findViewById<ScrollView>(R.id.scrollLevelTable)
        val tableContainer = dialogView.findViewById<LinearLayout>(R.id.layoutLevelTableContainer)

        UIHelper.attachVerticalEdgeFade(scrollView, R.color.anthrazit_container_hoch)

        val highlightColor = ContextCompat.getColor(context, R.color.rot_hell)

        CareerLevel.entries.forEach { careerLevel ->
            val rowView = inflater.inflate(R.layout.item_level_info_row, tableContainer, false)
            val tvLevelLabel = rowView.findViewById<TextView>(R.id.tvLevelRowLabel)
            val tvLevelAvg = rowView.findViewById<TextView>(R.id.tvLevelRowAvg)

            tvLevelLabel.text = context.getString(R.string.career_level_format, careerLevel.value)
            tvLevelAvg.text = context.getString(R.string.career_level_info_avg_format, careerLevel.referenceAverage)

            if (careerLevel.value == selectedLevel) {
                tvLevelLabel.setTypeface(null, Typeface.BOLD)
                tvLevelLabel.setTextColor(highlightColor)
                tvLevelAvg.setTypeface(null, Typeface.BOLD)
                tvLevelAvg.setTextColor(highlightColor)
            } else {
                tvLevelLabel.setTypeface(null, Typeface.NORMAL)
                tvLevelAvg.setTypeface(null, Typeface.NORMAL)
            }

            tableContainer.addView(rowView)
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.career_level_info_title))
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
