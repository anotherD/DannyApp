package com.walkon.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

class SettingsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var debugMode: Boolean
        get() = prefs.getBoolean(KEY_DEBUG_MODE, true)
        set(value) { prefs.edit { putBoolean(KEY_DEBUG_MODE, value) } }

    var autoSimulateCpu: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SIMULATE_CPU, true)
        set(value) { prefs.edit { putBoolean(KEY_AUTO_SIMULATE_CPU, value) } }

    var autoAdvanceRound: Boolean
        get() = prefs.getBoolean(KEY_AUTO_ADVANCE_ROUND, true)
        set(value) { prefs.edit { putBoolean(KEY_AUTO_ADVANCE_ROUND, value) } }

    var isBracketViewEnabled: Boolean
        get() = prefs.getBoolean(KEY_IS_BRACKET_VIEW_ENABLED, false)
        set(value) { prefs.edit { putBoolean(KEY_IS_BRACKET_VIEW_ENABLED, value) } }

    var useAlternativeDartboardColors: Boolean
        get() = prefs.getBoolean(KEY_USE_ALTERNATIVE_DARTBOARD_COLORS, false)
        set(value) { prefs.edit { putBoolean(KEY_USE_ALTERNATIVE_DARTBOARD_COLORS, value) } }

    var showCpuThrowAnimation: Boolean
        get() = prefs.getBoolean(KEY_SHOW_CPU_THROW_ANIMATION, true)
        set(value) { prefs.edit { putBoolean(KEY_SHOW_CPU_THROW_ANIMATION, value) } }

    var keepCpuDartsInBoard: Boolean
        get() = prefs.getBoolean(KEY_KEEP_CPU_DARTS_IN_BOARD, true)
        set(value) { prefs.edit { putBoolean(KEY_KEEP_CPU_DARTS_IN_BOARD, value) } }

    var liveScores: Boolean
        get() = prefs.getBoolean(KEY_LIVE_SCORES, true)
        set(value) { prefs.edit { putBoolean(KEY_LIVE_SCORES, value) } }

    var showCheckoutSuggestions: Boolean
        get() = prefs.getBoolean(KEY_SHOW_CHECKOUT_SUGGESTIONS, true)
        set(value) { prefs.edit { putBoolean(KEY_SHOW_CHECKOUT_SUGGESTIONS, value) } }

    var showNextMatchCard: Boolean
        get() = prefs.getBoolean(KEY_SHOW_NEXT_MATCH_CARD, false)
        set(value) { prefs.edit { putBoolean(KEY_SHOW_NEXT_MATCH_CARD, value) } }

    var callerVoiceEnabled: Boolean
        get() = prefs.getBoolean(KEY_CALLER_VOICE_ENABLED, true)
        set(value) { prefs.edit { putBoolean(KEY_CALLER_VOICE_ENABLED, value) } }

    var botDelayFirstDartMs: Long
        get() = prefs.getLong(KEY_BOT_DELAY_FIRST_DART_MS, 3000L)
        set(value) { prefs.edit { putLong(KEY_BOT_DELAY_FIRST_DART_MS, value) } }

    var botDelayNextDartMs: Long
        get() = prefs.getLong(KEY_BOT_DELAY_NEXT_DART_MS, 1000L)
        set(value) { prefs.edit { putLong(KEY_BOT_DELAY_NEXT_DART_MS, value) } }

    var botDelayTakeoutMs: Long
        get() = prefs.getLong(KEY_BOT_DELAY_TAKEOUT_MS, 5000L)
        set(value) { prefs.edit { putLong(KEY_BOT_DELAY_TAKEOUT_MS, value) } }

    var tickerMinDelayMs: Long
        get() = prefs.getLong(KEY_TICKER_MIN_DELAY_MS, 200L)
        set(value) { prefs.edit { putLong(KEY_TICKER_MIN_DELAY_MS, value) } }

    var tickerMaxDelayMs: Long
        get() = prefs.getLong(KEY_TICKER_MAX_DELAY_MS, 1500L)
        set(value) { prefs.edit { putLong(KEY_TICKER_MAX_DELAY_MS, value) } }

    var tickerTotalDurationMs: Long
        get() = prefs.getLong(KEY_TICKER_TOTAL_DURATION_MS, 5000L)
        set(value) { prefs.edit { putLong(KEY_TICKER_TOTAL_DURATION_MS, value) } }

    var autoBackupEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_BACKUP_ENABLED, false)
        set(value) { prefs.edit { putBoolean(KEY_AUTO_BACKUP_ENABLED, value) } }

    var autoBackupTreeUri: String?
        get() = prefs.getString(KEY_AUTO_BACKUP_TREE_URI, null)
        set(value) { prefs.edit { putString(KEY_AUTO_BACKUP_TREE_URI, value) } }

    var scoliaEmail: String
        get() = prefs.getString(KEY_SCOLIA_EMAIL, "") ?: ""
        set(value) { prefs.edit { putString(KEY_SCOLIA_EMAIL, value) } }

    var scoliaPassword: String
        get() = prefs.getString(KEY_SCOLIA_PASSWORD, "") ?: ""
        set(value) { prefs.edit { putString(KEY_SCOLIA_PASSWORD, value) } }

    companion object {
        private const val PREFS_NAME = "walkon_settings"
        private const val KEY_DEBUG_MODE = "key_debug_mode"
        private const val KEY_AUTO_SIMULATE_CPU = "key_auto_simulate_cpu"
        private const val KEY_AUTO_ADVANCE_ROUND = "key_auto_advance_round"
        private const val KEY_IS_BRACKET_VIEW_ENABLED = "key_is_bracket_view_enabled"
        private const val KEY_USE_ALTERNATIVE_DARTBOARD_COLORS = "key_use_alternative_dartboard_colors"
        private const val KEY_SHOW_CPU_THROW_ANIMATION = "key_show_cpu_throw_animation"
        private const val KEY_KEEP_CPU_DARTS_IN_BOARD = "key_keep_cpu_darts_in_board"
        private const val KEY_LIVE_SCORES = "key_live_scores"
        private const val KEY_SHOW_CHECKOUT_SUGGESTIONS = "key_show_checkout_suggestions"
        private const val KEY_SHOW_NEXT_MATCH_CARD = "key_show_next_match_card"
        private const val KEY_CALLER_VOICE_ENABLED = "key_caller_voice_enabled"
        private const val KEY_BOT_DELAY_FIRST_DART_MS = "key_bot_delay_first_dart_ms"
        private const val KEY_BOT_DELAY_NEXT_DART_MS = "key_bot_delay_next_dart_ms"
        private const val KEY_BOT_DELAY_TAKEOUT_MS = "key_bot_delay_takeout_ms"
        private const val KEY_TICKER_MIN_DELAY_MS = "key_ticker_min_delay_ms"
        private const val KEY_TICKER_MAX_DELAY_MS = "key_ticker_max_delay_ms"
        private const val KEY_TICKER_TOTAL_DURATION_MS = "key_ticker_total_duration_ms"
        private const val KEY_AUTO_BACKUP_ENABLED = "key_auto_backup_enabled"
        private const val KEY_AUTO_BACKUP_TREE_URI = "key_auto_backup_tree_uri"
        private const val KEY_SCOLIA_EMAIL = "key_scolia_email"
        private const val KEY_SCOLIA_PASSWORD = "key_scolia_password"
    }
}
