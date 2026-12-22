package com.walkon.app.domain.model

import com.walkon.app.data.db.TournamentMatch

sealed interface UserTournamentStatus {
    data class NextFixedMatch(val match: TournamentMatch) : UserTournamentStatus
    data class NextRound(val roundKey: String) : UserTournamentStatus
    data class Eliminated(val roundKey: String) : UserTournamentStatus
    object Winner : UserTournamentStatus
    object AlreadyQualified : UserTournamentStatus
    object NotQualified : UserTournamentStatus
}
