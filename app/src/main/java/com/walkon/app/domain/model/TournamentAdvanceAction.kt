package com.walkon.app.domain.model

enum class TournamentAdvanceAction {
    START_TOURNAMENT,
    START_USER_MATCH,
    RESUME_USER_MATCH,
    SIMULATE_CPU,
    ADVANCE_ROUND,
    FINISH_TOURNAMENT;

    companion object {
        /**
         * Ermittelt die nächste verfügbare Fortschritts-Aktion für ein Turnier (Single Source of Truth).
         */
        fun resolve(
            isCompleted: Boolean,
            isStarted: Boolean,
            isNextPlanned: Boolean,
            progressState: TournamentProgressState?,
            isNextUserMatchStarted: Boolean,
            autoSimulateCpu: Boolean,
            autoAdvanceRound: Boolean
        ): TournamentAdvanceAction? {
            if (isCompleted) return null
            if (!isStarted) {
                return if (isNextPlanned) START_TOURNAMENT else null
            }
            val state = progressState ?: return null
            return when {
                state.nextPlayableUserMatchId != null ->
                    if (isNextUserMatchStarted) RESUME_USER_MATCH else START_USER_MATCH
                !autoSimulateCpu && state.hasOpenCpuMatchesInActiveRound ->
                    SIMULATE_CPU
                !autoAdvanceRound && state.canAdvanceRound ->
                    if (state.isFinalRound) FINISH_TOURNAMENT else ADVANCE_ROUND
                else -> null
            }
        }
    }
}
