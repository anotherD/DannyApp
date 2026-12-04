package com.danny.dannyapp.ui.navigation

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.view.Display

object ExternalDisplayHelper {

    private const val EXTRA_TARGET_DISPLAY_ID = "extra_target_display_id"

    private val routedDisplayIds = mutableSetOf<Int>()

    fun isDisplayRouted(displayId: Int): Boolean = synchronized(routedDisplayIds) {
        routedDisplayIds.contains(displayId)
    }

    fun markDisplayRouted(displayId: Int) {
        synchronized(routedDisplayIds) {
            routedDisplayIds.add(displayId)
        }
    }

    fun clearRoutedDisplay(displayId: Int) {
        synchronized(routedDisplayIds) {
            routedDisplayIds.remove(displayId)
        }
    }

    fun findExternalDisplay(context: Context): Display? {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return null

        val presentationDisplays = displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
        val activePresentationDisplay = presentationDisplays.firstOrNull { display ->
            display.displayId != Display.DEFAULT_DISPLAY &&
            (display.flags and Display.FLAG_PRIVATE) == 0 &&
            display.state == Display.STATE_ON
        }
        if (activePresentationDisplay != null) {
            return activePresentationDisplay
        }

        val allDisplays = displayManager.displays
        return allDisplays.firstOrNull { display ->
            display.displayId != Display.DEFAULT_DISPLAY &&
            (display.flags and Display.FLAG_PRIVATE) == 0 &&
            display.state == Display.STATE_ON
        }
    }

    fun isOnExternalDisplay(activity: Activity): Boolean {
        val displayId = activity.display?.displayId ?: Display.DEFAULT_DISPLAY
        return displayId != Display.DEFAULT_DISPLAY
    }

    fun moveActivityToDisplay(activity: Activity, targetDisplayId: Int) {
        if (activity.isFinishing || activity.isDestroyed) return

        val currentDisplayId = activity.display?.displayId ?: Display.DEFAULT_DISPLAY
        if (currentDisplayId == targetDisplayId) return

        val intent = Intent(activity.intent).apply {
            setClass(activity, activity::class.java)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            putExtra(EXTRA_TARGET_DISPLAY_ID, targetDisplayId)
        }

        val options = ActivityOptions.makeBasic().apply {
            launchDisplayId = targetDisplayId
        }

        activity.startActivity(intent, options.toBundle())
        activity.finish()
    }
}

