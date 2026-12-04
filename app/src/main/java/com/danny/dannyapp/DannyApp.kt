package com.danny.dannyapp

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import android.view.Display
import com.danny.dannyapp.domain.config.TournamentConfigLoader
import com.danny.dannyapp.ui.CrashActivity
import com.danny.dannyapp.ui.navigation.ExternalDisplayHelper
import java.lang.ref.WeakReference
import kotlin.system.exitProcess

/**
 * Custom Application class responsible for global initialization, uncaught exception handling,
 * and centralized external display routing.
 */
class DannyApp : Application() {

    @Volatile
    private var isHandlingCrash = false

    private var activeResumedActivity: WeakReference<Activity>? = null

    private val globalDisplayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {
            handleDisplayAddedOrChanged()
        }

        override fun onDisplayChanged(displayId: Int) {
            handleDisplayAddedOrChanged()
        }

        override fun onDisplayRemoved(displayId: Int) {
            ExternalDisplayHelper.clearRoutedDisplay(displayId)
            val activity = activeResumedActivity?.get() ?: return
            if (activity.isFinishing || activity.isDestroyed) return
            if (activity.display?.displayId == displayId || ExternalDisplayHelper.isOnExternalDisplay(activity)) {
                ExternalDisplayHelper.moveActivityToDisplay(activity, Display.DEFAULT_DISPLAY)
            }
        }

        private fun handleDisplayAddedOrChanged() {
            if (appContainer.settingsManager.debugMode) return
            val externalDisplay = ExternalDisplayHelper.findExternalDisplay(this@DannyApp) ?: return
            if (!ExternalDisplayHelper.isDisplayRouted(externalDisplay.displayId)) {
                ExternalDisplayHelper.markDisplayRouted(externalDisplay.displayId)
                val activity = activeResumedActivity?.get() ?: return
                if (activity.isFinishing || activity.isDestroyed) return
                if (!ExternalDisplayHelper.isOnExternalDisplay(activity)) {
                    ExternalDisplayHelper.moveActivityToDisplay(activity, externalDisplay.displayId)
                }
            }
        }
    }

    /**
     * Central application dependency container.
     */
    val appContainer: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        setupUncaughtExceptionHandler()
        val isCrashProcess = Application.getProcessName().endsWith(":crash")
        if (!isCrashProcess) {
            TournamentConfigLoader.loadFromAssets(this)
            setupGlobalDisplayWatcher()
        }
    }

    private fun setupGlobalDisplayWatcher() {
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                if (activity is CrashActivity) return
                activeResumedActivity = WeakReference(activity)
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

        val displayManager = getSystemService(DISPLAY_SERVICE) as? DisplayManager
        displayManager?.registerDisplayListener(globalDisplayListener, Handler(Looper.getMainLooper()))
    }

    /**
     * Sets up a global default uncaught exception handler to prevent silent crashes and present
     * a user-friendly crash screen.
     */
    private fun setupUncaughtExceptionHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { targetThread, throwable ->
            if (isHandlingCrash) {
                defaultHandler?.uncaughtException(targetThread, throwable)
                return@setDefaultUncaughtExceptionHandler
            }
            isHandlingCrash = true

            try {
                val readableErrorMessage = throwable.cause?.message
                    ?: throwable.message
                    ?: throwable::class.java.simpleName
                val completeStacktrace = Log.getStackTraceString(throwable)

                // TODO: FirebaseCrashlytics.getInstance().recordException(throwable)

                val crashIntent = Intent(this@DannyApp, CrashActivity::class.java).apply {
                    putExtra(CrashActivity.EXTRA_ERROR_MESSAGE, readableErrorMessage)
                    putExtra(CrashActivity.EXTRA_STACKTRACE, completeStacktrace)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(crashIntent)

                Process.killProcess(Process.myPid())
                exitProcess(10)
            } catch (handlerException: Exception) {
                Log.e("DannyApp", "Error in UncaughtExceptionHandler", handlerException)
                defaultHandler?.uncaughtException(targetThread, throwable)
            }
        }
    }
}
