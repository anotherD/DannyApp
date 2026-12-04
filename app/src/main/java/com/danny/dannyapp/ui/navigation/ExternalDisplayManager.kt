package com.danny.dannyapp.ui.navigation

import android.app.Activity
import android.app.ActivityOptions
import android.app.Application
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import com.danny.dannyapp.ui.CrashActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference
import java.util.Collections

/**
 * Diagnostic state model representing the current display hierarchy and event status.
 */
data class DisplayDiagnosticState(
    val activeActivityDisplayId: Int = Display.DEFAULT_DISPLAY,
    val activeDisplaySize: String = "0x0",
    val externalDisplayId: Int? = null,
    val externalDisplayInfo: String = "None",
    val lastEventLog: String = "Initialized"
)

/**
 * Central thread-safe single source of truth for external display detection, routing,
 * lifecycle management, and real-time diagnostic reporting.
 */
object ExternalDisplayManager : DisplayManager.DisplayListener {

    private val routedDisplayIds = Collections.synchronizedSet(mutableSetOf<Int>())
    private var activeResumedActivity: WeakReference<Activity>? = null
    private var applicationContext: Context? = null

    private val _diagnosticState = MutableStateFlow(DisplayDiagnosticState())
    val diagnosticState: StateFlow<DisplayDiagnosticState> = _diagnosticState.asStateFlow()

    /**
     * Initializes the manager with Application context, registering lifecycle callbacks and display listeners.
     */
    fun init(application: Application) {
        applicationContext = application.applicationContext

        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                if (activity is CrashActivity) return
                activeResumedActivity = WeakReference(activity)
                updateDiagnosticState()
                checkAndRouteActivity(activity)
            }

            override fun onActivityPaused(activity: Activity) {
                if (activeResumedActivity?.get() === activity) {
                    activeResumedActivity = null
                }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })

        val displayManager = application.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        displayManager?.registerDisplayListener(this, Handler(Looper.getMainLooper()))

        updateDiagnosticState("Initialized")
    }

    fun isDisplayRouted(displayId: Int): Boolean = routedDisplayIds.contains(displayId)

    fun markDisplayRouted(displayId: Int) {
        routedDisplayIds.add(displayId)
    }

    fun clearRoutedDisplay(displayId: Int) {
        routedDisplayIds.remove(displayId)
    }

    /**
     * Finds active connected external display.
     * Prefers Presentation displays, falls back to all displays.
     */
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

    /**
     * Returns true if the activity is running on an external display.
     */
    fun isOnExternalDisplay(activity: Activity): Boolean {
        val displayId = activity.display?.displayId ?: Display.DEFAULT_DISPLAY
        return displayId != Display.DEFAULT_DISPLAY
    }

    /**
     * Relaunches the activity on the target display without using intent routing hacks.
     */
    fun moveActivityToDisplay(activity: Activity, targetDisplayId: Int) {
        if (activity.isFinishing || activity.isDestroyed) return

        val currentDisplayId = activity.display?.displayId ?: Display.DEFAULT_DISPLAY
        if (currentDisplayId == targetDisplayId) return

        val intent = Intent(activity, activity::class.java).apply {
            var flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (currentDisplayId != targetDisplayId) {
                flags = flags or Intent.FLAG_ACTIVITY_NEW_TASK
            }
            addFlags(flags)
            activity.intent?.extras?.let { extras ->
                putExtras(extras)
            }
        }

        val options = ActivityOptions.makeBasic().apply {
            launchDisplayId = targetDisplayId
        }

        activity.startActivity(intent, options.toBundle())
        activity.finish()
    }

    /**
     * Builds activity launch options maintaining launchDisplayId if running on an external display.
     */
    fun buildActivityOptionsForCurrentDisplay(activity: Activity, baseOptions: Bundle? = null): Bundle? {
        val currentDisplayId = activity.display?.displayId ?: Display.DEFAULT_DISPLAY
        if (currentDisplayId == Display.DEFAULT_DISPLAY) {
            return baseOptions
        }
        val hasLaunchDisplayId = baseOptions != null && baseOptions.containsKey("android.activity.launchDisplayId")
        if (hasLaunchDisplayId) {
            return baseOptions
        }
        val displayOptions = ActivityOptions.makeBasic().apply {
            launchDisplayId = currentDisplayId
        }.toBundle()

        return if (baseOptions != null) {
            Bundle(baseOptions).apply { putAll(displayOptions) }
        } else {
            displayOptions
        }
    }

    override fun onDisplayAdded(displayId: Int) {
        updateDiagnosticState("Display Added #$displayId")
        handleDisplayAddedOrChanged()
    }

    override fun onDisplayChanged(displayId: Int) {
        updateDiagnosticState("Display Changed #$displayId")
        handleDisplayAddedOrChanged()
    }

    override fun onDisplayRemoved(displayId: Int) {
        clearRoutedDisplay(displayId)
        updateDiagnosticState("Display Removed #$displayId")

        val activity = activeResumedActivity?.get() ?: return
        if (activity.isFinishing || activity.isDestroyed) return
        val currentDisplayId = activity.display?.displayId ?: Display.DEFAULT_DISPLAY
        if (currentDisplayId == displayId) {
            moveActivityToDisplay(activity, Display.DEFAULT_DISPLAY)
        }
    }

    private fun handleDisplayAddedOrChanged() {
        val context = applicationContext ?: return
        val externalDisplay = findExternalDisplay(context) ?: return
        if (!isDisplayRouted(externalDisplay.displayId)) {
            markDisplayRouted(externalDisplay.displayId)
            val activity = activeResumedActivity?.get() ?: return
            if (activity.isFinishing || activity.isDestroyed) return
            if (!isOnExternalDisplay(activity)) {
                moveActivityToDisplay(activity, externalDisplay.displayId)
            }
        }
    }

    private fun checkAndRouteActivity(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        val externalDisplay = findExternalDisplay(activity) ?: return
        if (!isDisplayRouted(externalDisplay.displayId) && !isOnExternalDisplay(activity)) {
            markDisplayRouted(externalDisplay.displayId)
            moveActivityToDisplay(activity, externalDisplay.displayId)
        }
    }

    private fun getDisplaySizeString(display: Display?): String {
        if (display == null) return "0x0"
        val mode = display.mode
        return if (mode != null && mode.physicalWidth > 0 && mode.physicalHeight > 0) {
            "${mode.physicalWidth}x${mode.physicalHeight}"
        } else {
            @Suppress("DEPRECATION")
            "${display.width}x${display.height}"
        }
    }

    fun updateDiagnosticState(lastEventLogOverride: String? = null) {
        val activity = activeResumedActivity?.get()
        val context = activity ?: applicationContext

        val activeDisplay = activity?.display
        val activeDisplayId = activeDisplay?.displayId ?: Display.DEFAULT_DISPLAY
        val activeSize = getDisplaySizeString(activeDisplay)

        val extDisplay = context?.let { findExternalDisplay(it) }
        val extDisplayId = extDisplay?.displayId
        val extInfo = if (extDisplay != null) {
            "${extDisplay.name} (#${extDisplay.displayId}, ${getDisplaySizeString(extDisplay)})"
        } else {
            "None"
        }

        val lastEvent = lastEventLogOverride ?: _diagnosticState.value.lastEventLog

        _diagnosticState.value = DisplayDiagnosticState(
            activeActivityDisplayId = activeDisplayId,
            activeDisplaySize = activeSize,
            externalDisplayId = extDisplayId,
            externalDisplayInfo = extInfo,
            lastEventLog = lastEvent
        )
    }
}
