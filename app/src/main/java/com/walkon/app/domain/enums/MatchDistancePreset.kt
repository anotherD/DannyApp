package com.walkon.app.domain.enums

import androidx.annotation.StringRes
import com.walkon.app.R

/**
 * Vordefinierte Voreinstellungen (Presets) für Match-Distanzen in Karrieren.
 * Ermöglicht das Auswählen von Best-of-Legs oder Best-of-Sets Distanzen.
 */
enum class MatchDistancePreset(
    @StringRes val labelResId: Int
) {
    ORIGINAL(R.string.match_distance_preset_original),
    SHORTENED(R.string.match_distance_preset_shortened),
    COMPACT(R.string.match_distance_preset_compact),
    RAPID(R.string.match_distance_preset_rapid);

    companion object {
        val DEFAULT = ORIGINAL

        /**
         * Liefert das [MatchDistancePreset] zum angegebenen Namen (Fail-Fast über [valueOf]).
         */
        fun fromName(name: String): MatchDistancePreset {
            return valueOf(name)
        }
    }
}
