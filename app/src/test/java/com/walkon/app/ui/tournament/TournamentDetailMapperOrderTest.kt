package com.walkon.app.ui.tournament

import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.ui.model.MatchUiModel
import com.walkon.app.ui.model.PlayerUiInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class TournamentDetailMapperOrderTest {

    private fun createMatchUi(
        round: String,
        matchIndex: Int,
        player1Id: Long = 10L,
        player2Id: Long = 20L,
        winnerId: Long? = null,
        isCompleted: Boolean = false
    ): MatchUiModel {
        val match = TournamentMatch(
            id = (matchIndex + 1).toLong(),
            tournamentId = 1L,
            round = round,
            matchIndex = matchIndex,
            player1Id = player1Id,
            player2Id = player2Id,
            winnerId = winnerId,
            isCompleted = isCompleted
        )
        return MatchUiModel(
            match = match,
            player1 = PlayerUiInfo(id = player1Id, name = "Player $player1Id"),
            player2 = PlayerUiInfo(id = player2Id, name = "Player $player2Id"),
            isUserMatch = player1Id == USER_ID || player2Id == USER_ID,
            isCompleted = isCompleted,
            winnerId = winnerId,
            scoreText = "",
            roundDisplayName = round
        )
    }

    @Test
    fun `orderOpenDrawRoundsForBracket reorders previous round matches to match next round draw`() {
        val mR1Match0 = createMatchUi(TournamentRound.R1_160.name, 0, player1Id = 101L, player2Id = 201L, winnerId = 101L, isCompleted = true)
        val mR1Match1 = createMatchUi(TournamentRound.R1_160.name, 1, player1Id = 102L, player2Id = 202L, winnerId = 102L, isCompleted = true)
        val r1 = listOf(mR1Match0, mR1Match1)

        val mR2Match0 = createMatchUi(TournamentRound.R2_128.name, 0, player1Id = 102L, player2Id = 301L)
        val mR2Match1 = createMatchUi(TournamentRound.R2_128.name, 1, player1Id = 101L, player2Id = 302L)
        val r2 = listOf(mR2Match0, mR2Match1)

        val rounds = listOf(r1, r2)
        val ordered = TournamentDetailMapper.orderOpenDrawRoundsForBracket(TournamentEvent.UK_OPEN, rounds)

        assertEquals(mR1Match1.match.id, ordered[0][0].match.id)
        assertEquals(mR1Match0.match.id, ordered[0][1].match.id)
    }

    @Test
    fun `orderOpenDrawRoundsForBracket does not change order for non open draw events`() {
        val mR1Match0 = createMatchUi(TournamentRound.L32.name, 0, player1Id = 101L, player2Id = 201L, winnerId = 101L, isCompleted = true)
        val mR1Match1 = createMatchUi(TournamentRound.L32.name, 1, player1Id = 102L, player2Id = 202L, winnerId = 102L, isCompleted = true)
        val r1 = listOf(mR1Match0, mR1Match1)

        val mR2Match0 = createMatchUi(TournamentRound.L16.name, 0, player1Id = 102L, player2Id = 301L)
        val mR2Match1 = createMatchUi(TournamentRound.L16.name, 1, player1Id = 101L, player2Id = 302L)
        val r2 = listOf(mR2Match0, mR2Match1)

        val rounds = listOf(r1, r2)
        val ordered = TournamentDetailMapper.orderOpenDrawRoundsForBracket(TournamentEvent.WORLD_CHAMPIONSHIP, rounds)

        assertEquals(mR1Match0.match.id, ordered[0][0].match.id)
        assertEquals(mR1Match1.match.id, ordered[0][1].match.id)
    }
}