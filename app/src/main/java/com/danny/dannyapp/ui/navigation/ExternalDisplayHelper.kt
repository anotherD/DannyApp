package com.danny.dannyapp.ui.navigation

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.view.Display
import java.lang.ref.WeakReference

object ExternalDisplayHelper {

    private const val EXTRA_TARGET_DISPLAY_ID = "extra_target_display_id"

    private var activeExternalActivity: WeakReference<Activity>? = null

    fun registerExternalActivity(activity: Activity) {
        if (isOnExternalDisplay(activity)) {
            activeExternalActivity = WeakReference(activity)
        }
    }

    fun unregisterExternalActivity(activity: Activity) {
        if (activeExternalActivity?.get() === activity) {
            activeExternalActivity = null
        }
    }

    fun hasActiveExternalActivity(): Boolean {
        val ext = activeExternalActivity?.get() ?: return false
        return !ext.isFinishing && !ext.isDestroyed && isOnExternalDisplay(ext)
    }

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
        val currentDisplayId = activity.display?.displayId ?: Display.DEFAULT_DISPLAY
        if (currentDisplayId == targetDisplayId) {
            return
        }

        val intent = Intent(activity.intent).apply {
            setClass(activity, activity::class.java)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            putExtra(EXTRA_TARGET_DISPLAY_ID, targetDisplayId)
        }

        val options = ActivityOptions.makeBasic().apply {
            launchDisplayId = targetDisplayId
        }

        activity.startActivity(intent, options.toBundle())

        if (targetDisplayId != Display.DEFAULT_DISPLAY) {
            if (activity.isTaskRoot) {
                activity.finishAndRemoveTask()
            } else {
                activity.finish()
            }
        } else {
            activity.finish()
        }
    }
}
