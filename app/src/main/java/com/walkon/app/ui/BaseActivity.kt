package com.walkon.app.ui

import android.app.ActivityOptions
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.snackbar.Snackbar
import com.walkon.app.AppContainer
import com.walkon.app.R
import com.walkon.app.WalkOnApp
import com.walkon.app.data.ScoliaConnectionState
import com.walkon.app.ui.navigation.AppScreen
import com.walkon.app.ui.navigation.ExternalDisplayHelper
import com.walkon.app.ui.settings.SettingsActivity
import com.walkon.app.util.DialogHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class ScoliaStatusUpdate(
    val status: ScoliaConnectionState,
    val browserActive: Boolean,
    val boardName: String?,
    val stepResId: Int?,
)

abstract class BaseActivity : AppCompatActivity() {

    protected open val allowExternalDisplayRouting: Boolean = true

    protected var toolbar: MaterialToolbar? = null

    protected var currentScreen: AppScreen? = null

    private val grayscaleColorFilter by lazy {
        ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
    }

    private var displayManager: DisplayManager? = null
    private var isMovingDisplay = false
    private var activeScoliaStatusDialog: AlertDialog? = null
    private var activeScoliaWarningMessageResId: Int? = null

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {
            checkAndMoveToExternalDisplay()
        }

        override fun onDisplayRemoved(displayId: Int) {
            val currentDisplayId = this@BaseActivity.display?.displayId ?: Display.DEFAULT_DISPLAY
            if (displayId == currentDisplayId || ExternalDisplayHelper.isOnExternalDisplay(this@BaseActivity)) {
                if (!isMovingDisplay) {
                    isMovingDisplay = true
                    ExternalDisplayHelper.moveActivityToDisplay(this@BaseActivity, Display.DEFAULT_DISPLAY)
                }
            }
        }

        override fun onDisplayChanged(displayId: Int) {
            checkAndMoveToExternalDisplay()
        }

