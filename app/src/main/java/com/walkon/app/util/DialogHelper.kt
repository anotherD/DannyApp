package com.walkon.app.util

import android.content.Context
import android.graphics.drawable.InsetDrawable
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.shape.MaterialShapeDrawable
import com.walkon.app.R
import com.walkon.app.ui.CardStyleHelper
import com.walkon.app.ui.UIHelper

/**
 * Utility object for consistent styling, sizing, and building of Material alert dialogs.
 */
object DialogHelper {

    /**
     * Binds title text and close button onClick handler to a custom dialog header layout.
     */
    fun bindDialogCloseHeader(
        headerView: View,
        title: CharSequence,
        dialog: AlertDialog,
        showCloseButton: Boolean = true
    ) {
        headerView.findViewById<TextView>(R.id.tvDialogHeaderTitle)?.text = title
        val btnClose = headerView.findViewById<View>(R.id.btnDialogClose)
        if (btnClose != null) {
            if (showCloseButton) {
                btnClose.visibility = View.VISIBLE
                btnClose.setOnClickListener { dialog.dismiss() }
            } else {
                btnClose.visibility = View.GONE
            }
        }
    }

    /**
     * Inflates and sets the custom close header layout on a [MaterialAlertDialogBuilder].
     */
    fun applyCustomTitleWithClose(
        context: Context,
        builder: MaterialAlertDialogBuilder,
        title: CharSequence
    ): View {
        val headerView = LayoutInflater.from(context).inflate(R.layout.include_dialog_header_close, null)
        headerView.findViewById<TextView>(R.id.tvDialogHeaderTitle)?.text = title
        builder.setCustomTitle(headerView)
        return headerView
    }

    /**
     * Styles dialog positive, negative, and neutral buttons according to central app styles and colors.
     *
     * @param dialog The target [AlertDialog].
     * @param isDestructive Whether the positive button represents a destructive action.
     */
    fun styleDialogButtons(dialog: AlertDialog, isDestructive: Boolean = false) {
        val context = dialog.context
        val buttonTextSize = context.resources.getDimensionPixelSize(R.dimen.dialog_button_text_size).toFloat()

        val positiveColor = ContextCompat.getColor(
            context,
            if (isDestructive) R.color.dialog_btn_text_destructive else R.color.dialog_btn_text_positive,
        )
        val negativeColor = ContextCompat.getColor(context, R.color.dialog_btn_text_negative)

        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.let { button: Button ->
            button.setTextColor(positiveColor)
            button.setTextSize(TypedValue.COMPLEX_UNIT_PX, buttonTextSize)
        }

        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.let { button: Button ->
            button.setTextColor(negativeColor)
            button.setTextSize(TypedValue.COMPLEX_UNIT_PX, buttonTextSize)
        }

        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.let { button: Button ->
            button.setTextColor(negativeColor)
            button.setTextSize(TypedValue.COMPLEX_UNIT_PX, buttonTextSize)
        }
    }

    /**
     * Configures dialog window width constraints based on available screen width and maxDialogWidth.
     *
     * @param dialog The target [AlertDialog].
     */
    fun configureDialogWindow(dialog: AlertDialog) {
        val window = dialog.window ?: return
        val resources = dialog.context.resources

//        val dialogMarginV = resources.getDimensionPixelSize(R.dimen.dialog_margin_v)
//        val maxDialogHeight = resources.displayMetrics.heightPixels - 2 * dialogMarginV

        val maxDialogWidth = resources.getDimensionPixelSize(R.dimen.dialog_max_width)
        val dialogMarginH = resources.getDimensionPixelSize(R.dimen.dialog_margin_h)
        val availableWidth = resources.displayMetrics.widthPixels - 2 * dialogMarginH
        val dialogWidth = minOf(availableWidth, maxDialogWidth)
        window.setLayout(dialogWidth, WindowManager.LayoutParams.WRAP_CONTENT)

        // Horizontale Insets entfernen, vertikale Insets beibehalten
        val currentBg = window.decorView.background
        if (currentBg is InsetDrawable) {
            val shapeDrawable = currentBg.drawable as? MaterialShapeDrawable
            if (shapeDrawable != null) {
                val currentInsets = currentBg.opticalInsets
                window.setBackgroundDrawable(
                    InsetDrawable(shapeDrawable, 0, currentInsets.top, 0, currentInsets.bottom)
                )
            }
        }

        val decorView = window.decorView
        UIHelper.applyVerticalEdgeFadeToHierarchy(decorView, R.color.dialog_bg)
        CardStyleHelper.applyBevelCardBordersToHierarchy(decorView)

        val globalLayoutListener = object : ViewTreeObserver.OnGlobalLayoutListener {
            override fun onGlobalLayout() {
                UIHelper.applyVerticalEdgeFadeToHierarchy(decorView, R.color.dialog_bg)
                CardStyleHelper.applyBevelCardBordersToHierarchy(decorView)
            }
        }
        decorView.viewTreeObserver.addOnGlobalLayoutListener(globalLayoutListener)
        decorView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                v.removeOnAttachStateChangeListener(this)
                val vto = v.viewTreeObserver
                if (vto.isAlive) {
                    vto.removeOnGlobalLayoutListener(globalLayoutListener)
                }
            }
        })
    }

    /**
     * Builds, styles, and displays a standard MaterialAlertDialog.
     *
     * @param context Host context.
     * @param title Dialog title text.
     * @param message Dialog body message text.
     * @param positiveButtonText Label for the positive action button.
     * @param negativeButtonText Optional label for the negative action button.
     * @param isDestructive Whether the action is destructive (e.g. deletion).
     * @param onPositiveClick Optional callback invoked upon positive button click.
     */
    fun showMessageDialog(
        context: Context,
        title: String,
        message: String,
        positiveButtonText: String,
        negativeButtonText: String? = null,
        isDestructive: Boolean = false,
        onPositiveClick: (() -> Unit)? = null
    ) {
        val themeResId = if (isDestructive) {
            R.style.ThemeOverlay_WalkOn_MaterialAlertDialog_Destructive
        } else {
            R.style.ThemeOverlay_WalkOn_MaterialAlertDialog
        }

        val isPureInfo = negativeButtonText == null && onPositiveClick == null

        val builder = MaterialAlertDialogBuilder(context, themeResId)
            .setMessage(message)

        val headerView = if (isPureInfo) {
            applyCustomTitleWithClose(context, builder, title)
        } else {
            builder.setTitle(title)
            builder.setPositiveButton(positiveButtonText) { _, _ ->
                onPositiveClick?.invoke()
            }
            if (negativeButtonText != null) {
                builder.setNegativeButton(negativeButtonText, null)
            }
            null
        }

        val dialog = builder.create()
        if (isPureInfo && headerView != null) {
            bindDialogCloseHeader(headerView, title, dialog)
        }

        dialog.show()

        dialog.findViewById<TextView>(android.R.id.message)?.setLineSpacing(0f, 1.2f)
        styleDialogButtons(dialog, isDestructive)
        configureDialogWindow(dialog)
    }
}
