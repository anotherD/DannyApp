package com.walkon.app.ui.settings

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import com.walkon.app.R
import com.walkon.app.ui.BaseActivity
import com.walkon.app.ui.navigation.AppScreen
import com.walkon.app.ui.profile.ProfilesActivity
import com.walkon.app.util.DialogHelper
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import kotlin.math.roundToLong

/**
 * Activity for managing application settings such as debug mode, simulation settings, and player configuration.
 */
class SettingsActivity : BaseActivity() {

    private lateinit var sliderBotDelayFirstDart: Slider
    private lateinit var sliderBotDelayNextDart: Slider
    private lateinit var sliderBotDelayTakeout: Slider
    private lateinit var tvBotDelayFirstDartValue: TextView
    private lateinit var tvBotDelayNextDartValue: TextView
    private lateinit var tvBotDelayTakeoutValue: TextView
    private lateinit var cardProfiles: MaterialCardView
    private lateinit var cardPlayers: MaterialCardView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        setupNavigationToolbar(AppScreen.SETTINGS, rootViewId = R.id.configurationMain)

        sliderBotDelayFirstDart = findViewById(R.id.sliderBotDelayFirstDart)
        sliderBotDelayNextDart = findViewById(R.id.sliderBotDelayNextDart)
        sliderBotDelayTakeout = findViewById(R.id.sliderBotDelayTakeout)
        tvBotDelayFirstDartValue = findViewById(R.id.tvBotDelayFirstDartValue)
        tvBotDelayNextDartValue = findViewById(R.id.tvBotDelayNextDartValue)
        tvBotDelayTakeoutValue = findViewById(R.id.tvBotDelayTakeoutValue)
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
        bindSwitchRow(R.id.rowModernMatchCard, R.string.settings_modern_match_card, R.string.settings_info_modern_match_card, settingsManager.useModernMatchCardStyle) { settingsManager.useModernMatchCardStyle = it }
        bindSwitchRow(R.id.rowAlternativeDartboardColors, R.string.settings_alternative_dartboard_colors, R.string.settings_info_alternative_dartboard_colors, settingsManager.useAlternativeDartboardColors) { settingsManager.useAlternativeDartboardColors = it }

        val rowKeepCpuDarts = findViewById<android.view.View>(R.id.rowKeepCpuDartsInBoard)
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

        findViewById<android.view.View>(R.id.btnInfoBotDelayFirstDart).setOnClickListener {
            DialogHelper.showMessageDialog(
                context = this,
                title = getString(R.string.settings_bot_delay_first_dart),
                message = getString(R.string.settings_info_bot_delay_first_dart),
                positiveButtonText = getString(R.string.dialog_close)
            )
        }

        findViewById<android.view.View>(R.id.btnInfoBotDelayNextDart).setOnClickListener {
            DialogHelper.showMessageDialog(
                context = this,
                title = getString(R.string.settings_bot_delay_next_dart),
                message = getString(R.string.settings_info_bot_delay_next_dart),
                positiveButtonText = getString(R.string.dialog_close)
            )
        }

        findViewById<android.view.View>(R.id.btnInfoBotDelayTakeout).setOnClickListener {
            DialogHelper.showMessageDialog(
                context = this,
                title = getString(R.string.settings_bot_delay_takeout),
                message = getString(R.string.settings_info_bot_delay_takeout),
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

    private fun bindSwitchRow(
        rowId: Int,
        titleResId: Int,
        infoResId: Int,
        initialValue: Boolean,
        onChanged: (Boolean) -> Unit
    ) {
        val rowView = findViewById<android.view.View>(rowId)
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
