package com.walkon.app.domain.usecase

import com.walkon.app.data.db.PLACEHOLDER_OPEN_DRAW_ID
import com.walkon.app.data.db.SeasonRepository
import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.data.db.TournamentParticipant
import com.walkon.app.data.db.TournamentRepository
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.OrderOfMeritType
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.domain.model.HeadToHeadStats
import com.walkon.app.domain.model.OrderOfMeritEntry
import com.walkon.app.domain.model.PlayerHeadToHeadSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * UseCase zur Berechnung des Head-to-Head-Vergleichs zweier Spieler bei anstehenden Matches.
 */
class GetHeadToHeadStatsUseCase(
    private val seasonRepository: SeasonRepository,
    private val tournamentRepository: TournamentRepository,
    private val getOrderOfMeritUseCase: GetOrderOfMeritUseCase
) {

    suspend operator fun invoke(
        careerId: Long,
        player1Id: Long,
        player2Id: Long
    ): HeadToHeadStats = withContext(Dispatchers.IO) {
        require(careerId > 0L) { "Ungültige Karriere-ID: $careerId" }
        require(player1Id == USER_ID || player1Id > 0L) { "Ungültige Spieler-ID: $player1Id" }
        require(player2Id == USER_ID || player2Id > 0L) { "Ungültige Spieler-ID: $player2Id" }

        val seasons = seasonRepository.getSeasonsListForCareer(careerId)
        val currentSeason = seasonRepository.getCurrentSeasonForCareer(careerId)
        val seasonIds = seasons.map { it.id }

        val allTournaments = tournamentRepository.getTournamentsListForSeasons(seasonIds)
        val mainTournamentIds = allTournaments
            .filter { !TournamentEvent.valueOf(it.type).isQualifier }
            .map { it.id }
            .toSet()

        val placements = tournamentRepository.getPlacementsForSeasons(seasonIds)
        val oomEntries = getOrderOfMeritUseCase(careerId, OrderOfMeritType.OOM)
        val h2hMatches = tournamentRepository.getCompletedMatchesBetweenPlayers(careerId, player1Id, player2Id)

        val player1Summary = createPlayerSummary(
            targetPlayerId = player1Id,
            currentSeasonId = currentSeason.id,
            mainTournamentIds = mainTournamentIds,
            placements = placements,
            oomEntries = oomEntries,
            h2hMatches = h2hMatches
        )

        val player2Summary = createPlayerSummary(
            targetPlayerId = player2Id,
            currentSeasonId = currentSeason.id,
            mainTournamentIds = mainTournamentIds,
            placements = placements,
            oomEntries = oomEntries,
            h2hMatches = h2hMatches
        )

        HeadToHeadStats(
            seasonNumber = currentSeason.seasonNumber,
            player1 = player1Summary,
            player2 = player2Summary
        )
    }

    private suspend fun createPlayerSummary(
        targetPlayerId: Long,
        currentSeasonId: Long,
        mainTournamentIds: Set<Long>,
        placements: List<TournamentParticipant>,
        oomEntries: List<OrderOfMeritEntry>,
        h2hMatches: List<TournamentMatch>
    ): PlayerHeadToHeadSummary {
        val headToHeadWins = h2hMatches.count { match ->
            match.winnerId == targetPlayerId &&
                match.player1Id != PLACEHOLDER_OPEN_DRAW_ID &&
                match.player2Id != PLACEHOLDER_OPEN_DRAW_ID
        }

        val oomRank = oomEntries.find { it.playerId == targetPlayerId }?.rank

        val careerTournamentWins = placements.count { placement ->
            placement.playerId == targetPlayerId &&
                placement.reachedRound == TournamentRound.WINNER.name &&
                placement.tournamentId in mainTournamentIds
        }

        val seasonStats = tournamentRepository.getStatsForPlayerInSeason(targetPlayerId, currentSeasonId)

        val totalDartsThrown = seasonStats.sumOf { it.totalDartsThrown }
        val totalPointsScored = seasonStats.sumOf { it.totalPointsScored }
        val seasonThreeDartAverage = if (totalDartsThrown > 0) {
            (totalPointsScored * 3.0) / totalDartsThrown
        } else {
            null
        }

        val dartsTill170 = seasonStats.sumOf { it.dartsTill170 }
        val pointsTill170 = seasonStats.sumOf { it.pointsTill170 }
        val seasonScoringAverageTill170 = if (dartsTill170 > 0) {
            (pointsTill170 * 3.0) / dartsTill170
        } else {
            null
        }

        val season180s = seasonStats.sumOf { it.count180 }
        val seasonCheckoutsHit = seasonStats.sumOf { it.checkoutsHit }
        val seasonCheckoutAttempts = seasonStats.sumOf { it.checkoutAttempts }
        val seasonHighFinish = seasonStats.maxOfOrNull { it.highFinish }?.takeIf { it > 0 }

        return PlayerHeadToHeadSummary(
            playerId = targetPlayerId,
            headToHeadWins = headToHeadWins,
            oomRank = oomRank,
            careerTournamentWins = careerTournamentWins,
            seasonThreeDartAverage = seasonThreeDartAverage,
            seasonScoringAverageTill170 = seasonScoringAverageTill170,
            season180s = season180s,
            seasonCheckoutsHit = seasonCheckoutsHit,
            seasonCheckoutAttempts = seasonCheckoutAttempts,
            seasonHighFinish = seasonHighFinish
        )
    }
}
