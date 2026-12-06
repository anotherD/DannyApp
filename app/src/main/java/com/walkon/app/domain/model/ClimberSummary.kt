package com.walkon.app.domain.model

data class ClimberSummary(
    val playerId: Long,
    val playerName: String,
    val countryCode: String,
    val newRank: Int,
    val rankDelta: Int,
    val prizeMoneyDelta: Double
)
