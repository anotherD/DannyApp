package com.walkon.app.domain.usecase

import com.walkon.app.data.db.SeasonRepository
import com.walkon.app.data.db.Tournament
import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.data.db.TournamentRepository
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.domain.model.TournamentProgressState
import com.walkon.app.domain.model.TournamentRoundPhase
import com.walkon.app.domain.strategy.TournamentRuleStrategy
import com.walkon.app.domain.strategy.TournamentRuleStrategyRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * UseCase to evaluate tournament progress, advance tournament rounds, and record prize money placements
 * based on the winner-based placement model (instant entry prize money + immediate winner promotions).
 */
class AdvanceTournamentRoundUseCase(
    private val tournamentRepository: TournamentRepository,
    private val seasonRepository: SeasonRepository,
    private val autoBackupTrigger: AutoBackupTrigger? = null
) {
    /** Single source of truth for group-stage standings – shared with the advance logic. */
    private val calculateGroupStandingsUseCase: CalculateGroupStandingsUseCase = CalculateGroupStandingsUseCase()

    companion object {
        /**
         * Resolves the target match index and slot in the next round for a given match.
         * Returns (targetMatchIndex, isPlayer1Slot).
         */
        fun resolveNextRoundSlot(event: TournamentEvent, currentRoundKey: String, matchIndex: Int): Pair<Int, Boolean> {
            val currentRound = TournamentRound.fromKey(currentRoundKey)
            return when {
                event == TournamentEvent.EUROPEAN_TOUR && currentRound == TournamentRound.L48 -> {
                    Pair(BracketGenerator.BRACKET_SEED_ORDER_16.indexOf(15 - matchIndex), false)
                }
                else -> {
                    Pair(matchIndex / 2, matchIndex % 2 == 0)
                }
            }
        }

        fun resolveNextRoundSlot(event: TournamentEvent, currentRound: TournamentRound, matchIndex: Int): Pair<Int, Boolean> {
            return resolveNextRoundSlot(event, currentRound.name, matchIndex)
        }
    }

    /**
     * Ermittelt den aktuellen Zustand eines Turniers direkt aus der Datenbank (Single Source of Truth).
     * Die aktive Runde wird vorrangig aus dem am Turnier persistierten Rundenschlüssel gelesen;
     * als Fallback für ältere Datensätze ohne persistierten Rundenschlüssel wird die erste Runde
     * mit offenen oder noch nicht verbuchten Matches herangezogen.
     *
     * @param tournamentId Die ID des zu bewertenden Turniers.
     * @return [TournamentProgressState] mit Rundenstatus und Fortschrittsinfos, oder null, wenn keine Matches für geplante Turniere existieren.
     */
    suspend fun evaluateTournamentState(tournamentId: Long): TournamentProgressState? = withContext(Dispatchers.IO) {
        val tournament = tournamentRepository.getTournamentById(tournamentId)
        val allMatches = tournamentRepository.getMatchesListForTournament(tournamentId)
        if (allMatches.isEmpty()) return@withContext null

        val event = TournamentEvent.valueOf(tournament.type)
        val roundKeySequence = QualificationHelper.getRoundSequenceKeys(event, allMatches)
        val roundSequence = QualificationHelper.getRoundSequence(event, allMatches)

        if (tournament.isCompleted) {
            return@withContext TournamentProgressState(
                activeRound = null,
                roundPhases = roundSequence.associateWith { TournamentRoundPhase.COMPLETED },
                canAdvanceRound = false,
                isFinalRound = false,
                hasOpenCpuMatchesInActiveRound = false,
                activeRoundKey = null,
                roundPhaseKeys = roundKeySequence.associateWith { TournamentRoundPhase.COMPLETED }
            )
        }

        val currentRoundKey = requireNotNull(tournament.currentRound) {
            "Aktive Runde fehlt für laufendes Turnier $tournamentId"
        }
        val activeRound: TournamentRound? = TournamentRound.fromKey(currentRoundKey)
        if (!event.isQualifier && activeRound == null) {
            error("Ungültige Runde $currentRoundKey für Turnier $tournamentId")
        }

        val currentIdx = roundKeySequence.indexOf(currentRoundKey)
        val roundPhaseKeys = roundKeySequence.associateWith { roundKey ->
            val idx = roundKeySequence.indexOf(roundKey)
            when {
                roundKey == currentRoundKey -> TournamentRoundPhase.ACTIVE
                idx < currentIdx -> TournamentRoundPhase.COMPLETED
                else -> TournamentRoundPhase.PENDING
            }
        }
        val roundPhases = roundSequence.associateWith { round ->
            roundPhaseKeys[round.name] ?: TournamentRoundPhase.PENDING
        }

        val activeRoundMatches = allMatches.filter { it.round == currentRoundKey }.sortedBy { it.matchIndex }
        val canAdvanceRound = activeRoundMatches.isNotEmpty() && activeRoundMatches.all { it.isCompleted }

        val openPlayableMatches = activeRoundMatches.filter { match ->
            !match.isCompleted &&
            (match.player1Id > 0L || match.player1Id == USER_ID) &&
            (match.player2Id > 0L || match.player2Id == USER_ID)
        }
        val firstOpenPlayableMatch = openPlayableMatches.firstOrNull()
        val nextPlayableUserMatchId = if (firstOpenPlayableMatch != null &&
            (firstOpenPlayableMatch.player1Id == USER_ID || firstOpenPlayableMatch.player2Id == USER_ID)
        ) {
            firstOpenPlayableMatch.id
        } else {
            null
        }

        val firstOpenUserMatchIndex = openPlayableMatches
            .firstOrNull { it.player1Id == USER_ID || it.player2Id == USER_ID }
            ?.matchIndex
        val hasOpenCpuMatches = activeRoundMatches.any { match ->
            !match.isCompleted &&
                match.player1Id > 0L &&
                match.player2Id > 0L &&
                (firstOpenUserMatchIndex == null || match.matchIndex < firstOpenUserMatchIndex)
        }
        val isFinalRound = if (event.isQualifier) {
            currentRoundKey == TournamentRound.QUAL_FINAL.name
        } else {
            activeRound == TournamentRound.F
        }

        return@withContext TournamentProgressState(
            activeRound = activeRound,
            roundPhases = roundPhases,
            canAdvanceRound = canAdvanceRound,
            isFinalRound = isFinalRound,
            hasOpenCpuMatchesInActiveRound = hasOpenCpuMatches,
            nextPlayableUserMatchId = nextPlayableUserMatchId,
            activeRoundKey = currentRoundKey,
            roundPhaseKeys = roundPhaseKeys
        )
    }

    /**
     * Schaltet das Turnier zur nächsten Runde weiter, sofern alle Matches der aktiven Runde abgeschlossen sind.
     * Bei der Finalrunde wird das Turnier abgeschlossen, der Finalsieger garantiert hochgestuft
     * und die aktive Runde am Turnier auf null gesetzt.
     *
     * @param tournamentId Die ID des weiter zuschaltenden Turniers.
     * @return `true` wenn der Rundenwechsel oder Turnierabschluss erfolgreich ausgeführt wurde, sonst `false`.
     */
    suspend operator fun invoke(tournamentId: Long): Boolean = withContext(Dispatchers.IO) {
        var isTournamentCompleted = false
        val success = tournamentRepository.runInTransaction {
            val state = evaluateTournamentState(tournamentId) 
                ?: error("Turnier $tournamentId hat keine Matches für Rundenwechsel")
            check(state.canAdvanceRound) {
                "Runde '${state.activeRoundKey ?: "unbekannt"}' in Turnier $tournamentId ist noch nicht abgeschlossen"
            }
            val activeRoundKey = requireNotNull(state.activeRoundKey) {
                "Aktive Runde fehlt für Turnier $tournamentId"
            }

            val tournament = tournamentRepository.getTournamentById(tournamentId)
            val event = TournamentEvent.valueOf(tournament.type)
            val strategy = TournamentRuleStrategyRegistry.getStrategy(event)
            val allMatches = tournamentRepository.getMatchesListForTournament(tournamentId)

            if (state.isFinalRound) {
                isTournamentCompleted = true
                if (event.isQualifier) {
                    val finalMatches = allMatches.filter { it.round == TournamentRound.QUAL_FINAL.name }
                    check(finalMatches.isNotEmpty()) {
                        "Keine QUAL_FINAL-Matches für Qualifier-Turnier $tournamentId ($event) gefunden"
                    }
                    for (finalMatch in finalMatches) {
                        val winnerId = requireNotNull(finalMatch.winnerId) {
                            "Final-Match ${finalMatch.id} in Turnier $tournamentId hat keinen winnerId"
                        }
                        tournamentRepository.upsertPlayerPlacement(
                            tournamentId = tournamentId,
                            playerId = winnerId,
                            reachedRound = TournamentRound.WINNER.name,
                            prizeMoney = 0.0
                        )
                    }
                } else {
                    val finalMatches = allMatches.filter { it.round == TournamentRound.F.name }
                    val finalMatch = finalMatches.single()
                    val winnerId = requireNotNull(finalMatch.winnerId) {
                        "Final-Match ${finalMatch.id} in Turnier $tournamentId hat keinen winnerId"
                    }
                    val eventRules = seasonRepository.getEventRulesForSeason(tournament.seasonId)
                    tournamentRepository.upsertPlayerPlacement(
                        tournamentId = tournamentId,
                        playerId = winnerId,
                        reachedRound = TournamentRound.WINNER.name,
                        prizeMoney = event.getRankingPrizeMoney(TournamentRound.WINNER, eventRulesOverride = eventRules)
                    )
                }
                tournamentRepository.updateTournament(tournament.copy(isCompleted = true, currentRound = null))
                return@runInTransaction true
            }

            advanceToNextRound(
                tournament = tournament,
                event = event,
                strategy = strategy,
                currentRoundKey = activeRoundKey,
                allMatches = allMatches
            )

            val roundKeySequence = QualificationHelper.getRoundSequenceKeys(event, allMatches)
            val activeIndex = roundKeySequence.indexOf(activeRoundKey)
            val nextRoundKey = if (activeIndex >= 0) roundKeySequence.getOrNull(activeIndex + 1) else null
            if (nextRoundKey != null) {
                tournamentRepository.updateTournament(tournament.copy(currentRound = nextRoundKey))
            }

            true
        }

        if (success && isTournamentCompleted) {
            autoBackupTrigger?.triggerAutoBackup("tournament")
        }

        success
    }

    /**
     * Setzt die Turnierteilnehmer der abgeschlossenen [currentRoundKey] in die Matches der Folgerunde ein.
     * Für offene Auslosungen (UK Open / European Open) werden die nächsten Paarungen frisch ausgelost.
     */
    private suspend fun advanceToNextRound(
        tournament: Tournament,
        event: TournamentEvent,
        strategy: TournamentRuleStrategy,
        currentRoundKey: String,
        allMatches: List<TournamentMatch>
    ) {
        val eventRules = seasonRepository.getEventRulesForSeason(tournament.seasonId)
        if (event == TournamentEvent.GRAND_SLAM_OF_DARTS && currentRoundKey == TournamentRound.GROUP.name) {
            val groupMatches = allMatches.filter { it.round == TournamentRound.GROUP.name }
            val l16Matches = allMatches.filter { it.round == TournamentRound.L16.name }.sortedBy { it.matchIndex }
            check(groupMatches.size == 48 && l16Matches.size == 8) {
                "Grand Slam Gruppenphase erfordert genau 48 Gruppen-Matches und 8 L16-Matches (gefunden: ${groupMatches.size} Gruppen-Matches, ${l16Matches.size} L16-Matches)"
            }
            val standingsByGroup = calculateGroupStandingsUseCase(groupMatches)

            val groupWinners = mutableListOf<Long>()
            for (groupIndex in 0 until 16) {
                val groupLetter = ('A' + groupIndex).toString()
                val sortedGroup = standingsByGroup[groupLetter] ?: emptyList()

                val groupWinner = sortedGroup.firstOrNull()
                if (groupWinner != null) {
                    groupWinners.add(groupWinner.playerId)
                    tournamentRepository.upsertPlayerPlacement(
                        tournamentId = tournament.id,
                        playerId = groupWinner.playerId,
                        reachedRound = TournamentRound.L16.name,
                        prizeMoney = event.getRankingPrizeMoney(TournamentRound.L16, eventRulesOverride = eventRules)
                    )
                }
                val groupRunnerUp = sortedGroup.getOrNull(1)
                if (groupRunnerUp != null) {
                    tournamentRepository.upsertPlayerPlacement(
                        tournamentId = tournament.id,
                        playerId = groupRunnerUp.playerId,
                        reachedRound = TournamentRound.GROUP_2ND.name,
                        prizeMoney = event.getRankingPrizeMoney(TournamentRound.GROUP_2ND, eventRulesOverride = eventRules)
                    )
                }
            }

            require(groupWinners.size == 16) { "Grand Slam Gruppenphase erfordert genau 16 Gruppensieger" }
            val updatedL16 = l16Matches.mapIndexed { index, match ->
                val player1Id = groupWinners[2 * index]
                val player2Id = groupWinners[2 * index + 1]
                match.copy(player1Id = player1Id, player2Id = player2Id)
            }
            tournamentRepository.updateMatches(updatedL16)
            return
        }

        if (event == TournamentEvent.UK_OPEN || event == TournamentEvent.EUROPEAN_OPEN) {
            val currentRoundEnum = TournamentRound.valueOf(currentRoundKey)
            val roundSequence = QualificationHelper.getRoundSequence(event, allMatches)
            val currentIndex = roundSequence.indexOf(currentRoundEnum)
            check(currentIndex in 0 until roundSequence.lastIndex) {
                "Ungültiger Rundenwechsel für $event von Runde $currentRoundEnum (Index $currentIndex in Sequenz mit ${roundSequence.size} Runden)"
            }
            val nextRoundEnum = roundSequence[currentIndex + 1]

            val currentRoundMatches = allMatches.filter { it.round == currentRoundKey }
            val winners = currentRoundMatches.sortedBy { it.matchIndex }.map { match ->
                requireNotNull(match.winnerId) { "Match ${match.id} in Runde $currentRoundKey hat keinen winnerId" }
            }
            val shuffledWinners = winners.shuffled()

            val participants = tournamentRepository.getParticipantsForTournament(tournament.id)
            val oom65To96 = participants.filter { it.qualificationType == "OOM_65_96" }.sortedBy { it.seedNumber ?: Int.MAX_VALUE }.map { it.playerId }
            val oom33To64 = participants.filter { it.qualificationType == "OOM_33_64" }.sortedBy { it.seedNumber ?: Int.MAX_VALUE }.map { it.playerId }
            val top32Oom = participants.filter { it.qualificationType == "OOM_TOP_32" }.sortedBy { it.seedNumber ?: Int.MAX_VALUE }.map { it.playerId }

            val nextMatches = when (currentRoundEnum) {
                TournamentRound.R1_160 -> {
                    require(oom65To96.size == 32 && shuffledWinners.size == 32) {
                        "UK/European Open R2 erfordert 32 OOM (65-96) und 32 R1-Sieger"
                    }
                    (0 until 32).map { index ->
                        TournamentMatch(
                            tournamentId = tournament.id,
                            round = TournamentRound.R2_128.name,
                            matchIndex = index,
                            player1Id = oom65To96[index],
                            player2Id = shuffledWinners[index]
                        )
                    }
                }
                TournamentRound.R2_128 -> {
                    require(oom33To64.size == 32 && shuffledWinners.size == 32) {
                        "UK/European Open R3 erfordert 32 OOM (33-64) und 32 R2-Sieger"
                    }
                    (0 until 32).map { index ->
                        TournamentMatch(
                            tournamentId = tournament.id,
                            round = TournamentRound.R3_96.name,
                            matchIndex = index,
                            player1Id = oom33To64[index],
                            player2Id = shuffledWinners[index]
                        )
                    }
                }
                TournamentRound.R3_96 -> {
                    require(top32Oom.size == 32 && shuffledWinners.size == 32) {
                        "UK/European Open L64 erfordert 32 Top-32-OOM und 32 R3-Sieger"
                    }
                    (0 until 32).map { index ->
                        TournamentMatch(
                            tournamentId = tournament.id,
                            round = TournamentRound.L64.name,
                            matchIndex = index,
                            player1Id = top32Oom[index],
                            player2Id = shuffledWinners[index]
                        )
                    }
                }
                else -> generateStandardKoMatches(tournament.id, nextRoundEnum, shuffledWinners)
            }
            if (nextMatches.isNotEmpty()) {
                tournamentRepository.insertMatches(nextMatches)
            }
            return
        }

        val roundKeySequence = QualificationHelper.getRoundSequenceKeys(event, allMatches)
        val currentIndex = roundKeySequence.indexOf(currentRoundKey)
        check(currentIndex in 0 until roundKeySequence.lastIndex) {
            "Ungültiger Rundenwechsel für $event von Runde $currentRoundKey (Index $currentIndex in Sequenz mit ${roundKeySequence.size} Runden)"
        }
        val nextRoundKey = roundKeySequence[currentIndex + 1]

        val currentRoundMatches = allMatches.filter { it.round == currentRoundKey }
        val sortedWinners = currentRoundMatches.sortedBy { it.matchIndex }.mapNotNull { it.winnerId }
        val existingNextRoundMatches = allMatches.filter { it.round == nextRoundKey }.sortedBy { it.matchIndex }

        check(existingNextRoundMatches.isNotEmpty()) {
            "Keine existierenden Matches für Folgerunde $nextRoundKey in Turnier ${tournament.id} gefunden"
        }

        val updatedNextRoundMatches = existingNextRoundMatches.toMutableList()
        for (match in currentRoundMatches) {
            val winnerId = requireNotNull(match.winnerId) {
                "Match ${match.id} (Runde ${match.round}, Index ${match.matchIndex}) hat keinen winnerId beim Rundenwechsel"
            }
            val (targetIdx, isPlayer1Slot) = resolveNextRoundSlot(event, currentRoundKey, match.matchIndex)
            val nextMatch = requireNotNull(updatedNextRoundMatches.find { it.matchIndex == targetIdx }) {
                "Ziel-Match mit Index $targetIdx in Folgerunde $nextRoundKey für Match ${match.matchIndex} (${match.round}) nicht gefunden"
            }
            val updated = if (isPlayer1Slot) {
                nextMatch.copy(player1Id = winnerId)
            } else {
                nextMatch.copy(player2Id = winnerId)
            }
            val matchIndexInList = updatedNextRoundMatches.indexOf(nextMatch)
            updatedNextRoundMatches[matchIndexInList] = updated
        }
        tournamentRepository.updateMatches(updatedNextRoundMatches)

        if (currentRoundKey != TournamentRound.GROUP.name) {
            val nextRoundEnum = TournamentRound.fromKey(nextRoundKey)
            val reachedRoundName = nextRoundEnum?.name ?: nextRoundKey
            val prizeMoneyForNextRound = if (strategy.awardsPrizeMoney && nextRoundEnum != null) {
                event.getRankingPrizeMoney(nextRoundEnum, eventRulesOverride = eventRules)
            } else {
                0.0
            }
            for (winnerId in sortedWinners) {
                tournamentRepository.upsertPlayerPlacement(
                    tournamentId = tournament.id,
                    playerId = winnerId,
                    reachedRound = reachedRoundName,
                    prizeMoney = prizeMoneyForNextRound
                )
            }
        }
    }

    /**
     * Propagates the winner of a completed match immediately into the corresponding next round slot
     * and upgrades their placement immediately to the reached round.
     */
    suspend fun propagateWinnerOnMatchCompleted(match: TournamentMatch) = withContext(Dispatchers.IO) {
        val tournament = tournamentRepository.getTournamentById(match.tournamentId)
        val event = TournamentEvent.valueOf(tournament.type)
        val strategy = TournamentRuleStrategyRegistry.getStrategy(event)
        val allMatches = tournamentRepository.getMatchesListForTournament(match.tournamentId)
        val winnerId = requireNotNull(match.winnerId) { "Abgeschlossenes Match ${match.id} hat keinen winnerId" }
        val eventRules = seasonRepository.getEventRulesForSeason(tournament.seasonId)

        val currentRoundKey = match.round

        if (currentRoundKey != TournamentRound.GROUP.name) {
            val roundKeySequence = QualificationHelper.getRoundSequenceKeys(event, allMatches)
            val currentIdx = roundKeySequence.indexOf(currentRoundKey)
            check(currentIdx >= 0) {
                "Runde $currentRoundKey nicht in Runden-Sequenz für $event gefunden"
            }
            val reachedRound = if (currentRoundKey == TournamentRound.F.name || currentRoundKey == TournamentRound.QUAL_FINAL.name) {
                TournamentRound.WINNER.name
            } else {
                checkNotNull(roundKeySequence.getOrNull(currentIdx + 1)) {
                    "Keine Folgerunde für $currentRoundKey in $event gefunden"
                }
            }
            val prizeMoney = if (strategy.awardsPrizeMoney) {
                event.getRankingPrizeMoney(TournamentRound.valueOf(reachedRound), eventRulesOverride = eventRules)
            } else {
                0.0
            }
            tournamentRepository.upsertPlayerPlacement(
                tournamentId = match.tournamentId,
                playerId = winnerId,
                reachedRound = reachedRound,
                prizeMoney = prizeMoney
            )
        }

        if (event == TournamentEvent.UK_OPEN || event == TournamentEvent.EUROPEAN_OPEN) {
            return@withContext
        }

        if (event == TournamentEvent.GRAND_SLAM_OF_DARTS && currentRoundKey == TournamentRound.GROUP.name) {
            if (match.matchIndex in 0..15) {
                val groupIdx = match.matchIndex
                val groupLetter = ('A' + groupIdx).toString()
                val loserId = if (match.player1Id == winnerId) match.player2Id else match.player1Id
                val groupMatches = allMatches.filter { it.round == TournamentRound.GROUP.name }
                val day2Match = groupMatches.find { it.groupName == groupLetter && it.matchIndex == 16 + groupIdx }
                val day3Match = groupMatches.find { it.groupName == groupLetter && it.matchIndex == 32 + groupIdx }
                if (day2Match != null) {
                    tournamentRepository.updateMatch(day2Match.copy(player2Id = loserId))
                }
                if (day3Match != null) {
                    tournamentRepository.updateMatch(day3Match.copy(player2Id = winnerId))
                }
            }
            return@withContext
        }

        if (currentRoundKey == TournamentRound.F.name || currentRoundKey == TournamentRound.QUAL_FINAL.name) {
            return@withContext
        }

        val roundKeySequence = QualificationHelper.getRoundSequenceKeys(event, allMatches)
        val currentIdx = roundKeySequence.indexOf(currentRoundKey)
        check(currentIdx in 0 until roundKeySequence.lastIndex) {
            "Keine Folgerunde für Match ${match.id} (Runde $currentRoundKey, Index $currentIdx in $event)"
        }
        val nextRoundKey = roundKeySequence[currentIdx + 1]
        val nextMatches = allMatches.filter { it.round == nextRoundKey }

        val (targetMatchIndex, isPlayer1Slot) = resolveNextRoundSlot(event, currentRoundKey, match.matchIndex)

        val nextMatch = requireNotNull(nextMatches.find { it.matchIndex == targetMatchIndex }) {
            "Ziel-Match mit Index $targetMatchIndex in Folgerunde $nextRoundKey für Match ${match.id} (${match.round}, Index ${match.matchIndex}) nicht gefunden"
        }
        val updatedNext = if (isPlayer1Slot) {
            nextMatch.copy(player1Id = winnerId)
        } else {
            nextMatch.copy(player2Id = winnerId)
        }
        tournamentRepository.updateMatch(updatedNext)
    }

    /**
     * Generates match pairings for an unseeded knockout round from a list of winners.
     */
    private fun generateStandardKoMatches(
        tournamentId: Long,
        nextRound: TournamentRound,
        winners: List<Long>
    ): List<TournamentMatch> {
        val nextMatchCount = winners.size / 2
        return (0 until nextMatchCount).map { index ->
            TournamentMatch(
                tournamentId = tournamentId,
                round = nextRound.name,
                matchIndex = index,
                player1Id = winners[2 * index],
                player2Id = winners[2 * index + 1]
            )
        }
    }
}