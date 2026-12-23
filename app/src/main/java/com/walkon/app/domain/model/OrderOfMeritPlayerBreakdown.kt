package com.walkon.app.domain.model

import com.walkon.app.domain.enums.OrderOfMeritType

data class OrderOfMeritPlayerBreakdown(
    val playerId: Long,
    val playerName: String,
    val countryCode: String,
    val type: OrderOfMeritType,
    val breakdownsByType: Map<OrderOfMeritType, List<OomSeasonGroupBreakdown>>,
    val rankings: List<PlayerRankingSummary>,
    val seasonStats: PlayerSeasonStats,
    val avatarPath: String? = null,
    val tourCardYear: Int = 0
) {
    init {
        require(tourCardYear in 0..2) { "Ungültiges tourCardYear: $tourCardYear" }
    }
}

data class OomSeasonGroupBreakdown(
    val seasonNumber: Int,
    val results: List<OomTournamentResultBreakdown>
)

data class OomTournamentResultBreakdown(
    val tournamentId: Long,
    val tournamentName: String,
    val reachedRoundKey: String?,
    val prizeMoney: Double,
    val isQualifier: Boolean
)

data class PlayerRankingSummary(
    val type: OrderOfMeritType,
    val rank: Int?,
    val prizeMoney: Double?
)

data class PlayerSeasonStats(
    val seasonNumber: Int,
    val tournamentWins: Int,
    val threeDartAverage: Double?,
    val first9Average: Double?,
    val averageTill170: Double?,
    val averageTill100: Double?,
    val checkoutsHit: Int,
    val checkoutAttempts: Int,
    val highFinish: Int?,
    val total180s: Int
)
