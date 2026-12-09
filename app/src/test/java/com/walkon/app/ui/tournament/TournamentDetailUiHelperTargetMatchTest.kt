package com.walkon.app.ui.tournament

import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.domain.usecase.AdvanceTournamentRoundUseCase
import com.walkon.app.ui.model.MatchUiModel
import com.walkon.app.ui.model.PlayerUiInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class TournamentDetailUiHelperTargetMatchTest {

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
    fun `resolveBracketTargetMatchIndex for open draw returns minus 1 when next round is empty`() {
        val r1 = listOf(
            createMatchUi(TournamentRound.R1_160.name, 0, winnerId = 10L, isCompleted = true)
        )
        val r2 = emptyList<MatchUiModel>()
        val rounds = listOf(r1, r2)

        val target = TournamentDetailUiHelper.resolveBracketTargetMatchIndex(rounds, 0, 0)
        assertEquals(-1, target)
    }

    @Test
    fun `resolveBracketTargetMatchIndex for open draw returns minus 1 when next round has same size but not drawn yet`() {
        val r1 = listOf(
            createMatchUi(TournamentRound.R1_160.name, 0, winnerId = 10L, isCompleted = true)
        )
        val r2 = listOf(
            createMatchUi(TournamentRound.R2_128.name, 0, player1Id = 0L, player2Id = 0L)
        )
        val rounds = listOf(r1, r2)

        val target = TournamentDetailUiHelper.resolveBracketTargetMatchIndex(rounds, 0, 0)
        assertEquals(-1, target)
    }

    @Test
    fun `resolveBracketTargetMatchIndex for open draw returns target index when winner found in next round`() {
        val r1 = listOf(
            createMatchUi(TournamentRound.R1_160.name, 0, winnerId = USER_ID, isCompleted = true),
            createMatchUi(TournamentRound.R1_160.name, 1, winnerId = 15L, isCompleted = true)
        )
        val r2 = listOf(
            createMatchUi(TournamentRound.R2_128.name, 0, player1Id = 100L, player2Id = 101L),
            createMatchUi(TournamentRound.R2_128.name, 1, player1Id = USER_ID, player2Id = 102L)
        )
        val rounds = listOf(r1, r2)

        val target0 = TournamentDetailUiHelper.resolveBracketTargetMatchIndex(rounds, 0, 0)
        assertEquals(1, target0)

        val target1 = TournamentDetailUiHelper.resolveBracketTargetMatchIndex(rounds, 0, 1)
        assertEquals(-1, target1)
    }

    @Test
    fun `resolveBracketTargetMatchIndex maintains European Tour L48 to L32 mapping`() {
        val rL48 = (0 until 16).map { idx ->
            createMatchUi(TournamentRound.L48.name, idx)
        }
        val rL32 = (0 until 16).map { idx ->
            createMatchUi(TournamentRound.L32.name, idx)
        }
        val rounds = listOf(rL48, rL32)

        val expectedTarget0 = AdvanceTournamentRoundUseCase.resolveNextRoundSlot(TournamentEvent.EUROPEAN_TOUR, TournamentRound.L48, 0).first
        val target = TournamentDetailUiHelper.resolveBracketTargetMatchIndex(rounds, 0, 0)
        assertEquals(expectedTarget0, target)
    }

    @Test
    fun `findLastUserMatchLocation returns correct location in latest round`() {
        val r1 = listOf(
            createMatchUi(TournamentRound.L32.name, 0, player1Id = USER_ID, player2Id = 10L)
        )
        val r2 = listOf(
            createMatchUi(TournamentRound.L16.name, 0, player1Id = 20L, player2Id = 30L),
            createMatchUi(TournamentRound.L16.name, 1, player1Id = USER_ID, player2Id = 40L)
        )
        val r3 = listOf(
            createMatchUi(TournamentRound.QF.name, 0, player1Id = 50L, player2Id = 60L)
        )
        val rounds = listOf(r1, r2, r3)
        val availableRounds = listOf(TournamentRound.L32.name, TournamentRound.L16.name, TournamentRound.QF.name)

        val location = TournamentDetailUiHelper.findLastUserMatchLocation(availableRounds, rounds)
        assertEquals(1, location?.roundIndex)
        assertEquals(null, location?.groupIndex)
        assertEquals(1, location?.matchIndexInList)
    }
}
