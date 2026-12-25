package com.walkon.app

import android.app.Application
import android.content.Intent
import android.os.Process
import android.util.Log
import com.walkon.app.domain.config.TournamentConfigLoader
import com.walkon.app.domain.match.CheckoutTableLoader
import com.walkon.app.ui.CrashActivity
import kotlin.system.exitProcess

typealias WalkOnApplication = WalkOnApp

/**
 * Custom Application class responsible for global initialization, uncaught exception handling,
 * and centralized external display routing.
 */
class WalkOnApp : Application() {

    @Volatile
    private var isHandlingCrash = false

    /**
     * Central application dependency container.
     */
    val appContainer: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        setupUncaughtExceptionHandler()
        TournamentConfigLoader.loadFromAssets(this)
        CheckoutTableLoader.ensureLoaded(this)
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

                val crashIntent = Intent(this@WalkOnApp, CrashActivity::class.java).apply {
                    putExtra(CrashActivity.EXTRA_ERROR_MESSAGE, readableErrorMessage)
                    putExtra(CrashActivity.EXTRA_STACKTRACE, completeStacktrace)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(crashIntent)

                Process.killProcess(Process.myPid())
                exitProcess(10)
            } catch (handlerException: Exception) {
                Log.e("WalkOnApp", "Error in UncaughtExceptionHandler", handlerException)
                defaultHandler?.uncaughtException(targetThread, throwable)
            }
        }
    }
}
