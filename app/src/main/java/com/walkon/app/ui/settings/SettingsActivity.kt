package com.walkon.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import com.walkon.app.R
import com.walkon.app.ui.BaseActivity
import com.walkon.app.ui.MainActivity
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.navigation.AppScreen
import com.walkon.app.ui.profile.ProfilesActivity
import com.walkon.app.util.DialogHelper
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

/**
 * Activity for managing application settings such as debug mode, simulation settings, and player configuration.
 */
class SettingsActivity : BaseActivity() {

    private lateinit var sliderBotDelayFirstDart: Slider
    private lateinit var sliderBotDelayNextDart: Slider
    private lateinit var sliderBotDelayTakeout: Slider
    private lateinit var sliderTickerMinDelay: Slider
    private lateinit var sliderTickerMaxDelay: Slider
    private lateinit var sliderTickerTotalDuration: Slider
    private lateinit var tvBotDelayFirstDartValue: TextView
    private lateinit var tvBotDelayNextDartValue: TextView
    private lateinit var tvBotDelayTakeoutValue: TextView
    private lateinit var tvTickerMinDelayValue: TextView
    private lateinit var tvTickerMaxDelayValue: TextView
    private lateinit var tvTickerTotalDurationValue: TextView
    private lateinit var cardProfiles: MaterialCardView
    private lateinit var cardPlayers: MaterialCardView