        private fun checkAndMoveToExternalDisplay() {
            if (isMovingDisplay || !allowExternalDisplayRouting) return
            if (!ExternalDisplayHelper.isOnExternalDisplay(this@BaseActivity)) {
                val externalDisplay = ExternalDisplayHelper.findExternalDisplay(this@BaseActivity)
                if (externalDisplay != null) {
                    isMovingDisplay = true
                    ExternalDisplayHelper.moveActivityToDisplay(this@BaseActivity, externalDisplay.displayId)
                }
            }
        }
    }

    protected open fun buildUpNavigationExtras(parentScreen: AppScreen, intent: Intent) {}

    protected fun setupNavigationToolbar(
        screen: AppScreen,
        titleOverride: String? = null,
        dynamicBreadcrumbLabels: Map<AppScreen, String> = emptyMap(),
        rootViewId: Int = android.R.id.content
    ) {
        currentScreen = screen
        val title = titleOverride ?: getString(screen.titleResId)
        val subtitle = screen.buildBreadcrumb(this, dynamicBreadcrumbLabels)
        val showBack = (screen != AppScreen.HOME)
        val menuResId = if (screen.showSettingsMenu) R.menu.menu_main else 0
        setupToolbar(
            titleText = title,
            subtitleText = subtitle,
            showBack = showBack,
            rootViewId = rootViewId,
            menuResId = menuResId
        )
    }

    protected fun setupCareerNavigationToolbar(
        screen: AppScreen,
        careerName: String,
        seasonNumber: Int? = null,
        titleOverride: String? = null,
        rootViewId: Int = android.R.id.content
    ) {
        val overviewLabel = when {
            careerName.isNotBlank() && seasonNumber != null ->
                getString(R.string.career_season_label_format, careerName, seasonNumber)
            careerName.isNotBlank() -> careerName
            else -> getString(R.string.career)
        }
        setupNavigationToolbar(
            screen = screen,
            titleOverride = titleOverride,
            dynamicBreadcrumbLabels = mapOf(AppScreen.CAREER_OVERVIEW to overviewLabel),
            rootViewId = rootViewId
        )
    }

    /**
     * Central application dependency container.
     */
    protected val appContainer: AppContainer get() = (applicationContext as WalkOnApp).appContainer

    /**
     * Central settings manager instance provided by [appContainer].
     */
    protected val settingsManager by lazy { appContainer.settingsManager }

    protected var debugMode: Boolean
        get() = settingsManager.debugMode
        set(value) {
            settingsManager.debugMode = value
        }

    protected var autoSimulateCpu: Boolean
        get() = settingsManager.autoSimulateCpu
        set(value) {
            settingsManager.autoSimulateCpu = value
        }

    protected var autoAdvanceRound: Boolean
        get() = settingsManager.autoAdvanceRound
        set(value) {
            settingsManager.autoAdvanceRound = value
        }

    private val globalLayoutListener = ViewTreeObserver.OnGlobalLayoutListener {
        val contentView = findViewById<View>(android.R.id.content) ?: return@OnGlobalLayoutListener
        UIHelper.applyVerticalEdgeFadeToHierarchy(contentView)
    }

    private val scrollChangedListener = ViewTreeObserver.OnScrollChangedListener {
        val contentView = findViewById<View>(android.R.id.content) ?: return@OnScrollChangedListener
        UIHelper.applyVerticalEdgeFadeToHierarchy(contentView)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        supportFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(
                    fm: FragmentManager,
                    f: Fragment,
                    v: View,
                    savedInstanceState: Bundle?
                ) {
                    UIHelper.applyVerticalEdgeFadeToHierarchy(v)
                }
            },
            true
        )
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val externalDisplay = ExternalDisplayHelper.findExternalDisplay(this)
        if (allowExternalDisplayRouting && externalDisplay != null && !ExternalDisplayHelper.isOnExternalDisplay(this)) {
            if (ExternalDisplayHelper.hasActiveExternalActivity()) {
                finish()
                return
            }
            isMovingDisplay = true
            ExternalDisplayHelper.moveActivityToDisplay(this, externalDisplay.displayId)
            return
        }

        if (ExternalDisplayHelper.isOnExternalDisplay(this)) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED
        }

        updateSystemBarsForDisplay()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    appContainer.errorEvents.collect { message ->
                        showMessage(message, isError = true, duration = Snackbar.LENGTH_INDEFINITE)
                        appContainer.consumeErrorEvent()
                    }
                }
                launch {
                    appContainer.scoliaRepository.connectionState.collect { state ->
                        updateScoliaStatusIcon(state)
                    }
                }
                launch {
                    appContainer.scoliaRepository.autoStartWarningResIds.collect { messageResId ->
                        val openDialog = activeScoliaStatusDialog
                        if (openDialog?.isShowing == true) {
                            activeScoliaWarningMessageResId = messageResId
                            openDialog.findViewById<TextView>(R.id.tvScoliaStatusDescription)?.text =
                                getString(messageResId)
                        } else {
                            showScoliaStatusDialog(
                                warningTitleResId = R.string.scolia_warning_title,
                                warningMessageResId = messageResId
                            )
                        }
                    }
                }
            }
        }

        // Zentraler vertikaler Edge-Fade fuer alle ScrollViews/RecyclerViews im gesamten Hierarchy.
        val vto = window.decorView.viewTreeObserver
        vto.addOnGlobalLayoutListener(globalLayoutListener)
        vto.addOnScrollChangedListener(scrollChangedListener)
    }

    override fun onStart() {
        super.onStart()
        if (displayManager == null) {
            displayManager = getSystemService(DISPLAY_SERVICE) as? DisplayManager
        }
        displayManager?.registerDisplayListener(displayListener, null)
    }

    override fun onResume() {
        super.onResume()
        isMovingDisplay = false
        ExternalDisplayHelper.registerExternalActivity(this)
        updateSystemBarsForDisplay()
    }

    override fun onStop() {
        displayManager?.unregisterDisplayListener(displayListener)
        super.onStop()
    }

    override fun startActivity(intent: Intent?, options: Bundle?) {
        var finalOptions = options
        val ext = ExternalDisplayHelper.findExternalDisplay(this)
        if (ext != null) {
            val hasLaunchDisplayId = options != null && options.containsKey("android.activity.launchDisplayId")
            if (!hasLaunchDisplayId) {
                val displayOptions = ActivityOptions.makeBasic().apply {
                    launchDisplayId = ext.displayId
                }.toBundle()
                finalOptions = if (options != null) {
                    Bundle(options).apply { putAll(displayOptions) }
                } else {
                    displayOptions
                }
            }
        }
        super.startActivity(intent, finalOptions)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            updateSystemBarsForDisplay()
        }
    }

    private fun updateSystemBarsForDisplay() {
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        if (ExternalDisplayHelper.isOnExternalDisplay(this)) {
            windowInsetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            windowInsetsController.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onDestroy() {
        ExternalDisplayHelper.unregisterExternalActivity(this)
        val vto = window.decorView.viewTreeObserver
        if (vto.isAlive) {
            vto.removeOnGlobalLayoutListener(globalLayoutListener)
            vto.removeOnScrollChangedListener(scrollChangedListener)
        }
        super.onDestroy()
    }

    protected fun showMessage(
        message: String,
        isError: Boolean = false,
        duration: Int = Snackbar.LENGTH_SHORT,
    ) {
        UIHelper.showSnackbar(findViewById(android.R.id.content), message, isError, duration)
    }

    protected fun showMessage(
        @StringRes messageResId: Int,
        isError: Boolean = false,
        duration: Int = Snackbar.LENGTH_SHORT,
    ) {
        showMessage(getString(messageResId), isError, duration)
    }

    private fun updateScoliaStatusIcon(state: ScoliaConnectionState) {
        val ivStatus = toolbar?.findViewById<ImageView>(R.id.ivToolbarScoliaStatus)
            ?: findViewById<ImageView>(R.id.ivToolbarScoliaStatus) ?: return

        when (state) {
            ScoliaConnectionState.DISCONNECTED -> {
                ivStatus.colorFilter = grayscaleColorFilter
                ivStatus.alpha = SCOLIA_ALPHA_DISCONNECTED
            }
            ScoliaConnectionState.CONNECTED -> {
                ivStatus.clearColorFilter()
                ivStatus.alpha = SCOLIA_ALPHA_CONNECTED
            }
            ScoliaConnectionState.IN_GAME -> {
                ivStatus.clearColorFilter()
                ivStatus.alpha = SCOLIA_ALPHA_IN_GAME
            }
        }
    }

    protected fun showScoliaStatusDialog(
        @StringRes warningTitleResId: Int? = null,
        @StringRes warningMessageResId: Int? = null,
        @StringRes negativeButtonResId: Int = R.string.dialog_close,
        cancelable: Boolean = true,
        onOpenBrowserClicked: (() -> Unit)? = null,
        onAutoStartClicked: (() -> Unit)? = null,
        onNegativeClicked: (() -> Unit)? = null,
        onDialogDismissed: (() -> Unit)? = null
    ): AlertDialog {
        val state = appContainer.scoliaRepository.connectionState.value
        val isBrowserActive = appContainer.scoliaRepository.isBrowserActive.value

        val dialogView = layoutInflater.inflate(R.layout.dialog_scolia_status, null)
        val tvBrowserStatus = dialogView.findViewById<TextView>(R.id.tvScoliaBrowserStatus)
        val tvLoginStatus = dialogView.findViewById<TextView>(R.id.tvScoliaLoginStatus)
        val tvGameStatus = dialogView.findViewById<TextView>(R.id.tvScoliaGameStatus)
        val tvBoardStatus = dialogView.findViewById<TextView>(R.id.tvScoliaBoardStatus)
        val tvDescription = dialogView.findViewById<TextView>(R.id.tvScoliaStatusDescription)
        val btnAutoStartMatch = dialogView.findViewById<View>(R.id.btnScoliaAutoStartMatch)

        val activeColor = ContextCompat.getColor(this, R.color.scolia_status_text_active)
        val inactiveColor = ContextCompat.getColor(this, R.color.scolia_status_text_inactive)
        val pendingColor = ContextCompat.getColor(this, R.color.scolia_status_text_pending)

        fun updateScoliaUi(
            status: ScoliaConnectionState,
            browserActive: Boolean,
            currentBoardName: String?,
            stepResId: Int?,
        ) {
            tvBrowserStatus.text = getString(if (browserActive) R.string.scolia_value_active else R.string.scolia_value_inactive)
            tvBrowserStatus.setTextColor(
                when {
                    browserActive -> activeColor
                    stepResId == R.string.scolia_autostart_step_browser -> pendingColor
                    else -> inactiveColor
                }
            )

            val isLoggedIn = status != ScoliaConnectionState.DISCONNECTED
            tvLoginStatus.text = getString(if (isLoggedIn) R.string.scolia_value_logged_in else R.string.scolia_value_logged_out)
            tvLoginStatus.setTextColor(
                when {
                    isLoggedIn -> activeColor
                    stepResId == R.string.scolia_autostart_step_login -> pendingColor
                    else -> inactiveColor
                }
            )

            if (currentBoardName != null) {
                tvBoardStatus.text = getString(R.string.scolia_value_board_connected, currentBoardName)
                tvBoardStatus.setTextColor(activeColor)
            } else {
                tvBoardStatus.text = getString(R.string.scolia_value_board_disconnected)
                tvBoardStatus.setTextColor(
                    if (stepResId == R.string.scolia_autostart_step_board) pendingColor else inactiveColor
                )
            }

            val isGameRunning = status == ScoliaConnectionState.IN_GAME
            tvGameStatus.text = getString(if (isGameRunning) R.string.scolia_value_game_active else R.string.scolia_value_game_inactive)
            tvGameStatus.setTextColor(
                when {
                    isGameRunning -> activeColor
                    stepResId == R.string.scolia_autostart_step_game -> pendingColor
                    else -> inactiveColor
                }
            )

            btnAutoStartMatch.isEnabled = stepResId == null

            if (status == ScoliaConnectionState.IN_GAME && activeScoliaWarningMessageResId != R.string.scolia_warning_low_score) {
                activeScoliaWarningMessageResId = null
            }

            tvDescription.text = if (stepResId != null) {
                getString(stepResId)
            } else {
                getString(
                    activeScoliaWarningMessageResId ?: when (status) {
                        ScoliaConnectionState.DISCONNECTED -> R.string.scolia_status_disconnected
                        ScoliaConnectionState.CONNECTED -> R.string.scolia_status_connected
                        ScoliaConnectionState.IN_GAME -> R.string.scolia_status_in_game
                    }
                )
            }
        }

        activeScoliaWarningMessageResId = warningMessageResId
        updateScoliaUi(
            status = state,
            browserActive = isBrowserActive,
            currentBoardName = appContainer.scoliaRepository.connectedBoardName.value,
            stepResId = appContainer.scoliaRepository.autoStartStepResId.value,
        )

        btnAutoStartMatch.visibility = if (warningMessageResId == R.string.scolia_warning_low_score || state != ScoliaConnectionState.IN_GAME) View.VISIBLE else View.GONE

        tvDescription.setLineSpacing(0f, 1.2f)

        val isScoliaBrowser = this is com.walkon.app.ui.scolia.ScoliaBrowserActivity
        val titleRes = warningTitleResId ?: R.string.scolia_status_dialog_title
        val builder = com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle(getString(titleRes))
            .setView(dialogView)
            .setCancelable(cancelable)
            .setNeutralButton(R.string.btn_show_scolia_log) { _, _ ->
                showScoliaLogDialog()
            }
            .setPositiveButton(
                if (warningTitleResId != null) getString(R.string.btn_open_scolia_browser)
                else if (isScoliaBrowser) getString(R.string.dialog_close)
                else getString(R.string.btn_open_scolia_browser)
            ) { _, _ ->
                if (onOpenBrowserClicked != null) {
                    onOpenBrowserClicked()
                } else if (!isScoliaBrowser) {
                    openScoliaBrowser()
                }
            }

        if (negativeButtonResId != 0 || warningTitleResId != null) {
            builder.setNegativeButton(getString(negativeButtonResId)) { _, _ ->
                onNegativeClicked?.invoke()
            }
        } else if (!isScoliaBrowser) {
            builder.setNegativeButton(getString(R.string.dialog_close), null)
        }

        val dialog = builder.create()
        activeScoliaStatusDialog = dialog

        var observerJob: Job? = null
        observerJob = lifecycleScope.launch {
            combine(
                appContainer.scoliaRepository.connectionState,
                appContainer.scoliaRepository.isBrowserActive,
                appContainer.scoliaRepository.connectedBoardName,
                appContainer.scoliaRepository.autoStartStepResId,
            ) { status, browserActive, currentBoardName, stepResId ->
                ScoliaStatusUpdate(status, browserActive, currentBoardName, stepResId)
            }.collect { update ->
                val status = update.status
                val browserActive = update.browserActive
                val currentBoardName = update.boardName
                val stepResId = update.stepResId
                updateScoliaUi(status, browserActive, currentBoardName, stepResId)
                btnAutoStartMatch.visibility = if (warningMessageResId == R.string.scolia_warning_low_score || status != ScoliaConnectionState.IN_GAME) View.VISIBLE else View.GONE
                if (warningTitleResId != null && status == ScoliaConnectionState.IN_GAME) {
                    onAutoStartClicked?.invoke()
                    dialog.dismiss()
                }
            }
        }

        dialog.setOnDismissListener {
            observerJob?.cancel()
            observerJob = null
            if (activeScoliaStatusDialog === dialog) {
                activeScoliaStatusDialog = null
                activeScoliaWarningMessageResId = null
            }
            onDialogDismissed?.invoke()
        }

        btnAutoStartMatch.setOnClickListener {
            activeScoliaWarningMessageResId = null
            showMessage(R.string.scolia_autostart_started)
            appContainer.scoliaWebViewManager.startAutoMatch(
                R.string.scolia_warning_no_board_online,
                R.string.scolia_warning_missing_login
            )
        }

        dialog.show()

        DialogHelper.styleDialogButtons(dialog)
        DialogHelper.configureDialogWindow(dialog)
        return dialog
    }

    private fun showScoliaLogDialog() {
        val logText = appContainer.scoliaRepository.getRecentLogs().ifBlank {
            getString(R.string.scolia_log_empty)
        }
        DialogHelper.showMessageDialog(
            context = this,
            title = getString(R.string.scolia_log_dialog_title),
            message = logText,
            positiveButtonText = getString(R.string.dialog_close)
        )
    }

    protected fun openScoliaBrowser() {
        val intent = Intent(this, com.walkon.app.ui.scolia.ScoliaBrowserActivity::class.java).apply {
            putExtra(com.walkon.app.ui.scolia.ScoliaBrowserActivity.EXTRA_RETURN_ACTIVITY_CLASS, this@BaseActivity::class.java.name)
            putExtra(com.walkon.app.ui.scolia.ScoliaBrowserActivity.EXTRA_RETURN_EXTRAS, intent.extras)
        }
        val externalDisplay = ExternalDisplayHelper.findExternalDisplay(this)
        if (externalDisplay != null) {
            val options = ActivityOptions.makeBasic().apply {
                launchDisplayId = Display.DEFAULT_DISPLAY
            }.toBundle()
            startActivity(intent, options)
        } else {
            startActivity(intent)
        }
    }

    protected fun setupToolbar(
        titleText: String,
        subtitleText: CharSequence? = null,
        showBack: Boolean = true,
        rootViewId: Int = android.R.id.content,
        menuResId: Int = R.menu.menu_main,
    ) {
        toolbar = findViewById(R.id.toolbar)
        toolbar?.let { tb ->
            tb.title = titleText
            tb.subtitle = subtitleText
            if (showBack) {
                tb.setNavigationIcon(R.drawable.ic_arrow_back)
                tb.setNavigationOnClickListener {
                    onToolbarNavigationClicked()
                }
            } else {
                tb.navigationIcon = null
            }

            val ivScoliaStatus = tb.findViewById<ImageView>(R.id.ivToolbarScoliaStatus)
            ivScoliaStatus?.setOnClickListener {
                showScoliaStatusDialog()
            }
            updateScoliaStatusIcon(appContainer.scoliaRepository.connectionState.value)

            if (menuResId != 0) {
                tb.menu.clear()
                tb.inflateMenu(menuResId)
                tb.setOnMenuItemClickListener { item ->
                    when (item.itemId) {
                        R.id.action_config -> {
                            val intent = Intent(this, SettingsActivity::class.java)
                            startActivity(intent)
                            true
                        }
                        else -> false
                    }
                }
            }
        }

        val rootView = findViewById<View>(rootViewId)
        if (rootView != null) {
            val initialLeft = toolbar?.paddingLeft ?: 0
            val initialRight = toolbar?.paddingRight ?: 0
            val initialBottom = toolbar?.paddingBottom ?: 0

            ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, windowInsets ->
                if (ExternalDisplayHelper.isOnExternalDisplay(this)) {
                    val cutoutInsets = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout())
                    toolbar?.setPadding(initialLeft, cutoutInsets.top, initialRight, initialBottom)
                    rootView.setPadding(cutoutInsets.left, 0, cutoutInsets.right, cutoutInsets.bottom)
                } else {
                    val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
                    toolbar?.setPadding(initialLeft, insets.top, initialRight, initialBottom)
                    rootView.setPadding(insets.left, 0, insets.right, insets.bottom)
                }
                windowInsets
            }
        }
    }

    protected open fun onToolbarNavigationClicked() {
        val screen = currentScreen ?: AppScreen.fromActivity(this)
        if (screen?.parent != null) {
            val parentScreen = screen.parent
            val intent = Intent(this, parentScreen.activityClass).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            buildUpNavigationExtras(parentScreen, intent)
            startActivity(intent)
            finish()
        } else if (screen != null && screen != AppScreen.HOME) {
            finish()
        } else {
            onBackPressedDispatcher.onBackPressed()
        }
    }

    companion object {
        private const val SCOLIA_ALPHA_DISCONNECTED = 0.45f
        private const val SCOLIA_ALPHA_CONNECTED = 0.70f
        private const val SCOLIA_ALPHA_IN_GAME = 1.0f
    }
}
