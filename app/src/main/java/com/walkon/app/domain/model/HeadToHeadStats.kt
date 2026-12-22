package com.walkon.app.domain.model

data class PlayerHeadToHeadSummary(
    val playerId: Long,
    val headToHeadWins: Int,
    val oomRank: Int?,
    val careerTournamentWins: Int,
    val seasonThreeDartAverage: Double?,
    val seasonScoringAverageTill170: Double?,
    val season180s: Int,
    val seasonCheckoutsHit: Int,
    val seasonCheckoutAttempts: Int,
    val seasonHighFinish: Int?
)

data class HeadToHeadStats(
    val seasonNumber: Int,
    val player1: PlayerHeadToHeadSummary,
    val player2: PlayerHeadToHeadSummary
)
