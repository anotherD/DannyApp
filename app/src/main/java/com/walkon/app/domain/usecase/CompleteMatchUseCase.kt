package com.walkon.app.domain.usecase

import com.walkon.app.data.SettingsManager
import com.walkon.app.data.db.Career
import com.walkon.app.data.db.CareerRepository
import com.walkon.app.data.db.MatchPlayerStatsEntity
import com.walkon.app.data.db.MatchThrowEntity
import com.walkon.app.data.db.PlayerRepository
import com.walkon.app.data.db.SeasonRepository
import com.walkon.app.data.db.Tournament
import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.data.db.TournamentRepository
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.MatchDistancePreset
import com.walkon.app.domain.enums.MatchFormatType
import com.walkon.app.domain.enums.SkillLevel
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.domain.match.BotThrowGenerator
import com.walkon.app.domain.match.CommittedDartRecord
import com.walkon.app.domain.match.MatchEngine
import com.walkon.app.domain.match.MatchPhase
import com.walkon.app.domain.match.MatchState
import com.walkon.app.domain.match.PlayerMatchStats
import com.walkon.app.domain.model.MatchDistance
import com.walkon.app.domain.strategy.TournamentRuleStrategyRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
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
    private val settingsManager: SettingsManager,
    private val random: Random = Random.Default,
    private val autoBackupTrigger: AutoBackupTrigger? = null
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
        stats: List<MatchPlayerStatsEntity>,
        durationMillis: Long = 0L
    ) = withContext(Dispatchers.IO) {
        require(durationMillis >= 0L) { "Duration millis cannot be negative, got $durationMillis" }
        tournamentRepository.runInTransaction {
            val match = tournamentRepository.getMatchById(matchId)
            check(!match.isCompleted) { "Match $matchId ist bereits abgeschlossen" }

            val tournament = tournamentRepository.getTournamentById(match.tournamentId)
            val preset = getCareerMatchDistancePreset(tournament.seasonId)
            val eventRules = seasonRepository.getEventRulesForSeason(tournament.seasonId)

            val event = TournamentEvent.valueOf(tournament.type)
            val allMatches = tournamentRepository.getMatchesListForTournament(match.tournamentId)
            val totalQualifierRounds = if (event.isQualifier) QualificationHelper.getRoundSequenceKeys(event, allMatches).size else null
            val matchDistance = event.getMatchDistanceByRoundKey(match.round, preset, totalQualifierRounds, eventRulesOverride = eventRules)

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
                completedAt = System.currentTimeMillis(),
                durationMillis = durationMillis
            )

            tournamentRepository.updateMatch(updatedMatch)
            tournamentRepository.saveMatchPlayerStats(stats)
            advanceTournamentRoundUseCase.propagateWinnerOnMatchCompleted(updatedMatch)
        }
        autoBackupTrigger?.triggerAutoBackup("match")
    }

    /**
     * Completes a user match in debug mode with a preset winner determination.
     *
     * @param matchId The ID of the match to complete.
     * @param userWins `true` if the human user should win, `false` if the opponent wins.
     * @return `true` if the match was updated.
     */
    suspend fun completeWithPresetWinner(matchId: Long, userWins: Boolean): Boolean = withContext(Dispatchers.IO) {
        var isUserMatch = false
        val updated = tournamentRepository.runInTransaction {
            val match = tournamentRepository.getMatchById(matchId)
            check(!match.isCompleted) { "Match $matchId ist bereits abgeschlossen" }
            isUserMatch = (match.player1Id == USER_ID || match.player2Id == USER_ID)

            val tournament = tournamentRepository.getTournamentById(match.tournamentId)
            val preset = getCareerMatchDistancePreset(tournament.seasonId)
            val eventRules = seasonRepository.getEventRulesForSeason(tournament.seasonId)
            val event = TournamentEvent.valueOf(tournament.type)
            val allMatches = tournamentRepository.getMatchesListForTournament(match.tournamentId)
            val totalQualifierRounds = if (event.isQualifier) QualificationHelper.getRoundSequenceKeys(event, allMatches).size else null
            val matchDistance = event.getMatchDistanceByRoundKey(match.round, preset, totalQualifierRounds, eventRulesOverride = eventRules)

            val isPlayer1User = (match.player1Id == USER_ID)
            val isPlayer1Winner = if (isPlayer1User) userWins else !userWins
            val targetWinnerId = if (isPlayer1Winner) match.player1Id else match.player2Id

            val career = getCareerForSeason(tournament.seasonId)
            val skill1 = getPlayerSkill(match.player1Id)
            val skill2 = getPlayerSkill(match.player2Id)

            var successfulState: MatchState? = null
            var successfulThrows: List<CommittedDartRecord> = emptyList()
            var attempt = 0

            while (attempt < MAX_PRESET_SIMULATION_ATTEMPTS) {
                attempt++
                val boostTarget = attempt > FORM_BOOST_ATTEMPT_THRESHOLD
                val form1Raw = BotThrowGenerator.rollDailyFormFactor(random)
                val form2Raw = BotThrowGenerator.rollDailyFormFactor(random)
                val form1 = if (boostTarget && match.player1Id == targetWinnerId) BOOSTED_FORM_FACTOR else form1Raw
                val form2 = if (boostTarget && match.player2Id == targetWinnerId) BOOSTED_FORM_FACTOR else form2Raw

                val starterId = if (random.nextBoolean()) match.player1Id else match.player2Id

                val (finalState, committedThrows) = simulateMatchWithEngine(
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
                successfulThrows = committedThrows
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

            val completedAt = resolveSimulatedCompletedAt(tournament)
            val durationMillis = if (isUserMatch) {
                (finalState.player1Stats.totalDartsThrown + finalState.player2Stats.totalDartsThrown) * 8_000L
            } else {
                0L
            }

            val updatedMatch = match.copy(
                player1Score = player1Score,
                player2Score = player2Score,
                winnerId = winnerId,
                isCompleted = true,
                completedAt = completedAt,
                durationMillis = durationMillis
            )

            tournamentRepository.updateMatch(updatedMatch)

            if (isUserMatch && successfulThrows.isNotEmpty()) {
                val throwEntities = successfulThrows.map { record ->
                    MatchThrowEntity(
                        matchId = updatedMatch.id,
                        playerId = record.playerId,
                        setNumber = record.setNumber,
                        legNumber = record.legNumber,
                        turnIndex = record.turnIndex,
                        dartIndex = record.dartIndex,
                        sector = record.sector,
                        score = record.score,
                        hitX = record.hitX,
                        hitY = record.hitY,
                        remainingBefore = record.remainingBefore,
                        remainingAfter = record.remainingAfter,
                        isBust = record.isBust,
                        isCheckout = record.isCheckout,
                        isCheckoutAttempt = record.isCheckoutAttempt,
                        isLegStarter = record.isLegStarter,
                        createdAt = completedAt
                    )
                }
                tournamentRepository.appendMatchThrows(throwEntities)
            }

            val p1Entity = mapToEntity(updatedMatch.id, finalState.player1Stats, finalState.player2Stats)
            val p2Entity = mapToEntity(updatedMatch.id, finalState.player2Stats, finalState.player1Stats)
            tournamentRepository.saveMatchPlayerStats(listOf(p1Entity, p2Entity))

            advanceTournamentRoundUseCase.propagateWinnerOnMatchCompleted(updatedMatch)
            true
        }
        if (updated && isUserMatch) {
            autoBackupTrigger?.triggerAutoBackup("match")
        }
        updated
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
            val eventRules = seasonRepository.getEventRulesForSeason(tournament.seasonId)
            val event = TournamentEvent.valueOf(tournament.type)
            val allMatches = tournamentRepository.getMatchesListForTournament(match.tournamentId)
            val totalQualifierRounds = if (event.isQualifier) QualificationHelper.getRoundSequenceKeys(event, allMatches).size else null
            val matchDistance = event.getMatchDistanceByRoundKey(match.round, preset, totalQualifierRounds, eventRulesOverride = eventRules)

            val career = getCareerForSeason(tournament.seasonId)
            val skill1 = getPlayerSkill(match.player1Id)
            val skill2 = getPlayerSkill(match.player2Id)

            val form1 = BotThrowGenerator.rollDailyFormFactor(random)
            val form2 = BotThrowGenerator.rollDailyFormFactor(random)
            val starterId = if (random.nextBoolean()) match.player1Id else match.player2Id

            val (finalState, committedThrows) = simulateMatchWithEngine(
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

            val completedAt = resolveSimulatedCompletedAt(tournament)
            val isUserMatch = (match.player1Id == USER_ID || match.player2Id == USER_ID)
            val durationMillis = if (isUserMatch) {
                (finalState.player1Stats.totalDartsThrown + finalState.player2Stats.totalDartsThrown) * 8_000L
            } else {
                0L
            }

            val updatedMatch = match.copy(
                player1Score = player1Score,
                player2Score = player2Score,
                winnerId = winnerId,
                isCompleted = true,
                completedAt = completedAt,
                durationMillis = durationMillis
            )

            tournamentRepository.updateMatch(updatedMatch)

            if (isUserMatch && committedThrows.isNotEmpty()) {
                val throwEntities = committedThrows.map { record ->
                    MatchThrowEntity(
                        matchId = updatedMatch.id,
                        playerId = record.playerId,
                        setNumber = record.setNumber,
                        legNumber = record.legNumber,
                        turnIndex = record.turnIndex,
                        dartIndex = record.dartIndex,
                        sector = record.sector,
                        score = record.score,
                        hitX = record.hitX,
                        hitY = record.hitY,
                        remainingBefore = record.remainingBefore,
                        remainingAfter = record.remainingAfter,
                        isBust = record.isBust,
                        isCheckout = record.isCheckout,
                        isCheckoutAttempt = record.isCheckoutAttempt,
                        isLegStarter = record.isLegStarter,
                        createdAt = completedAt
                    )
                }
                tournamentRepository.appendMatchThrows(throwEntities)
            }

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
     * @param onMatchSimulated Optional callback invoked after each simulated match has been
     * committed, together with the total number of simulated matches.
     * @return List of all tournament matches after simulating CPU matches in the active round.
     */
    suspend fun simulateAllOpenCpuMatches(
        tournamentId: Long,
        stopAtUserMatch: Boolean = false,
        onMatchSimulated: (suspend (TournamentMatch, Int) -> Unit)? = null
    ): List<TournamentMatch> = withContext(Dispatchers.IO) {
        val simulatedMatches = mutableListOf<TournamentMatch>()
        val result = tournamentRepository.runInTransaction {
            val tournament = tournamentRepository.getTournamentById(tournamentId)
            val preset = getCareerMatchDistancePreset(tournament.seasonId)
            val career = getCareerForSeason(tournament.seasonId)
            val eventRules = seasonRepository.getEventRulesForSeason(tournament.seasonId)
            val event = TournamentEvent.valueOf(tournament.type)
            val allMatches = tournamentRepository.getMatchesListForTournament(tournamentId).toMutableList()
            val playersMap = playerRepository.getAllPlayersList().associateBy { it.id }
            val participantsMap = tournamentRepository.getParticipantsForTournament(tournamentId).associateBy { it.playerId }.toMutableMap()
            val activeRoundKey = advanceTournamentRoundUseCase.evaluateTournamentState(tournamentId)?.activeRoundKey ?: return@runInTransaction allMatches

            val totalQualifierRounds = if (event.isQualifier) QualificationHelper.getRoundSequenceKeys(event, allMatches).size else null
            val matchDistance = event.getMatchDistanceByRoundKey(activeRoundKey, preset, totalQualifierRounds, eventRulesOverride = eventRules)

            val roundKeySequence = QualificationHelper.getRoundSequenceKeys(event, allMatches)
            val currentIdx = roundKeySequence.indexOf(activeRoundKey)
            val nextRoundKey = if (currentIdx in 0 until roundKeySequence.lastIndex) roundKeySequence[currentIdx + 1] else null
            val isOpenDrawEvent = event == TournamentEvent.UK_OPEN || event == TournamentEvent.EUROPEAN_OPEN
            val isGroupMatch = activeRoundKey == TournamentRound.GROUP.name
            val isFinalMatch = activeRoundKey == TournamentRound.F.name || activeRoundKey == TournamentRound.QUAL_FINAL.name

            val strategy = TournamentRuleStrategyRegistry.getStrategy(event)
            val reachedRound = if (isFinalMatch) {
                TournamentRound.WINNER.name
            } else if (currentIdx >= 0 && currentIdx < roundKeySequence.lastIndex) {
                roundKeySequence[currentIdx + 1]
            } else {
                null
            }
            val prizeMoney = if (!isGroupMatch && strategy.awardsPrizeMoney && reachedRound != null) {
                event.getRankingPrizeMoney(TournamentRound.valueOf(reachedRound), eventRulesOverride = eventRules)
            } else {
                0.0
            }

            val activeRoundMatches = allMatches
                .filter { it.round == activeRoundKey }
                .sortedBy { it.matchIndex }

            val statsToInsert = mutableListOf<MatchPlayerStatsEntity>()
            var matchesSimulatedCount = 0

            val completedAt = resolveSimulatedCompletedAt(tournament)

            for (match in activeRoundMatches) {
                if (!match.isCompleted) {
                    if (stopAtUserMatch &&
                        (match.player1Id == USER_ID || match.player2Id == USER_ID) &&
                        hasRealPlayers(match)
                    ) {
                        break
                    }
                    if (match.player1Id > 0L && match.player2Id > 0L) {
                        val player1 = requireNotNull(playersMap[match.player1Id]) { "Player ${match.player1Id} nicht gefunden" }
                        val player2 = requireNotNull(playersMap[match.player2Id]) { "Player ${match.player2Id} nicht gefunden" }
                        val skill1 = SkillLevel.fromValue(player1.skill).value
                        val skill2 = SkillLevel.fromValue(player2.skill).value

                        val form1 = BotThrowGenerator.rollDailyFormFactor(random)
                        val form2 = BotThrowGenerator.rollDailyFormFactor(random)
                        val starterId = if (random.nextBoolean()) match.player1Id else match.player2Id

                        val (finalState, _) = simulateMatchWithEngine(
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
                            completedAt = completedAt
                        )

                        val matchIdxInList = allMatches.indexOfFirst { it.id == match.id }
                        check(matchIdxInList >= 0) { "Match ${match.id} nicht in allMatches gefunden" }
                        allMatches[matchIdxInList] = updatedMatch

                        if (!isOpenDrawEvent && !isGroupMatch && !isFinalMatch) {
                            val (targetMatchIndex, isPlayer1Slot) = AdvanceTournamentRoundUseCase.resolveNextRoundSlot(event, activeRoundKey, match.matchIndex)
                            checkNotNull(nextRoundKey) { "Keine Folgerunde für Match ${match.id} (Runde $activeRoundKey in $event)" }
                            val targetMatchIdxInList = allMatches.indexOfFirst { it.round == nextRoundKey && it.matchIndex == targetMatchIndex }
                            check(targetMatchIdxInList >= 0) {
                                "Ziel-Match mit Index $targetMatchIndex in Folgerunde $nextRoundKey für Match ${match.id} (${match.round}, Index ${match.matchIndex}) nicht gefunden"
                            }
                            val targetMatch = allMatches[targetMatchIdxInList]
                            allMatches[targetMatchIdxInList] = if (isPlayer1Slot) {
                                targetMatch.copy(player1Id = winnerId)
                            } else {
                                targetMatch.copy(player2Id = winnerId)
                            }
                        } else if (event == TournamentEvent.GRAND_SLAM_OF_DARTS && activeRoundKey == TournamentRound.GROUP.name && match.matchIndex in 0..15) {
                            val groupIdx = match.matchIndex
                            val groupLetter = ('A' + groupIdx).toString()
                            val loserId = if (match.player1Id == winnerId) match.player2Id else match.player1Id
                            val day2Idx = allMatches.indexOfFirst { it.round == TournamentRound.GROUP.name && it.groupName == groupLetter && it.matchIndex == 16 + groupIdx }
                            val day3Idx = allMatches.indexOfFirst { it.round == TournamentRound.GROUP.name && it.groupName == groupLetter && it.matchIndex == 32 + groupIdx }
                            if (day2Idx >= 0) {
                                allMatches[day2Idx] = allMatches[day2Idx].copy(player2Id = loserId)
                            }
                            if (day3Idx >= 0) {
                                allMatches[day3Idx] = allMatches[day3Idx].copy(player2Id = winnerId)
                            }
                        }

                        if (!isGroupMatch) {
                            val currentReachedRound = checkNotNull(reachedRound) { "Keine Folgerunde für $activeRoundKey in $event gefunden" }
                            val existingParticipant = requireNotNull(participantsMap[winnerId]) {
                                "Teilnehmer (playerId=$winnerId) in Turnier $tournamentId nicht gefunden"
                            }
                            participantsMap[winnerId] = existingParticipant.copy(
                                reachedRound = currentReachedRound,
                                prizeMoney = prizeMoney
                            )
                        }

                        val p1Entity = mapToEntity(updatedMatch.id, finalState.player1Stats, finalState.player2Stats)
                        val p2Entity = mapToEntity(updatedMatch.id, finalState.player2Stats, finalState.player1Stats)
                        statsToInsert.add(p1Entity)
                        statsToInsert.add(p2Entity)

                        matchesSimulatedCount++
                        simulatedMatches.add(updatedMatch)
                    }
                }
            }

            if (matchesSimulatedCount > 0) {
                tournamentRepository.updateMatches(allMatches)
                tournamentRepository.saveMatchPlayerStats(statsToInsert)
                if (participantsMap.isNotEmpty()) {
                    tournamentRepository.insertParticipants(participantsMap.values.toList())
                }
            }

            allMatches
        }
        onMatchSimulated?.let { callback ->
            val totalCount = simulatedMatches.size
            simulatedMatches.forEach { callback(it, totalCount) }
        }
        result
    }

    private fun resolveSimulatedCompletedAt(tournament: Tournament): Long {
        return if (settingsManager.debugMode && tournament.endDateEpochDay > 0L) {
            LocalDate.ofEpochDay(tournament.endDateEpochDay)
                .atTime(20, 0)
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        } else {
            System.currentTimeMillis()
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
    ): Pair<MatchState, List<CommittedDartRecord>> {
        val engine = MatchEngine()
        engine.startMatchWithStarter(
            player1Id = match.player1Id,
            player2Id = match.player2Id,
            starterPlayerId = starterId,
            matchDistance = matchDistance
        )

        val allThrows = mutableListOf<CommittedDartRecord>()

        while (engine.state.value.phase == MatchPhase.IN_PROGRESS) {
            val state = engine.state.value
            val activeStats = state.activePlayerStats
            val activeId = activeStats.playerId
            val (isSetDart, isMatchDart) = state.isActivePlayerOnSetOrMatchDart()
            val skill = if (activeId == match.player1Id) skill1 else skill2
            val formFactor = if (activeId == match.player1Id) form1 else form2

            val plan = BotThrowGenerator.generateTurn(
                remainingScore = activeStats.remainingScore,
                needsDoubleIn = activeStats.needsDoubleIn,
                careerLevel = careerLevel,
                cpuSkill = skill,
                dailyFormFactor = formFactor,
                isSetDart = isSetDart,
                isMatchDart = isMatchDart,
                random = random
            )
            val turnThrows = engine.commitTurn(plan.darts, plan.checkoutDartsInTurn)
            allThrows.addAll(turnThrows)
        }
        return Pair(engine.state.value, allThrows)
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
            count160Plus = stats.count160Plus,
            count100PlusFinishes = stats.count100PlusFinishes,
            legsWonAgainstThrow = stats.legsWonAgainstThrow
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
