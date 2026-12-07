package com.walkon.app.ui.settings

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import com.walkon.app.R
import com.walkon.app.ui.BaseActivity
import com.walkon.app.ui.navigation.AppScreen
import com.walkon.app.ui.profile.ProfilesActivity
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import kotlin.math.roundToLong

/**
 * Activity for managing application settings such as debug mode, simulation settings, and player configuration.
 */
class SettingsActivity : BaseActivity() {

    private lateinit var switchDebugMode: MaterialSwitch
    private lateinit var switchAutoSimulateCpu: MaterialSwitch
    private lateinit var switchAutoAdvanceRound: MaterialSwitch
    private lateinit var switchLiveScores: MaterialSwitch
    private lateinit var switchShowNextMatch: MaterialSwitch
    private lateinit var switchModernMatchCard: MaterialSwitch
    private lateinit var switchAlternativeDartboardColors: MaterialSwitch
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

        switchDebugMode = findViewById(R.id.switchDebugMode)
        switchAutoSimulateCpu = findViewById(R.id.switchAutoSimulateCpu)
        switchAutoAdvanceRound = findViewById(R.id.switchAutoAdvanceRound)
        switchLiveScores = findViewById(R.id.switchLiveScores)
        switchShowNextMatch = findViewById(R.id.switchShowNextMatch)
        switchModernMatchCard = findViewById(R.id.switchModernMatchCard)
        switchAlternativeDartboardColors = findViewById(R.id.switchAlternativeDartboardColors)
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

        switchDebugMode.isChecked = debugMode
        switchAutoSimulateCpu.isChecked = autoSimulateCpu
        switchAutoAdvanceRound.isChecked = autoAdvanceRound
        switchLiveScores.isChecked = settingsManager.liveScores
        switchShowNextMatch.isChecked = settingsManager.showNextMatchCard
        switchModernMatchCard.isChecked = settingsManager.useModernMatchCardStyle
        switchAlternativeDartboardColors.isChecked = settingsManager.useAlternativeDartboardColors

        val firstDartSec = settingsManager.botDelayFirstDartMs / 1000f
        sliderBotDelayFirstDart.value = firstDartSec
        tvBotDelayFirstDartValue.text = getString(R.string.settings_bot_delay_seconds_format, firstDartSec)

        val nextDartSec = settingsManager.botDelayNextDartMs / 1000f
        sliderBotDelayNextDart.value = nextDartSec
        tvBotDelayNextDartValue.text = getString(R.string.settings_bot_delay_seconds_format, nextDartSec)

        val takeoutSec = settingsManager.botDelayTakeoutMs / 1000f
        sliderBotDelayTakeout.value = takeoutSec
        tvBotDelayTakeoutValue.text = getString(R.string.settings_bot_delay_seconds_format, takeoutSec)

        switchDebugMode.setOnCheckedChangeListener { _, isChecked ->
            debugMode = isChecked
        }

        switchAutoSimulateCpu.setOnCheckedChangeListener { _, isChecked ->
            autoSimulateCpu = isChecked
        }

        switchAutoAdvanceRound.setOnCheckedChangeListener { _, isChecked ->
            autoAdvanceRound = isChecked
        }

        switchLiveScores.setOnCheckedChangeListener { _, isChecked ->
            settingsManager.liveScores = isChecked
        }

        switchShowNextMatch.setOnCheckedChangeListener { _, isChecked ->
            settingsManager.showNextMatchCard = isChecked
        }

        switchModernMatchCard.setOnCheckedChangeListener { _, isChecked ->
            settingsManager.useModernMatchCardStyle = isChecked
        }

        switchAlternativeDartboardColors.setOnCheckedChangeListener { _, isChecked ->
            settingsManager.useAlternativeDartboardColors = isChecked
        }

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

        cardProfiles.setOnClickListener {
            val intent = Intent(this, ProfilesActivity::class.java)
            startActivity(intent)
        }

        cardPlayers.setOnClickListener {
            val intent = Intent(this, SettingsPlayersActivity::class.java)
            startActivity(intent)
        }
    }
}