    private val selectBackupFolderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (e: SecurityException) {
                appContainer.reportError("Backup-Ordner Berechtigungen", e)
            }
            settingsManager.autoBackupTreeUri = uri.toString()
            settingsManager.autoBackupEnabled = true
        } else {
            if (settingsManager.autoBackupTreeUri.isNullOrBlank()) {
                settingsManager.autoBackupEnabled = false
            }
        }
        updateBackupFolderUi()
    }

    private val exportBackupLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val loadingOverlay = findViewById<View>(R.id.layoutSettingsLoadingOverlay)
            UIHelper.bindLoadingOverlay(loadingOverlay, isVisible = true, message = getString(R.string.loading))
            lifecycleScope.launch {
                try {
                    appContainer.backupManager.exportBackupToUri(uri)
                    showMessage(R.string.backup_export_success)
                } catch (e: Exception) {
                    appContainer.reportError("Backup exportieren", e)
                } finally {
                    UIHelper.bindLoadingOverlay(loadingOverlay, isVisible = false)
                }
            }
        }
    }

    private val importBackupLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            DialogHelper.showMessageDialog(
                context = this,
                title = getString(R.string.backup_import_confirm_title),
                message = getString(R.string.backup_import_confirm_message),
                positiveButtonText = getString(R.string.backup_import_confirm_positive),
                negativeButtonText = getString(R.string.dialog_cancel),
                isDestructive = true
            ) {
                val loadingOverlay = findViewById<View>(R.id.layoutSettingsLoadingOverlay)
                UIHelper.bindLoadingOverlay(loadingOverlay, isVisible = true, message = getString(R.string.loading))
                lifecycleScope.launch {
                    try {
                        appContainer.backupManager.importBackupFromUri(uri)
                        val intent = Intent(this@SettingsActivity, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                        }
                        startActivity(intent)
                        android.os.Process.killProcess(android.os.Process.myPid())
                        kotlin.system.exitProcess(0)
                    } catch (e: Exception) {
                        UIHelper.bindLoadingOverlay(loadingOverlay, isVisible = false)
                        appContainer.reportError("Backup wiederherstellen", e)
                    }
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        setupNavigationToolbar(AppScreen.SETTINGS, rootViewId = R.id.configurationMain)

        sliderBotDelayFirstDart = findViewById(R.id.sliderBotDelayFirstDart)
        sliderBotDelayNextDart = findViewById(R.id.sliderBotDelayNextDart)
        sliderBotDelayTakeout = findViewById(R.id.sliderBotDelayTakeout)
        sliderTickerMinDelay = findViewById(R.id.sliderTickerMinDelay)
        sliderTickerMaxDelay = findViewById(R.id.sliderTickerMaxDelay)
        sliderTickerTotalDuration = findViewById(R.id.sliderTickerTotalDuration)
        tvBotDelayFirstDartValue = findViewById(R.id.tvBotDelayFirstDartValue)
        tvBotDelayNextDartValue = findViewById(R.id.tvBotDelayNextDartValue)
        tvBotDelayTakeoutValue = findViewById(R.id.tvBotDelayTakeoutValue)
        tvTickerMinDelayValue = findViewById(R.id.tvTickerMinDelayValue)
        tvTickerMaxDelayValue = findViewById(R.id.tvTickerMaxDelayValue)
        tvTickerTotalDurationValue = findViewById(R.id.tvTickerTotalDurationValue)
        cardProfiles = findViewById(R.id.cardProfiles)
        cardPlayers = findViewById(R.id.cardPlayers)

        cardProfiles.findViewById<TextView>(R.id.tvSettingsNavTitle).setText(R.string.profiles)
        cardPlayers.findViewById<TextView>(R.id.tvSettingsNavTitle).setText(R.string.config_players)

        bindSwitchRow(R.id.rowAutoSimulateCpu, R.string.config_auto_simulate_cpu, R.string.settings_info_auto_simulate_cpu, autoSimulateCpu) { autoSimulateCpu = it }
        bindSwitchRow(R.id.rowAutoAdvanceRound, R.string.config_auto_advance_round, R.string.settings_info_auto_advance_round, autoAdvanceRound) { autoAdvanceRound = it }
        bindSwitchRow(R.id.rowLiveScores, R.string.settings_live_scores, R.string.settings_info_live_scores, settingsManager.liveScores) { settingsManager.liveScores = it }
        bindSwitchRow(R.id.rowShowCheckoutSuggestions, R.string.settings_show_checkout_suggestions, R.string.settings_info_show_checkout_suggestions, settingsManager.showCheckoutSuggestions) { settingsManager.showCheckoutSuggestions = it }
        bindSwitchRow(R.id.rowShowNextMatch, R.string.settings_show_next_match, R.string.settings_info_show_next_match, settingsManager.showNextMatchCard) { settingsManager.showNextMatchCard = it }
        bindSwitchRow(R.id.rowCallerVoice, R.string.settings_caller_voice, R.string.settings_info_caller_voice, settingsManager.callerVoiceEnabled) { settingsManager.callerVoiceEnabled = it }
        bindSwitchRow(R.id.rowAlternativeDartboardColors, R.string.settings_alternative_dartboard_colors, R.string.settings_info_alternative_dartboard_colors, settingsManager.useAlternativeDartboardColors) { settingsManager.useAlternativeDartboardColors = it }

        bindSwitchRow(R.id.rowAutoBackup, R.string.settings_auto_backup, R.string.settings_info_auto_backup, settingsManager.autoBackupEnabled) { isChecked ->
            if (isChecked) {
                val uriStr = settingsManager.autoBackupTreeUri
                val isValidFolder = uriStr != null && try {
                    DocumentFile.fromTreeUri(this, Uri.parse(uriStr))?.canWrite() == true
                } catch (_: Exception) {
                    false
                }
                if (!isValidFolder) {
                    selectBackupFolderLauncher.launch(null)
                } else {
                    settingsManager.autoBackupEnabled = true
                }
            } else {
                settingsManager.autoBackupEnabled = false
            }
            updateBackupFolderUi()
        }

        updateBackupFolderUi()

        findViewById<View>(R.id.btnSelectBackupFolder).setOnClickListener {
            selectBackupFolderLauncher.launch(null)
        }

        findViewById<View>(R.id.btnBackupExport).setOnClickListener {
            exportBackupLauncher.launch(appContainer.backupManager.createBackupFileName())
        }

        findViewById<View>(R.id.btnBackupImport).setOnClickListener {
            importBackupLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*"))
        }

        val etScoliaEmail = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etScoliaEmail)
        val etScoliaPassword = findViewById<com.google.android.material.textfield.TextInputEditText>(R.id.etScoliaPassword)

        etScoliaEmail.setText(settingsManager.scoliaEmail)
        etScoliaEmail.doAfterTextChanged {
            settingsManager.scoliaEmail = it?.toString() ?: ""
        }

        etScoliaPassword.setText(settingsManager.scoliaPassword)
        etScoliaPassword.doAfterTextChanged {
            settingsManager.scoliaPassword = it?.toString() ?: ""
        }

        val rowKeepCpuDarts = findViewById<View>(R.id.rowKeepCpuDartsInBoard)
        val tvKeepCpuDartsTitle = rowKeepCpuDarts.findViewById<TextView>(R.id.tvSettingTitle)
        val switchKeepCpuDarts = rowKeepCpuDarts.findViewById<MaterialSwitch>(R.id.switchSetting)

        fun updateKeepCpuDartsState(enabled: Boolean) {
            val alpha = if (enabled) 1.0f else 0.5f
            switchKeepCpuDarts.isEnabled = enabled
            switchKeepCpuDarts.alpha = alpha
            tvKeepCpuDartsTitle.isEnabled = enabled
            tvKeepCpuDartsTitle.alpha = alpha
        }

        bindSwitchRow(R.id.rowCpuThrowAnimation, R.string.settings_cpu_throw_animation, R.string.settings_info_cpu_throw_animation, settingsManager.showCpuThrowAnimation) { isChecked ->
            settingsManager.showCpuThrowAnimation = isChecked
            updateKeepCpuDartsState(isChecked)
        }
        bindSwitchRow(R.id.rowKeepCpuDartsInBoard, R.string.settings_keep_cpu_darts, R.string.settings_info_keep_cpu_darts, settingsManager.keepCpuDartsInBoard) { settingsManager.keepCpuDartsInBoard = it }
        updateKeepCpuDartsState(settingsManager.showCpuThrowAnimation)

        bindSwitchRow(R.id.rowDebugMode, R.string.config_debug_mode, R.string.settings_info_debug_mode, debugMode) { debugMode = it }

        val firstDartSec = settingsManager.botDelayFirstDartMs / 1000f
        sliderBotDelayFirstDart.value = firstDartSec
        tvBotDelayFirstDartValue.text = getString(R.string.settings_bot_delay_seconds_format, firstDartSec)

        val nextDartSec = settingsManager.botDelayNextDartMs / 1000f
        sliderBotDelayNextDart.value = nextDartSec
        tvBotDelayNextDartValue.text = getString(R.string.settings_bot_delay_seconds_format, nextDartSec)

        val takeoutSec = settingsManager.botDelayTakeoutMs / 1000f
        sliderBotDelayTakeout.value = takeoutSec
        tvBotDelayTakeoutValue.text = getString(R.string.settings_bot_delay_seconds_format, takeoutSec)

        sliderBotDelayFirstDart.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                tvBotDelayFirstDartValue.text = getString(R.string.settings_bot_delay_seconds_format, value)
                settingsManager.botDelayFirstDartMs = (value * 1000f).roundToLong()
            }
        }

        sliderBotDelayNextDart.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                tvBotDelayNextDartValue.text = getString(R.string.settings_bot_delay_seconds_format, value)
                settingsManager.botDelayNextDartMs = (value * 1000f).roundToLong()
            }
        }

        sliderBotDelayTakeout.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                tvBotDelayTakeoutValue.text = getString(R.string.settings_bot_delay_seconds_format, value)
                settingsManager.botDelayTakeoutMs = (value * 1000f).roundToLong()
            }
        }

        findViewById<View>(R.id.btnInfoBotDelayFirstDart).setOnClickListener {
            DialogHelper.showMessageDialog(
                context = this,
                title = getString(R.string.settings_bot_delay_first_dart),
                message = getString(R.string.settings_info_bot_delay_first_dart),
                positiveButtonText = getString(R.string.dialog_close)
            )
        }

        findViewById<View>(R.id.btnInfoBotDelayNextDart).setOnClickListener {
            DialogHelper.showMessageDialog(
                context = this,
                title = getString(R.string.settings_bot_delay_next_dart),
                message = getString(R.string.settings_info_bot_delay_next_dart),
                positiveButtonText = getString(R.string.dialog_close)
            )
        }

        findViewById<View>(R.id.btnInfoBotDelayTakeout).setOnClickListener {
            DialogHelper.showMessageDialog(
                context = this,
                title = getString(R.string.settings_bot_delay_takeout),
                message = getString(R.string.settings_info_bot_delay_takeout),
                positiveButtonText = getString(R.string.dialog_close)
            )
        }

        val minDelaySec = (settingsManager.tickerMinDelayMs / 1000f).coerceIn(0.0f, 5.0f)
        sliderTickerMinDelay.value = minDelaySec
        tvTickerMinDelayValue.text = getString(R.string.settings_bot_delay_seconds_format, minDelaySec)

        val maxDelaySec = (settingsManager.tickerMaxDelayMs / 1000f).coerceIn(0.0f, 5.0f)
        sliderTickerMaxDelay.value = maxDelaySec
        tvTickerMaxDelayValue.text = getString(R.string.settings_bot_delay_seconds_format, maxDelaySec)

        val totalDurationSec = (settingsManager.tickerTotalDurationMs / 1000f).coerceIn(0.0f, 15.0f)
        sliderTickerTotalDuration.value = totalDurationSec
        tvTickerTotalDurationValue.text = getString(R.string.settings_bot_delay_seconds_format, totalDurationSec)

        sliderTickerMinDelay.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                tvTickerMinDelayValue.text = getString(R.string.settings_bot_delay_seconds_format, value)
                settingsManager.tickerMinDelayMs = (value * 1000f).roundToLong()

                if (value > sliderTickerMaxDelay.value) {
                    sliderTickerMaxDelay.value = value
                    tvTickerMaxDelayValue.text = getString(R.string.settings_bot_delay_seconds_format, value)
                    settingsManager.tickerMaxDelayMs = (value * 1000f).roundToLong()
                }
            }
        }

        sliderTickerMaxDelay.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                tvTickerMaxDelayValue.text = getString(R.string.settings_bot_delay_seconds_format, value)
                settingsManager.tickerMaxDelayMs = (value * 1000f).roundToLong()

                if (value < sliderTickerMinDelay.value) {
                    sliderTickerMinDelay.value = value
                    tvTickerMinDelayValue.text = getString(R.string.settings_bot_delay_seconds_format, value)
                    settingsManager.tickerMinDelayMs = (value * 1000f).roundToLong()
                }
            }
        }

        sliderTickerTotalDuration.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                tvTickerTotalDurationValue.text = getString(R.string.settings_bot_delay_seconds_format, value)
                settingsManager.tickerTotalDurationMs = (value * 1000f).roundToLong()
            }
        }

        findViewById<View>(R.id.btnInfoTickerMinDelay).setOnClickListener {
            DialogHelper.showMessageDialog(
                context = this,
                title = getString(R.string.settings_ticker_min_delay),
                message = getString(R.string.settings_info_ticker_min_delay),
                positiveButtonText = getString(R.string.dialog_close)
            )
        }

        findViewById<View>(R.id.btnInfoTickerMaxDelay).setOnClickListener {
            DialogHelper.showMessageDialog(
                context = this,
                title = getString(R.string.settings_ticker_max_delay),
                message = getString(R.string.settings_info_ticker_max_delay),
                positiveButtonText = getString(R.string.dialog_close)
            )
        }

        findViewById<View>(R.id.btnInfoTickerTotalDuration).setOnClickListener {
            DialogHelper.showMessageDialog(
                context = this,
                title = getString(R.string.settings_ticker_total_duration),
                message = getString(R.string.settings_info_ticker_total_duration),
                positiveButtonText = getString(R.string.dialog_close)
            )
        }

        cardProfiles.setOnClickListener {
            val intent = Intent(this, ProfilesActivity::class.java)
            startActivity(intent)
        }

        cardPlayers.setOnClickListener {
            val intent = Intent(this, SettingsPlayersActivity::class.java)
            startActivity(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        updateBackupFolderUi()
    }

    private fun updateBackupFolderUi() {
        val rowAutoBackup = findViewById<View>(R.id.rowAutoBackup)
        val switchSetting = rowAutoBackup.findViewById<MaterialSwitch>(R.id.switchSetting)
        switchSetting.isChecked = settingsManager.autoBackupEnabled

        val tvBackupFolderPath = findViewById<TextView>(R.id.tvBackupFolderPath)
        val uriStr = settingsManager.autoBackupTreeUri
        if (!uriStr.isNullOrBlank()) {
            val docFile = try {
                DocumentFile.fromTreeUri(this, Uri.parse(uriStr))
            } catch (_: Exception) {
                null
            }
            tvBackupFolderPath.text = docFile?.name ?: uriStr
        } else {
            tvBackupFolderPath.text = getString(R.string.settings_backup_folder_not_set)
        }
    }

    private fun bindSwitchRow(
        rowId: Int,
        titleResId: Int,
        infoResId: Int,
        initialValue: Boolean,
        onChanged: (Boolean) -> Unit
    ) {
        val rowView = findViewById<View>(rowId)
        val tvTitle = rowView.findViewById<TextView>(R.id.tvSettingTitle)
        val switch = rowView.findViewById<MaterialSwitch>(R.id.switchSetting)
        val btnInfo = rowView.findViewById<android.widget.ImageView>(R.id.btnSettingInfo)

        tvTitle.text = getString(titleResId)
        switch.isChecked = initialValue

        switch.setOnCheckedChangeListener { _, isChecked ->
            onChanged(isChecked)
        }

        tvTitle.setOnClickListener {
            if (switch.isEnabled) {
                switch.toggle()
            }
        }

        btnInfo.setOnClickListener {
            DialogHelper.showMessageDialog(
                context = this,
                title = getString(titleResId),
                message = getString(infoResId),
                positiveButtonText = getString(R.string.dialog_close)
            )
        }
    }
}
