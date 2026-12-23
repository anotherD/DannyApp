package com.walkon.app.domain.model

data class OrderOfMeritEntry(
    val playerId: Long,
    val name: String,
    val countryCode: String,
    val skill: Int,
    val prizeMoney: Double,
    val rank: Int,
    val isUser: Boolean,
    val avatarPath: String? = null,
    val tourCardYear: Int = 0
) {
    init {
        require(tourCardYear in 0..2) { "Ungültiges tourCardYear: $tourCardYear" }
    }
}
