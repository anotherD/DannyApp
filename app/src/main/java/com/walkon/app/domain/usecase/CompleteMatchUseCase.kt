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
import com.walkon.app.domain.model.MatchDistance
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

/**
 * Central domain UseCase serving as Single Source of Truth for match completion and simulation.
 * Manages manual match completion, debug-winner completion, single match simulation (CPU or User),
 * and batch CPU match simulation for active tournament rounds.
 */
sealed interface ManualScoreResult {
    object Success : ManualScoreResult
    data class ValidationError(val error: ScoreValidationError) : ManualScoreResult
}

/**
 * Central domain UseCase serving as Single Source of Truth for match completion and simulation.
 * Manages manual match completion, debug-winner completion, single match simulation (CPU or User),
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
     * Completes a match with manually entered scores.
     * Validates scores against the match format and distance rules.
     *
     * @param matchId The ID of the match to complete.
     * @param player1Score The leg or set score for player 1.
     * @param player2Score The leg or set score for player 2.
     * @return [ManualScoreResult.Success] if completed successfully, or [ManualScoreResult.ValidationError] if invalid.
     */
    suspend fun completeManualMatch(matchId: Long, player1Score: Int, player2Score: Int): ManualScoreResult = withContext(Dispatchers.IO) {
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

            if (validationError != null) {
                return@runInTransaction ManualScoreResult.ValidationError(validationError)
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
            advanceTournamentRoundUseCase.propagateWinnerOnMatchCompleted(updatedMatch)
            ManualScoreResult.Success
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

            val (player1Score, player2Score, winnerId) = MatchScoreValidator.generateScoresForWinner(
                isPlayer1Winner = isPlayer1Winner,
                player1Id = match.player1Id,
                player2Id = match.player2Id,
                matchDistance = matchDistance
            )

            val updatedMatch = match.copy(
                player1Score = player1Score,
                player2Score = player2Score,
                winnerId = winnerId,
                isCompleted = true,
                completedAt = System.currentTimeMillis()
            )

            tournamentRepository.updateMatch(updatedMatch)

            val career = getCareerForSeason(tournament.seasonId)
            val skill1 = getPlayerSkill(match.player1Id)
            val skill2 = getPlayerSkill(match.player2Id)
            val (player1LegsWon, player2LegsWon) = estimateLegsWon(
                player1Score = player1Score,
                player2Score = player2Score,
                matchDistance = matchDistance
            )
            val statsEntities = generateSimulatedPlayerStats(
                matchId = updatedMatch.id,
                player1Id = match.player1Id,
                player2Id = match.player2Id,
                skill1 = skill1,
                skill2 = skill2,
                careerLevel = career.level,
                player1LegsWon = player1LegsWon,
                player2LegsWon = player2LegsWon
            )
            tournamentRepository.saveMatchPlayerStats(statsEntities)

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

            val skill1 = getPlayerSkill(match.player1Id)
            val skill2 = getPlayerSkill(match.player2Id)

            val player1WinProbability = skill1.toDouble() / (skill1 + skill2)

            val simResult = when (matchDistance.format) {
                MatchFormatType.LEGS -> simulateLegsMatch(
                    matchDistance = matchDistance,
                    player1WinProbability = player1WinProbability,
                    player1Id = match.player1Id,
                    player2Id = match.player2Id
                )
                MatchFormatType.SETS_BEST_OF_5_LEGS,
                MatchFormatType.SETS_BEST_OF_3_LEGS,
                MatchFormatType.SETS_DOUBLE_IN_OUT -> simulateSetsMatch(
                    matchDistance = matchDistance,
                    player1WinProbability = player1WinProbability,
                    player1Id = match.player1Id,
                    player2Id = match.player2Id
                )
            }

            val updatedMatch = match.copy(
                player1Score = simResult.player1Score,
                player2Score = simResult.player2Score,
                winnerId = simResult.winnerId,
                isCompleted = true,
                completedAt = System.currentTimeMillis()
            )

            tournamentRepository.updateMatch(updatedMatch)

            val career = getCareerForSeason(tournament.seasonId)
            val statsEntities = generateSimulatedPlayerStats(
                matchId = updatedMatch.id,
                player1Id = match.player1Id,
                player2Id = match.player2Id,
                skill1 = skill1,
                skill2 = skill2,
                careerLevel = career.level,
                player1LegsWon = simResult.player1LegsWon,
                player2LegsWon = simResult.player2LegsWon
            )
            tournamentRepository.saveMatchPlayerStats(statsEntities)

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

    private data class MatchSimulationResult(
        val player1Score: Int,
        val player2Score: Int,
        val winnerId: Long,
        val player1LegsWon: Int,
        val player2LegsWon: Int
    )

    private fun simulateLegsMatch(
        matchDistance: MatchDistance,
        player1WinProbability: Double,
        player1Id: Long,
        player2Id: Long,
        random: Random = this.random
    ): MatchSimulationResult {
        val targetLegs = (matchDistance.bestOf / 2) + 1
        var player1Legs = 0
        var player2Legs = 0

        while (true) {
            val player1WinsLeg = random.nextDouble() < player1WinProbability
            if (player1WinsLeg) player1Legs++ else player2Legs++

            if (matchDistance.twoClearLegsRule) {
                val maxLegs = targetLegs + 3
                if (player1Legs >= targetLegs && player1Legs - player2Legs >= 2) {
                    return MatchSimulationResult(player1Legs, player2Legs, player1Id, player1Legs, player2Legs)
                }
                if (player2Legs >= targetLegs && player2Legs - player1Legs >= 2) {
                    return MatchSimulationResult(player1Legs, player2Legs, player2Id, player1Legs, player2Legs)
                }
                if (player1Legs == maxLegs) {
                    return MatchSimulationResult(player1Legs, player2Legs, player1Id, player1Legs, player2Legs)
                }
                if (player2Legs == maxLegs) {
                    return MatchSimulationResult(player1Legs, player2Legs, player2Id, player1Legs, player2Legs)
                }
            } else {
                if (player1Legs == targetLegs) {
                    return MatchSimulationResult(player1Legs, player2Legs, player1Id, player1Legs, player2Legs)
                }
                if (player2Legs == targetLegs) {
                    return MatchSimulationResult(player1Legs, player2Legs, player2Id, player1Legs, player2Legs)
                }
            }
        }
    }

    private fun simulateSetsMatch(
        matchDistance: MatchDistance,
        player1WinProbability: Double,
        player1Id: Long,
        player2Id: Long,
        random: Random = this.random
    ): MatchSimulationResult {
        val targetSets = (matchDistance.bestOf / 2) + 1
        val legsPerSet = matchDistance.legsPerSet
        var player1Sets = 0
        var player2Sets = 0
        var player1TotalLegs = 0
        var player2TotalLegs = 0

        while (player1Sets < targetSets && player2Sets < targetSets) {
            val isDecidingSet = (player1Sets == targetSets - 1 && player2Sets == targetSets - 1 && matchDistance.twoClearLegsRule)
            val targetLegsInSet = (legsPerSet / 2) + 1
            var player1Legs = 0
            var player2Legs = 0

            var setWonByPlayer1 = false
            var setEnded = false

            while (!setEnded) {
                val player1WinsLeg = random.nextDouble() < player1WinProbability
                if (player1WinsLeg) {
                    player1Legs++
                    player1TotalLegs++
                } else {
                    player2Legs++
                    player2TotalLegs++
                }

                if (isDecidingSet) {
                    val maxLegs = targetLegsInSet + 3
                    if (player1Legs >= targetLegsInSet && player1Legs - player2Legs >= 2) {
                        setWonByPlayer1 = true
                        setEnded = true
                    } else if (player2Legs >= targetLegsInSet && player2Legs - player1Legs >= 2) {
                        setWonByPlayer1 = false
                        setEnded = true
                    } else if (player1Legs == maxLegs) {
                        setWonByPlayer1 = true
                        setEnded = true
                    } else if (player2Legs == maxLegs) {
                        setWonByPlayer1 = false
                        setEnded = true
                    }
                } else {
                    if (player1Legs == targetLegsInSet) {
                        setWonByPlayer1 = true
                        setEnded = true
                    } else if (player2Legs == targetLegsInSet) {
                        setWonByPlayer1 = false
                        setEnded = true
                    }
                }
            }

            if (setWonByPlayer1) player1Sets++ else player2Sets++
        }

        val winnerId = if (player1Sets == targetSets) player1Id else player2Id
        return MatchSimulationResult(
            player1Score = player1Sets,
            player2Score = player2Sets,
            winnerId = winnerId,
            player1LegsWon = player1TotalLegs,
            player2LegsWon = player2TotalLegs
        )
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

    private fun estimateLegsWon(
        player1Score: Int,
        player2Score: Int,
        matchDistance: MatchDistance
    ): Pair<Int, Int> {
        return if (matchDistance.format == MatchFormatType.LEGS) {
            Pair(player1Score, player2Score)
        } else {
            val legsPerSet = matchDistance.legsPerSet
            val targetLegsInSet = (legsPerSet / 2) + 1
            val p1Est = player1Score * targetLegsInSet + player2Score * (targetLegsInSet / 2)
            val p2Est = player2Score * targetLegsInSet + player1Score * (targetLegsInSet / 2)
            Pair(maxOf(0, p1Est), maxOf(0, p2Est))
        }
    }

    private fun generateSimulatedPlayerStats(
        matchId: Long,
        player1Id: Long,
        player2Id: Long,
        skill1: Int,
        skill2: Int,
        careerLevel: Int,
        player1LegsWon: Int,
        player2LegsWon: Int
    ): List<MatchPlayerStatsEntity> {
        val totalLegs = maxOf(1, player1LegsWon + player2LegsWon)
        val baseTargetAvg = 22.0 + careerLevel * 3.0

        val p1TargetAvg = baseTargetAvg + (skill1 - SkillLevel.DEFAULT.value) * 1.5 + random.nextDouble(-2.0, 2.0)
        val p2TargetAvg = baseTargetAvg + (skill2 - SkillLevel.DEFAULT.value) * 1.5 + random.nextDouble(-2.0, 2.0)

        val p1Stats = buildSimulatedStats(
            matchId = matchId,
            playerId = player1Id,
            targetAverage = p1TargetAvg.coerceIn(30.0, 115.0),
            legsWon = player1LegsWon,
            totalLegs = totalLegs
        )

        val p2Stats = buildSimulatedStats(
            matchId = matchId,
            playerId = player2Id,
            targetAverage = p2TargetAvg.coerceIn(30.0, 115.0),
            legsWon = player2LegsWon,
            totalLegs = totalLegs
        )

        return listOf(p1Stats, p2Stats)
    }

    private fun buildSimulatedStats(
        matchId: Long,
        playerId: Long,
        targetAverage: Double,
        legsWon: Int,
        totalLegs: Int
    ): MatchPlayerStatsEntity {
        val estDartsPerLeg = ((501.0 / targetAverage) * 3.0).coerceIn(11.0, 45.0)
        val totalDarts = (estDartsPerLeg * totalLegs).toInt().coerceAtLeast(totalLegs * 9)
        val totalPoints = ((totalDarts.toDouble() / 3.0) * targetAverage).toInt().coerceAtLeast(0)
        val threeDartAverage = if (totalDarts > 0) Math.round(((totalPoints.toDouble() / totalDarts) * 3.0) * 100.0) / 100.0 else 0.0

        val f9Offset = random.nextDouble(1.0, 5.0)
        val first9Average = Math.round((threeDartAverage + f9Offset).coerceAtMost(120.0) * 100.0) / 100.0

        val turns = totalDarts / 3
        val count180 = (turns * (targetAverage / 1000.0) * random.nextDouble(0.5, 1.5)).toInt()
        val count140Plus = (turns * (targetAverage / 250.0) * random.nextDouble(0.7, 1.3)).toInt().coerceAtLeast(count180)
        val count100Plus = (turns * (targetAverage / 120.0) * random.nextDouble(0.8, 1.2)).toInt().coerceAtLeast(count140Plus)

        val highFinish = if (legsWon > 0) {
            val maxFinishProb = (targetAverage / 100.0).coerceIn(0.1, 0.9)
            if (random.nextDouble() < maxFinishProb) {
                random.nextInt(40, 171)
            } else {
                random.nextInt(16, 80)
            }
        } else {
            0
        }

        val checkoutsHit = legsWon
        val estCheckoutPct = (targetAverage * 0.4).coerceIn(15.0, 60.0) / 100.0
        val baseAttempts = if (estCheckoutPct > 0.0) (checkoutsHit / estCheckoutPct).toInt() else checkoutsHit
        val checkoutAttempts = maxOf(checkoutsHit, baseAttempts + random.nextInt(0, maxOf(1, totalLegs)))

        return MatchPlayerStatsEntity(
            matchId = matchId,
            playerId = playerId,
            threeDartAverage = threeDartAverage,
            first9Average = first9Average,
            totalPointsScored = totalPoints,
            totalDartsThrown = totalDarts,
            count100Plus = count100Plus,
            count140Plus = count140Plus,
            count180 = count180,
            highFinish = highFinish,
            checkoutAttempts = checkoutAttempts,
            checkoutsHit = checkoutsHit
        )
    }
}
