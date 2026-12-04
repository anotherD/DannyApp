package com.danny.dannyapp.ui.navigation

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.view.Display

object ExternalDisplayHelper {

    private const val EXTRA_TARGET_DISPLAY_ID = "extra_target_display_id"
    private const val MOVE_DEBOUNCE_MS = 600L

    private var lastMoveTimestampMs = 0L
    private var lastTargetDisplayId = Display.INVALID_DISPLAY

    fun findExternalDisplay(context: Context): Display? {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return null

        val presentationDisplays = displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
        val activePresentationDisplay = presentationDisplays.firstOrNull {
            it.displayId != Display.DEFAULT_DISPLAY && it.state != Display.STATE_OFF
        }
        if (activePresentationDisplay != null) {
            return activePresentationDisplay
        }

        val allDisplays = displayManager.displays
        val activeDisplay = allDisplays.firstOrNull {
            it.displayId != Display.DEFAULT_DISPLAY && it.state != Display.STATE_OFF
        }
        if (activeDisplay != null) {
            return activeDisplay
        }

        return presentationDisplays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
            ?: allDisplays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
    }

    fun isOnExternalDisplay(activity: Activity): Boolean {
        val displayId = activity.display?.displayId ?: Display.DEFAULT_DISPLAY
        return displayId != Display.DEFAULT_DISPLAY
    }

    fun moveActivityToDisplay(activity: Activity, targetDisplayId: Int) {
        if (activity.isFinishing || activity.isDestroyed) return

        val currentDisplayId = activity.display?.displayId ?: Display.DEFAULT_DISPLAY
        if (currentDisplayId == targetDisplayId) return

        val now = SystemClock.elapsedRealtime()
        if (targetDisplayId == lastTargetDisplayId && (now - lastMoveTimestampMs) < MOVE_DEBOUNCE_MS) {
            return
        }
        lastMoveTimestampMs = now
        lastTargetDisplayId = targetDisplayId

        val intent = Intent(activity.intent).apply {
            setClass(activity, activity::class.java)
            action = null
            categories?.toList()?.forEach { removeCategory(it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_TARGET_DISPLAY_ID, targetDisplayId)
        }

        val options = ActivityOptions.makeBasic().apply {
            launchDisplayId = targetDisplayId
        }

        activity.startActivity(intent, options.toBundle())
        activity.finish()
    }
}
