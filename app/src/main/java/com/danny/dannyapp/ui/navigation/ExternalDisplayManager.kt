package com.danny.dannyapp.ui.navigation

import android.app.Application
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Display
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight thread-safe manager for detecting active external displays.
 */
object ExternalDisplayManager : DisplayManager.DisplayListener {

    private var applicationContext: Context? = null

    private val _isExternalDisplayActive = MutableStateFlow(false)
    val isExternalDisplayActive: StateFlow<Boolean> = _isExternalDisplayActive.asStateFlow()

    /**
     * Initializes the manager with Application context and registers display listeners.
     */
    fun init(application: Application) {
        applicationContext = application.applicationContext

        val displayManager = application.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        displayManager?.registerDisplayListener(this, Handler(Looper.getMainLooper()))

        updateExternalDisplayState()
    }

    /**
     * Finds an active connected external display.
     * Checks displayId != DEFAULT_DISPLAY and state != STATE_OFF.
     */
    fun findExternalDisplay(context: Context): Display? {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return null
        return displayManager.displays.firstOrNull { display ->
            display.displayId != Display.DEFAULT_DISPLAY && display.state != Display.STATE_OFF
        }
    }

    /**
     * Returns true if an external display is connected and active.
     */
    fun isExternalDisplayConnected(context: Context): Boolean {
        return findExternalDisplay(context) != null
    }

    override fun onDisplayAdded(displayId: Int) {
        updateExternalDisplayState()
    }

    override fun onDisplayChanged(displayId: Int) {
        updateExternalDisplayState()
    }

    override fun onDisplayRemoved(displayId: Int) {
        updateExternalDisplayState()
    }

    private fun updateExternalDisplayState() {
        val context = applicationContext ?: return
        _isExternalDisplayActive.value = isExternalDisplayConnected(context)
    }
}
