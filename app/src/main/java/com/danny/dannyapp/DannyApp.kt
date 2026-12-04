package com.danny.dannyapp

import android.app.Application
import android.content.Intent
import android.util.Log
import com.danny.dannyapp.domain.config.TournamentConfigLoader
import com.danny.dannyapp.ui.CrashActivity
import com.danny.dannyapp.ui.navigation.ExternalDisplayManager
import kotlin.system.exitProcess

/**
 * Custom Application class responsible for global initialization, uncaught exception handling,
 * and centralized external display routing via [ExternalDisplayManager].
 */
class DannyApp : Application() {

    @Volatile
    private var isHandlingCrash = false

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
        ExternalDisplayManager.init(this)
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

                android.os.Process.killProcess(android.os.Process.myPid())
                exitProcess(10)
            } catch (handlerException: Exception) {
                Log.e("DannyApp", "Error in UncaughtExceptionHandler", handlerException)
                defaultHandler?.uncaughtException(targetThread, throwable)
            }
        }
    }
}
