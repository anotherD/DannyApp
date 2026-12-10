package com.walkon.app.domain.model

import com.walkon.app.domain.enums.OrderOfMeritType

data class OrderOfMeritPlayerBreakdown(
    val playerId: Long,
    val playerName: String,
    val countryCode: String,
    val type: OrderOfMeritType,
    val seasonGroups: List<OomSeasonGroupBreakdown>
)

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
