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
            val matchCounts = estimateLegsWon(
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
                player1SetsWon = matchCounts.player1SetsWon,
                player2SetsWon = matchCounts.player2SetsWon,
                player1LegsWon = matchCounts.player1LegsWon,
                player2LegsWon = matchCounts.player2LegsWon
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
                player1SetsWon = simResult.player1SetsWon,
                player2SetsWon = simResult.player2SetsWon,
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
        val player1SetsWon: Int,
        val player2SetsWon: Int,
        val player1LegsWon: Int,
        val player2LegsWon: Int
    )

    private data class EstimatedMatchCounts(
        val player1SetsWon: Int,
        val player2SetsWon: Int,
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
                    return MatchSimulationResult(player1Legs, player2Legs, player1Id, 0, 0, player1Legs, player2Legs)
                }
                if (player2Legs >= targetLegs && player2Legs - player1Legs >= 2) {
                    return MatchSimulationResult(player1Legs, player2Legs, player2Id, 0, 0, player1Legs, player2Legs)
                }
                if (player1Legs == maxLegs) {
                    return MatchSimulationResult(player1Legs, player2Legs, player1Id, 0, 0, player1Legs, player2Legs)
                }
                if (player2Legs == maxLegs) {
                    return MatchSimulationResult(player1Legs, player2Legs, player2Id, 0, 0, player1Legs, player2Legs)
                }
            } else {
                if (player1Legs == targetLegs) {
                    return MatchSimulationResult(player1Legs, player2Legs, player1Id, 0, 0, player1Legs, player2Legs)
                }
                if (player2Legs == targetLegs) {
                    return MatchSimulationResult(player1Legs, player2Legs, player2Id, 0, 0, player1Legs, player2Legs)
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
            player1SetsWon = player1Sets,
            player2SetsWon = player2Sets,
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
    ): EstimatedMatchCounts {
        return if (matchDistance.format == MatchFormatType.LEGS) {
            EstimatedMatchCounts(
                player1SetsWon = 0,
                player2SetsWon = 0,
                player1LegsWon = player1Score,
                player2LegsWon = player2Score
            )
        } else {
            val legsPerSet = matchDistance.legsPerSet
            val targetLegsInSet = (legsPerSet / 2) + 1
            val p1Est = player1Score * targetLegsInSet + player2Score * (targetLegsInSet / 2)
            val p2Est = player2Score * targetLegsInSet + player1Score * (targetLegsInSet / 2)
            EstimatedMatchCounts(
                player1SetsWon = player1Score,
                player2SetsWon = player2Score,
                player1LegsWon = maxOf(0, p1Est),
                player2LegsWon = maxOf(0, p2Est)
            )
        }
    }

    private fun generateSimulatedPlayerStats(
        matchId: Long,
        player1Id: Long,
        player2Id: Long,
        skill1: Int,
        skill2: Int,
        careerLevel: Int,
        player1SetsWon: Int,
        player2SetsWon: Int,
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
            setsWon = player1SetsWon,
            setsLost = player2SetsWon,
            legsWon = player1LegsWon,
            legsLost = player2LegsWon,
            totalLegs = totalLegs
        )

        val p2Stats = buildSimulatedStats(
            matchId = matchId,
            playerId = player2Id,
            targetAverage = p2TargetAvg.coerceIn(30.0, 115.0),
            setsWon = player2SetsWon,
            setsLost = player1SetsWon,
            legsWon = player2LegsWon,
            legsLost = player1LegsWon,
            totalLegs = totalLegs
        )

        return listOf(p1Stats, p2Stats)
    }

    private fun buildSimulatedStats(
        matchId: Long,
        playerId: Long,
        targetAverage: Double,
        setsWon: Int,
        setsLost: Int,
        legsWon: Int,
        legsLost: Int,
        totalLegs: Int
    ): MatchPlayerStatsEntity {
        val estDartsPerLeg = ((501.0 / targetAverage) * 3.0).coerceIn(11.0, 45.0)
        val totalDarts = (estDartsPerLeg * totalLegs).toInt().coerceAtLeast(totalLegs * 9)
        val totalPoints = ((totalDarts.toDouble() / 3.0) * targetAverage).toInt().coerceAtLeast(0)
        val threeDartAverage = if (totalDarts > 0) Math.round(((totalPoints.toDouble() / totalDarts) * 3.0) * 100.0) / 100.0 else 0.0

        val f9Offset = random.nextDouble(1.0, 5.0)
        val first9Average = Math.round((threeDartAverage + f9Offset).coerceAtMost(120.0) * 100.0) / 100.0

        val turns = maxOf(1, totalDarts / 3)
        val skillFactor = ((targetAverage - 20.0) / 95.0).coerceIn(0.05, 1.0)
        val count180 = (turns * (0.002 + 0.065 * skillFactor * skillFactor) * random.nextDouble(0.5, 1.5))
            .toInt().coerceIn(0, turns)
        var remainingTurns = (turns - count180).coerceAtLeast(0)
        val count160Plus = (turns * (0.002 + 0.025 * skillFactor * skillFactor) * random.nextDouble(0.5, 1.5))
            .toInt().coerceIn(0, remainingTurns)
        remainingTurns = (remainingTurns - count160Plus).coerceAtLeast(0)
        val count140Plus = (turns * (0.01 + 0.14 * skillFactor * skillFactor) * random.nextDouble(0.7, 1.3))
            .toInt().coerceIn(0, remainingTurns)
        remainingTurns = (remainingTurns - count140Plus).coerceAtLeast(0)
        val count120Plus = (turns * (0.015 + 0.12 * skillFactor) * random.nextDouble(0.7, 1.3))
            .toInt().coerceIn(0, remainingTurns)
        remainingTurns = (remainingTurns - count120Plus).coerceAtLeast(0)
        val count100Plus = (turns * (0.03 + 0.22 * skillFactor) * random.nextDouble(0.8, 1.2))
            .toInt().coerceIn(0, remainingTurns)
        remainingTurns = (remainingTurns - count100Plus).coerceAtLeast(0)
        val count80Plus = (turns * (0.06 + 0.15 * skillFactor) * random.nextDouble(0.8, 1.2))
            .toInt().coerceIn(0, remainingTurns)
        remainingTurns = (remainingTurns - count80Plus).coerceAtLeast(0)
        val count60Plus = (turns * (0.12 + 0.10 * (1.0 - skillFactor * 0.3)) * random.nextDouble(0.8, 1.2))
            .toInt().coerceIn(0, remainingTurns)

        val (bestLegDarts, worstLegDarts) = when {
            legsWon <= 0 -> Pair(null, null)
            legsWon == 1 -> {
                val legDarts = (estDartsPerLeg * random.nextDouble(0.85, 1.15)).toInt().coerceAtLeast(9)
                Pair(legDarts, legDarts)
            }
            else -> {
                val best = (estDartsPerLeg * random.nextDouble(0.65, 0.92)).toInt().coerceAtLeast(9)
                val worst = (estDartsPerLeg * random.nextDouble(1.05, 1.40)).toInt().coerceAtLeast(best)
                Pair(best, worst)
            }
        }

        val dartsTill100 = (totalDarts * random.nextDouble(0.75, 0.88)).toInt().coerceIn(0, totalDarts)
        val dartsTill170 = (dartsTill100 * random.nextDouble(0.76, 0.88)).toInt().coerceIn(0, dartsTill100)
        val scoringAvg170 = (threeDartAverage + random.nextDouble(1.0, 5.0)).coerceAtMost(120.0)
        val scoringAvg100 = (threeDartAverage + random.nextDouble(0.5, 3.5)).coerceAtMost(scoringAvg170)
        val rawPointsTill170 = ((dartsTill170.toDouble() / 3.0) * scoringAvg170).toInt().coerceIn(0, totalPoints)
        val pointsTill100 = ((dartsTill100.toDouble() / 3.0) * scoringAvg100).toInt().coerceIn(0, totalPoints)
        val pointsTill170 = rawPointsTill170.coerceAtMost(pointsTill100)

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
            checkoutsHit = checkoutsHit,
            setsWon = setsWon,
            setsLost = setsLost,
            legsWon = legsWon,
            legsLost = legsLost,
            bestLegDarts = bestLegDarts,
            worstLegDarts = worstLegDarts,
            pointsTill170 = pointsTill170,
            dartsTill170 = dartsTill170,
            pointsTill100 = pointsTill100,
            dartsTill100 = dartsTill100,
            count60Plus = count60Plus,
            count80Plus = count80Plus,
            count120Plus = count120Plus,
            count160Plus = count160Plus
        )
    }
}
