package com.walkon.app.domain.model

import com.walkon.app.domain.enums.TournamentRound

data class MatchPairing(
    val round: TournamentRound,
    val matchIndex: Int,
    val player1Id: Long,
    val player2Id: Long,
    val groupName: String? = null
)
