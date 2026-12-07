package com.walkon.app.domain.usecase

import com.walkon.app.data.db.Career
import com.walkon.app.data.db.CareerRepository
import com.walkon.app.data.db.MatchPlayerStatsEntity
import com.walkon.app.data.db.PlayerRepository
import com.walkon.app.data.db.SeasonRepository
import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.data.db.TournamentRepository
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.MatchDistancePreset
import com.walkon.app.domain.enums.MatchFormatType
import com.walkon.app.domain.enums.SkillLevel
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.match.BotThrowGenerator
import com.walkon.app.domain.match.MatchEngine
import com.walkon.app.domain.match.MatchPhase
import com.walkon.app.domain.match.MatchState
import com.walkon.app.domain.match.PlayerMatchStats
import com.walkon.app.domain.model.MatchDistance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * Central domain UseCase serving as Single Source of Truth for match completion and simulation.
 * Manages live match completion, debug-winner completion, single match simulation (CPU or User),
 * and batch CPU match simulation for active tournament rounds.
 */
class CompleteMatchUseCase(
    private val tournamentRepository: TournamentRepository,
    private val playerRepository: PlayerRepository,
    private val advanceTournamentRoundUseCase: AdvanceTournamentRoundUseCase,
    private val seasonRepository: SeasonRepository,
    private val careerRepository: CareerRepository,
    private val random: Random = Random.Default
) {

    /**
     * Completes a live match with final scores and player statistics in an atomic transaction.
     * Validates scores against the match format and distance rules.
     *
     * @param matchId The ID of the match to complete.
     * @param player1Score The leg or set score for player 1.
     * @param player2Score The leg or set score for player 2.
     * @param stats Aggregated player statistics for both participants.
     */
    suspend fun completeLiveMatch(
        matchId: Long,
        player1Score: Int,
        player2Score: Int,
        stats: List<MatchPlayerStatsEntity>
    ) = withContext(Dispatchers.IO) {
        tournamentRepository.runInTransaction {
            val match = tournamentRepository.getMatchById(matchId)
            check(!match.isCompleted) { "Match $matchId ist bereits abgeschlossen" }

            val tournament = tournamentRepository.getTournamentById(match.tournamentId)
            val preset = getCareerMatchDistancePreset(tournament.seasonId)

            val event = TournamentEvent.valueOf(tournament.type)
            val allMatches = tournamentRepository.getMatchesListForTournament(match.tournamentId)
            val totalQualifierRounds = if (event.isQualifier) QualificationHelper.getRoundSequenceKeys(event, allMatches).size else null
            val matchDistance = event.getMatchDistanceByRoundKey(match.round, preset, totalQualifierRounds)

            val validationError = MatchScoreValidator.validateMatchScore(
                player1Score = player1Score,
                player2Score = player2Score,
                matchDistance = matchDistance
            )
            require(validationError == null) {
                "Ungültiges Live-Match-Ergebnis ($player1Score:$player2Score) für Match $matchId: $validationError"
            }

            val winnerId = if (player1Score > player2Score) match.player1Id else match.player2Id
            val updatedMatch = match.copy(
                player1Score = player1Score,
                player2Score = player2Score,
                winnerId = winnerId,
                isCompleted = true,
                completedAt = System.currentTimeMillis()
            )

            tournamentRepository.updateMatch(updatedMatch)
            tournamentRepository.saveMatchPlayerStats(stats)
            advanceTournamentRoundUseCase.propagateWinnerOnMatchCompleted(updatedMatch)
        }
    }

    /**
     * Completes a user match in debug mode with a preset winner determination.
     *
     * @param matchId The ID of the match to complete.
     * @param userWins `true` if the human user should win, `false` if the opponent wins.
     * @return `true` if the match was updated.
     */
    suspend fun completeWithPresetWinner(matchId: Long, userWins: Boolean): Boolean = withContext(Dispatchers.IO) {
        tournamentRepository.runInTransaction {
            val match = tournamentRepository.getMatchById(matchId)
            check(!match.isCompleted) { "Match $matchId ist bereits abgeschlossen" }

            val tournament = tournamentRepository.getTournamentById(match.tournamentId)
            val preset = getCareerMatchDistancePreset(tournament.seasonId)
            val event = TournamentEvent.valueOf(tournament.type)
            val allMatches = tournamentRepository.getMatchesListForTournament(match.tournamentId)
            val totalQualifierRounds = if (event.isQualifier) QualificationHelper.getRoundSequenceKeys(event, allMatches).size else null
            val matchDistance = event.getMatchDistanceByRoundKey(match.round, preset, totalQualifierRounds)

            val isPlayer1User = (match.player1Id == USER_ID)
            val isPlayer1Winner = if (isPlayer1User) userWins else !userWins
            val targetWinnerId = if (isPlayer1Winner) match.player1Id else match.player2Id

            val career = getCareerForSeason(tournament.seasonId)
            val skill1 = getPlayerSkill(match.player1Id)
            val skill2 = getPlayerSkill(match.player2Id)

            var successfulState: MatchState? = null
            var attempt = 0

            while (attempt < MAX_PRESET_SIMULATION_ATTEMPTS) {
                attempt++
                val boostTarget = attempt > FORM_BOOST_ATTEMPT_THRESHOLD
                val form1Raw = BotThrowGenerator.rollDailyFormFactor(random)
                val form2Raw = BotThrowGenerator.rollDailyFormFactor(random)
                val form1 = if (boostTarget && match.player1Id == targetWinnerId) BOOSTED_FORM_FACTOR else form1Raw
                val form2 = if (boostTarget && match.player2Id == targetWinnerId) BOOSTED_FORM_FACTOR else form2Raw

                val starterId = if (random.nextBoolean()) match.player1Id else match.player2Id

                val finalState = simulateMatchWithEngine(
                    match = match,
                    matchDistance = matchDistance,
                    careerLevel = career.level,
                    skill1 = skill1,
                    skill2 = skill2,
                    form1 = form1,
                    form2 = form2,
                    starterId = starterId,
                    random = random
                )

                successfulState = finalState
                if (finalState.winnerId == targetWinnerId) {
                    break
                }
            }

            val finalState = checkNotNull(successfulState) { "Simulation erzeugte keinen gültigen MatchState" }
            val isLegFormat = matchDistance.format == MatchFormatType.LEGS

            val (player1Score, player2Score, winnerId) = if (finalState.winnerId == targetWinnerId) {
                val p1Score = if (isLegFormat) finalState.player1Stats.legsWon else finalState.player1Stats.setsWon
                val p2Score = if (isLegFormat) finalState.player2Stats.legsWon else finalState.player2Stats.setsWon
                Triple(p1Score, p2Score, targetWinnerId)
            } else {
                MatchScoreValidator.generateScoresForWinner(
                    isPlayer1Winner = isPlayer1Winner,
                    player1Id = match.player1Id,
                    player2Id = match.player2Id,
                    matchDistance = matchDistance
                )
            }

            val updatedMatch = match.copy(
                player1Score = player1Score,
                player2Score = player2Score,
                winnerId = winnerId,
                isCompleted = true,
                completedAt = System.currentTimeMillis()
            )

            tournamentRepository.updateMatch(updatedMatch)

            val p1Entity = mapToEntity(updatedMatch.id, finalState.player1Stats, finalState.player2Stats)
            val p2Entity = mapToEntity(updatedMatch.id, finalState.player2Stats, finalState.player1Stats)
            tournamentRepository.saveMatchPlayerStats(listOf(p1Entity, p2Entity))

            advanceTournamentRoundUseCase.propagateWinnerOnMatchCompleted(updatedMatch)
            true
        }
    }

    /**
     * Simulates a single match (legs or sets based on match format).
     *
     * @param match The [TournamentMatch] instance to simulate.
     * @param includeUserMatches Whether to include matches involving [USER_ID]. If `false`, user matches are skipped.
     * @return The updated and completed [TournamentMatch].
     */
    suspend fun simulateMatch(match: TournamentMatch, includeUserMatches: Boolean = false): TournamentMatch = withContext(Dispatchers.IO) {
        if (match.isCompleted) {
            return@withContext match
        }

        if (!includeUserMatches && (match.player1Id == USER_ID || match.player2Id == USER_ID)) {
            return@withContext match
        }

        require(hasRealPlayers(match)) { "Match ${match.id} enthält unaufgelöste Platzhalter-IDs" }

        tournamentRepository.runInTransaction {
            val tournament = tournamentRepository.getTournamentById(match.tournamentId)
            val preset = getCareerMatchDistancePreset(tournament.seasonId)
            val event = TournamentEvent.valueOf(tournament.type)
            val allMatches = tournamentRepository.getMatchesListForTournament(match.tournamentId)
            val totalQualifierRounds = if (event.isQualifier) QualificationHelper.getRoundSequenceKeys(event, allMatches).size else null
            val matchDistance = event.getMatchDistanceByRoundKey(match.round, preset, totalQualifierRounds)

            val career = getCareerForSeason(tournament.seasonId)
            val skill1 = getPlayerSkill(match.player1Id)
            val skill2 = getPlayerSkill(match.player2Id)

            val form1 = BotThrowGenerator.rollDailyFormFactor(random)
            val form2 = BotThrowGenerator.rollDailyFormFactor(random)
            val starterId = if (random.nextBoolean()) match.player1Id else match.player2Id

            val finalState = simulateMatchWithEngine(
                match = match,
                matchDistance = matchDistance,
                careerLevel = career.level,
                skill1 = skill1,
                skill2 = skill2,
                form1 = form1,
                form2 = form2,
                starterId = starterId,
                random = random
            )

            val winnerId = checkNotNull(finalState.winnerId)
            val isLegFormat = matchDistance.format == MatchFormatType.LEGS
            val player1Score = if (isLegFormat) finalState.player1Stats.legsWon else finalState.player1Stats.setsWon
            val player2Score = if (isLegFormat) finalState.player2Stats.legsWon else finalState.player2Stats.setsWon

            val updatedMatch = match.copy(
                player1Score = player1Score,
                player2Score = player2Score,
                winnerId = winnerId,
                isCompleted = true,
                completedAt = System.currentTimeMillis()
            )

            tournamentRepository.updateMatch(updatedMatch)

            val p1Entity = mapToEntity(updatedMatch.id, finalState.player1Stats, finalState.player2Stats)
            val p2Entity = mapToEntity(updatedMatch.id, finalState.player2Stats, finalState.player1Stats)
            tournamentRepository.saveMatchPlayerStats(listOf(p1Entity, p2Entity))

            advanceTournamentRoundUseCase.propagateWinnerOnMatchCompleted(updatedMatch)
            updatedMatch
        }
    }

    /**
     * Simulates all open CPU matches in the current active round for the given tournament.
     *
     * @param tournamentId The ID of the tournament.
     * @param stopAtUserMatch If `true`, stops simulation upon encountering the first open playable user match.
     * @return List of all tournament matches after simulating CPU matches in the active round.
     */
    suspend fun simulateAllOpenCpuMatches(
        tournamentId: Long,
        stopAtUserMatch: Boolean = false
    ): List<TournamentMatch> = withContext(Dispatchers.IO) {
        tournamentRepository.runInTransaction {
            val matches = tournamentRepository.getMatchesListForTournament(tournamentId)
            val activeRoundKey = advanceTournamentRoundUseCase.evaluateTournamentState(tournamentId)?.activeRoundKey
                ?: return@runInTransaction matches

            val activeRoundMatches = matches
                .filter { it.round == activeRoundKey }
                .sortedBy { it.matchIndex }

            for (match in activeRoundMatches) {
                if (!match.isCompleted) {
                    if (stopAtUserMatch &&
                        (match.player1Id == USER_ID || match.player2Id == USER_ID) &&
                        hasRealPlayers(match)
                    ) {
                        break
                    }
                    if (match.player1Id > 0L && match.player2Id > 0L) {
                        simulateMatch(match)
                    }
                }
            }
            tournamentRepository.getMatchesListForTournament(tournamentId)
        }
    }

    private fun simulateMatchWithEngine(
        match: TournamentMatch,
        matchDistance: MatchDistance,
        careerLevel: Int,
        skill1: Int,
        skill2: Int,
        form1: Double,
        form2: Double,
        starterId: Long,
        random: Random
    ): MatchState {
        val engine = MatchEngine()
        engine.startMatchWithStarter(
            player1Id = match.player1Id,
            player2Id = match.player2Id,
            starterPlayerId = starterId,
            matchDistance = matchDistance
        )

        while (engine.state.value.phase == MatchPhase.IN_PROGRESS) {
            val state = engine.state.value
            val activeStats = state.activePlayerStats
            val activeId = activeStats.playerId
            val (isSetDart, isMatchDart) = state.isActivePlayerOnSetOrMatchDart()
            val skill = if (activeId == match.player1Id) skill1 else skill2
            val formFactor = if (activeId == match.player1Id) form1 else form2

            val plan = BotThrowGenerator.generateTurn(
                remainingScore = activeStats.remainingScore,
                hasDoubledIn = activeStats.hasDoubledIn,
                format = matchDistance.format,
                careerLevel = careerLevel,
                cpuSkill = skill,
                dailyFormFactor = formFactor,
                isSetDart = isSetDart,
                isMatchDart = isMatchDart,
                random = random
            )
            engine.commitTurn(plan.darts, plan.checkoutDartsInTurn)
        }
        return engine.state.value
    }

    private fun mapToEntity(
        matchId: Long,
        stats: PlayerMatchStats,
        opponentStats: PlayerMatchStats
    ): MatchPlayerStatsEntity {
        return MatchPlayerStatsEntity(
            matchId = matchId,
            playerId = stats.playerId,
            threeDartAverage = stats.threeDartAverage,
            first9Average = stats.first9Average,
            totalPointsScored = stats.totalPointsScored,
            totalDartsThrown = stats.totalDartsThrown,
            count100Plus = stats.count100Plus,
            count140Plus = stats.count140Plus,
            count180 = stats.count180,
            highFinish = stats.highFinish,
            checkoutAttempts = stats.checkoutAttempts,
            checkoutsHit = stats.checkoutsHit,
            setsWon = stats.setsWon,
            setsLost = opponentStats.setsWon,
            legsWon = stats.totalLegsWon,
            legsLost = stats.totalLegsLost,
            bestLegDarts = stats.bestLegDarts,
            worstLegDarts = stats.worstLegDarts,
            pointsTill170 = stats.pointsTill170,
            dartsTill170 = stats.dartsTill170,
            pointsTill100 = stats.pointsTill100,
            dartsTill100 = stats.dartsTill100,
            count60Plus = stats.count60Plus,
            count80Plus = stats.count80Plus,
            count120Plus = stats.count120Plus,
            count160Plus = stats.count160Plus
        )
    }

    /**
     * Retrieves and validates the skill level for a given player ID.
     *
     * @param playerId The ID of the player.
     * @return The validated skill integer value (1..10).
     */
    private suspend fun getPlayerSkill(playerId: Long): Int {
        if (playerId == USER_ID) {
            return SkillLevel.DEFAULT.value
        }
        val player = playerRepository.getPlayerById(playerId)
        return SkillLevel.fromValue(player.skill).value
    }

    private fun hasRealPlayers(match: TournamentMatch): Boolean {
        val isPlayer1Real = match.player1Id > 0L || match.player1Id == USER_ID
        val isPlayer2Real = match.player2Id > 0L || match.player2Id == USER_ID
        return isPlayer1Real && isPlayer2Real
    }

    private suspend fun getCareerForSeason(seasonId: Long): Career {
        val season = seasonRepository.getSeasonById(seasonId)
        val careerWithProfile = careerRepository.getCareerById(season.careerId)
        return careerWithProfile.career
    }

    private suspend fun getCareerMatchDistancePreset(seasonId: Long): MatchDistancePreset {
        val career = getCareerForSeason(seasonId)
        return MatchDistancePreset.fromName(career.matchDistancePreset)
    }

    private companion object {
        private const val MAX_PRESET_SIMULATION_ATTEMPTS = 50
        private const val FORM_BOOST_ATTEMPT_THRESHOLD = 30
        private const val BOOSTED_FORM_FACTOR = 0.5
    }
}