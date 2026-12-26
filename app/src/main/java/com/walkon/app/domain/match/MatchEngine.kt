package com.walkon.app.domain.match

import com.walkon.app.domain.enums.MatchFormatType
import com.walkon.app.domain.model.MatchDistance
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Core engine managing the state and domain logic for a 501 Darts match.
 *
 * Implements PDC rules including Bull-Off, 501 scoring, Double-In / Double-Out formats,
 * legs/sets progression with optional two-clear-legs rules, and live player match statistics.
 */
class MatchEngine(
    player1Id: Long? = null,
    player2Id: Long? = null,
    higherRankedPlayerId: Long? = null,
    matchDistance: MatchDistance? = null
) {
    private val _state = MutableStateFlow(createInitialPlaceholderState())
    val state: StateFlow<MatchState> = _state.asStateFlow()

    init {
        if (player1Id != null && player2Id != null && higherRankedPlayerId != null && matchDistance != null) {
            startMatch(player1Id, player2Id, higherRankedPlayerId, matchDistance)
        }
    }

    /**
     * Initializes and starts a new match with the given players and match distance.
     *
     * @param player1Id ID of player 1.
     * @param player2Id ID of player 2.
     * @param higherRankedPlayerId ID of the higher-ranked player who throws first in Bull-Off.
     * @param matchDistance Configuration of sets, legs, format, and tie-break rules.
     */
    fun startMatch(
        player1Id: Long,
        player2Id: Long,
        higherRankedPlayerId: Long,
        matchDistance: MatchDistance
    ) {
        require(player1Id != player2Id) {
            "Spieler 1 ($player1Id) und Spieler 2 ($player2Id) müssen unterschiedliche IDs haben."
        }
        require(higherRankedPlayerId == player1Id || higherRankedPlayerId == player2Id) {
            "Der höher platzierte Spieler ($higherRankedPlayerId) muss entweder Spieler 1 ($player1Id) oder Spieler 2 ($player2Id) sein."
        }

        val secondThrowerId = if (higherRankedPlayerId == player1Id) player2Id else player1Id
        val initialBullOff = BullOffState(
            firstThrowerId = higherRankedPlayerId,
            secondThrowerId = secondThrowerId,
            currentThrowerId = higherRankedPlayerId,
            firstThrowScore = null,
            roundNumber = 1
        )

        val initialNeedsDoubleIn = (matchDistance.format == MatchFormatType.SETS_DOUBLE_IN_OUT)
        _state.value = MatchState(
            phase = MatchPhase.BULL_OFF,
            bullOffState = initialBullOff,
            player1Stats = PlayerMatchStats(playerId = player1Id, remainingScore = 501, needsDoubleIn = initialNeedsDoubleIn),
            player2Stats = PlayerMatchStats(playerId = player2Id, remainingScore = 501, needsDoubleIn = initialNeedsDoubleIn),
            activePlayerId = higherRankedPlayerId,
            legStarterId = higherRankedPlayerId,
            setStarterId = higherRankedPlayerId,
            matchDistance = matchDistance,
            winnerId = null,
            currentSetNumber = 1,
            currentLegNumber = 1
        )
    }

    /**
     * Initializes and starts a match directly with a known starter player, bypassing Bull-Off.
     *
     * @param player1Id ID of player 1.
     * @param player2Id ID of player 2.
     * @param starterPlayerId ID of the player who starts the match/leg.
     * @param matchDistance Configuration of sets, legs, format, and tie-break rules.
     */
    fun startMatchWithStarter(
        player1Id: Long,
        player2Id: Long,
        starterPlayerId: Long,
        matchDistance: MatchDistance
    ) {
        require(player1Id != player2Id) {
            "Spieler 1 ($player1Id) und Spieler 2 ($player2Id) müssen unterschiedliche IDs haben."
        }
        require(starterPlayerId == player1Id || starterPlayerId == player2Id) {
            "Der Starter ($starterPlayerId) muss entweder Spieler 1 ($player1Id) oder Spieler 2 ($player2Id) sein."
        }

        val initialNeedsDoubleIn = (matchDistance.format == MatchFormatType.SETS_DOUBLE_IN_OUT)
        _state.value = MatchState(
            phase = MatchPhase.IN_PROGRESS,
            bullOffState = null,
            player1Stats = PlayerMatchStats(playerId = player1Id, remainingScore = 501, needsDoubleIn = initialNeedsDoubleIn),
            player2Stats = PlayerMatchStats(playerId = player2Id, remainingScore = 501, needsDoubleIn = initialNeedsDoubleIn),
            activePlayerId = starterPlayerId,
            legStarterId = starterPlayerId,
            setStarterId = starterPlayerId,
            matchDistance = matchDistance,
            winnerId = null,
            currentSetNumber = 1,
            currentLegNumber = 1
        )
    }

    /**
     * Restores an in-progress or completed match state deterministically from a list of saved dart records.
     *
     * Bypasses Bull-Off phase since leg/set 1 starter is determined by the first saved throw's player ID.
     * Replays each saved turn chronologically via [commitTurn].
     *
     * @param player1Id ID of player 1.
     * @param player2Id ID of player 2.
     * @param matchDistance Configuration of sets, legs, format, and tie-break rules.
     * @param savedThrows Chronological list of previously committed dart records for this match.
     */
    fun restoreFromThrows(
        player1Id: Long,
        player2Id: Long,
        matchDistance: MatchDistance,
        savedThrows: List<CommittedDartRecord>
    ) {
        require(savedThrows.isNotEmpty()) {
            "savedThrows darf nicht leer sein für die Wiederherstellung."
        }
        require(player1Id != player2Id) {
            "Spieler 1 ($player1Id) und Spieler 2 ($player2Id) müssen unterschiedliche IDs haben."
        }

        val firstThrowerId = savedThrows.first().playerId
        require(firstThrowerId == player1Id || firstThrowerId == player2Id) {
            "Der erste Werfer ($firstThrowerId) muss entweder Spieler 1 ($player1Id) oder Spieler 2 ($player2Id) sein."
        }

        startMatchWithStarter(player1Id, player2Id, firstThrowerId, matchDistance)

        val groupedTurns = savedThrows.groupBy { record ->
            TurnKey(
                setNumber = record.setNumber,
                legNumber = record.legNumber,
                playerId = record.playerId,
                turnIndex = record.turnIndex
            )
        }

        for ((_, turnThrows) in groupedTurns) {
            val darts = turnThrows.map { record ->
                DartThrowInput(
                    sector = record.sector,
                    score = record.score,
                    isDouble = record.sector.startsWith("D"),
                    isBullseye = (record.sector == "Bull" || record.score == 50),
                    hitX = record.hitX,
                    hitY = record.hitY
                )
            }
            val checkoutDartsInTurn = turnThrows.count { it.isCheckoutAttempt }
            commitTurn(darts, checkoutDartsInTurn = checkoutDartsInTurn)
        }
    }

    /**
     * Submits a single throw during the PDC Bull-Off phase.
     *
     * Scores are normalized: Bullseye (50) -> 50, Outer Bull (25) -> 25, everything else -> 0 (MISS).
     *
     * @param rawScore Raw score achieved on the bull-off throw.
     */
    fun submitBullOffThrow(rawScore: Int) {
        val currentState = _state.value
        check(currentState.phase == MatchPhase.BULL_OFF) {
            "Ausbullen-Wurf kann nicht verarbeitet werden, wenn die Match-Phase ${currentState.phase} ist."
        }
        val currentBullOff = checkNotNull(currentState.bullOffState) {
            "BullOffState darf in der Phase BULL_OFF nicht null sein."
        }

        val normalizedScore = when (rawScore) {
            50 -> 50
            25 -> 25
            else -> 0
        }

        if (currentBullOff.firstThrowScore == null) {
            // First throw of the round
            _state.value = currentState.copy(
                bullOffState = currentBullOff.copy(
                    firstThrowScore = normalizedScore,
                    currentThrowerId = currentBullOff.secondThrowerId
                ),
                activePlayerId = currentBullOff.secondThrowerId
            )
        } else {
            // Second throw of the round
            val score1 = currentBullOff.firstThrowScore
            val score2 = normalizedScore

            if (score1 > score2) {
                val winnerId = currentBullOff.firstThrowerId
                _state.value = currentState.copy(
                    phase = MatchPhase.IN_PROGRESS,
                    bullOffState = null,
                    activePlayerId = winnerId,
                    legStarterId = winnerId,
                    setStarterId = winnerId
                )
            } else if (score2 > score1) {
                val winnerId = currentBullOff.secondThrowerId
                _state.value = currentState.copy(
                    phase = MatchPhase.IN_PROGRESS,
                    bullOffState = null,
                    activePlayerId = winnerId,
                    legStarterId = winnerId,
                    setStarterId = winnerId
                )
            } else {
                // Tie (score1 == score2) -> Start new round with reversed throw order
                val newFirstThrower = currentBullOff.secondThrowerId
                val newSecondThrower = currentBullOff.firstThrowerId
                _state.value = currentState.copy(
                    bullOffState = BullOffState(
                        firstThrowerId = newFirstThrower,
                        secondThrowerId = newSecondThrower,
                        currentThrowerId = newFirstThrower,
                        firstThrowScore = null,
                        roundNumber = currentBullOff.roundNumber + 1
                    ),
                    activePlayerId = newFirstThrower
                )
            }
        }
    }

    /**
     * Liefert Checkout-Vorschläge (Haupt- und Alternativweg) basierend auf dem aktuellen Match-Zustand
     * und den in der laufenden Aufnahme bereits geworfenen Darts.
     *
     * @param darts Bereits geworfene Darts in der aktuellen Aufnahme (0 bis 2).
     * @return Paar aus Haupt- und Alternativ-Checkout-Vorschlägen oder leeren Listen, wenn kein Checkout möglich/erlaubt ist.
     */
    fun getCheckoutSuggestionsPair(darts: List<DartThrowInput> = emptyList()): Pair<List<String>, List<String>> {
        val currentState = _state.value

        if (currentState.phase != MatchPhase.IN_PROGRESS || darts.size >= 3 || currentState.activePlayerStats.needsDoubleIn) {
            return emptyList<String>() to emptyList()
        }

        val remaining = if (darts.isEmpty()) {
            currentState.activePlayerStats.remainingScore
        } else {
            val eval = evaluateCurrentTurn(darts)
            if (eval.isBust) return emptyList<String>() to emptyList()
            eval.previewRemaining
        }

        return CheckoutTableLoader.getCheckoutSuggestionsPair(remaining = remaining, dartsLeft = 3 - darts.size)
    }

    /**
     * Liefert Checkout-Vorschläge basierend auf dem aktuellen Match-Zustand und den in der laufenden Aufnahme bereits geworfenen Darts.
     *
     * @param darts Bereits geworfene Darts in der aktuellen Aufnahme (0 bis 2).
     * @return Liste mit Checkout-Vorschlägen oder [emptyList], wenn kein Checkout möglich/erlaubt ist.
     */
    fun getCheckoutSuggestion(darts: List<DartThrowInput> = emptyList()): List<String> {
        return getCheckoutSuggestionsPair(darts).first
    }

    /**
     * Evaluates a turn of up to 3 darts for the active player without modifying state.
     *
     * @param darts List of 1 to 3 dart inputs.
     * @return [TurnEvaluation] result including bust/checkout state, predicted remaining score, and checkout dart availability.
     */
    fun evaluateCurrentTurn(darts: List<DartThrowInput>): TurnEvaluation {
        val currentState = _state.value
        check(currentState.phase == MatchPhase.IN_PROGRESS) {
            "Aufnahme kann nicht ausgewertet werden, wenn die Match-Phase ${currentState.phase} ist."
        }
        require(darts.isNotEmpty()) { "Dart-Liste darf nicht leer sein." }
        require(darts.size <= 3) { "Dart-Liste darf maximal 3 Darts enthalten (war ${darts.size})." }

        val activeStats = currentState.activePlayerStats
        val startScore = activeStats.remainingScore

        var remaining = startScore
        var needsDoubleIn = activeStats.needsDoubleIn

        var maxPossibleCheckoutDarts = 0
        var estimatedCheckoutDarts = 0

        for (i in darts.indices) {
            val dart = darts[i]
            val dartsUsed = i + 1

            if (!needsDoubleIn && isOneDartCheckoutPossible(remaining)) {
                maxPossibleCheckoutDarts++
                if (isCheckoutAttemptDart(remainingBefore = remaining, dart = dart)) {
                    estimatedCheckoutDarts++
                }
            }

            val points = if (needsDoubleIn) {
                if (dart.isValidDoubleIn()) {
                    needsDoubleIn = false
                    dart.score
                } else {
                    0
                }
            } else {
                dart.score
            }

            remaining -= points

            val isBust = remaining < 0 || remaining == 1 || (remaining == 0 && !dart.isValidDoubleOut())
            if (isBust) {
                return TurnEvaluation(
                    isFinishedEarly = dartsUsed < 3,
                    isCheckout = false,
                    isBust = true,
                    previewRemaining = startScore,
                    dartsUsed = dartsUsed,
                    maxPossibleCheckoutDarts = maxPossibleCheckoutDarts,
                    estimatedCheckoutDarts = estimatedCheckoutDarts
                )
            }

            val isCheckout = remaining == 0 && dart.isValidDoubleOut()
            if (isCheckout) {
                return TurnEvaluation(
                    isFinishedEarly = dartsUsed < 3,
                    isCheckout = true,
                    isBust = false,
                    previewRemaining = 0,
                    dartsUsed = dartsUsed,
                    maxPossibleCheckoutDarts = maxPossibleCheckoutDarts,
                    estimatedCheckoutDarts = estimatedCheckoutDarts
                )
            }
        }

        return TurnEvaluation(
            isFinishedEarly = false,
            isCheckout = false,
            isBust = false,
            previewRemaining = remaining,
            dartsUsed = darts.size,
            maxPossibleCheckoutDarts = maxPossibleCheckoutDarts,
            estimatedCheckoutDarts = estimatedCheckoutDarts
        )
    }

    /**
     * Commits a completed turn of 1 to 3 darts for the active player and updates match state.
     *
     * @param darts List of 1 to 3 dart inputs.
     * @param checkoutDartsInTurn Number of darts in this turn thrown at a double/checkout target (0..3).
     * @return List of [CommittedDartRecord] representing the darts thrown in this turn.
     */
    fun commitTurn(darts: List<DartThrowInput>, checkoutDartsInTurn: Int = 0): List<CommittedDartRecord> {
        val currentState = _state.value
        check(currentState.phase == MatchPhase.IN_PROGRESS) {
            "Aufnahme kann nicht gespeichert werden, wenn die Match-Phase ${currentState.phase} ist."
        }
        require(darts.isNotEmpty()) { "Dart-Liste darf nicht leer sein." }
        require(darts.size <= 3) { "Dart-Liste darf maximal 3 Darts enthalten (war ${darts.size})." }
        require(checkoutDartsInTurn in 0..darts.size) {
            "checkoutDartsInTurn ($checkoutDartsInTurn) muss zwischen 0 und ${darts.size} liegen."
        }

        val activeStats = currentState.activePlayerStats
        val inactiveStats = currentState.inactivePlayerStats
        val activeId = currentState.activePlayerId
        val format = currentState.matchDistance.format
        val startScore = activeStats.remainingScore

        var remaining = startScore
        var needsDoubleIn = activeStats.needsDoubleIn

        var scoredInTurn = 0
        var dartsUsed = 0
        var isBust = false
        var isCheckout = false

        data class IntermediateDart(
            val dart: DartThrowInput,
            val remainingBefore: Int,
            val remainingAfter: Int,
            val isDartBust: Boolean,
            val isDartCheckout: Boolean
        )

        val intermediateDarts = mutableListOf<IntermediateDart>()

        for (i in darts.indices) {
            val dart = darts[i]
            dartsUsed = i + 1
            val remBefore = remaining

            val points = if (needsDoubleIn) {
                if (dart.isValidDoubleIn()) {
                    needsDoubleIn = false
                    dart.score
                } else {
                    0
                }
            } else {
                dart.score
            }

            scoredInTurn += points
            val tempRemaining = remBefore - points

            if (tempRemaining < 0 || tempRemaining == 1 || (tempRemaining == 0 && !dart.isValidDoubleOut())) {
                isBust = true
                scoredInTurn = 0
                remaining = startScore
                intermediateDarts.add(
                    IntermediateDart(
                        dart = dart,
                        remainingBefore = remBefore,
                        remainingAfter = startScore,
                        isDartBust = true,
                        isDartCheckout = false
                    )
                )
                break
            }

            if (tempRemaining == 0 && dart.isValidDoubleOut()) {
                isCheckout = true
                remaining = 0
                intermediateDarts.add(
                    IntermediateDart(
                        dart = dart,
                        remainingBefore = remBefore,
                        remainingAfter = 0,
                        isDartBust = false,
                        isDartCheckout = true
                    )
                )
                break
            }

            remaining = tempRemaining
            intermediateDarts.add(
                IntermediateDart(
                    dart = dart,
                    remainingBefore = remBefore,
                    remainingAfter = tempRemaining,
                    isDartBust = false,
                    isDartCheckout = false
                )
            )
        }

        val turnIndex = activeStats.history.size + 1
        val setNumber = currentState.currentSetNumber
        val legNumber = currentState.currentLegNumber

        val checkoutStartIndex = intermediateDarts.size - checkoutDartsInTurn
        val committedRecords = intermediateDarts.mapIndexed { index, intermediate ->
            val isCheckoutAttempt = index >= checkoutStartIndex && isOneDartCheckoutPossible(intermediate.remainingBefore)
            CommittedDartRecord(
                playerId = activeId,
                setNumber = setNumber,
                legNumber = legNumber,
                turnIndex = turnIndex,
                dartIndex = index + 1,
                sector = intermediate.dart.sector,
                score = intermediate.dart.score,
                hitX = intermediate.dart.hitX,
                hitY = intermediate.dart.hitY,
                remainingBefore = intermediate.remainingBefore,
                remainingAfter = intermediate.remainingAfter,
                isBust = intermediate.isDartBust,
                isCheckout = intermediate.isDartCheckout,
                isCheckoutAttempt = isCheckoutAttempt,
                isLegStarter = (activeId == currentState.legStarterId)
            )
        }

        val dartsInLegBefore = activeStats.history.size * 3

        val addedDartsInTurn = if (isBust) 3 else dartsUsed
        val addedPointsInTurn = if (isBust) 0 else scoredInTurn

        val newCurrentLegDarts = activeStats.currentLegDarts + addedDartsInTurn

        val newPointsTill170 = if (startScore > 170) activeStats.pointsTill170 + addedPointsInTurn else activeStats.pointsTill170
        val newDartsTill170 = if (startScore > 170) activeStats.dartsTill170 + addedDartsInTurn else activeStats.dartsTill170
        val newPointsTill100 = if (startScore > 100) activeStats.pointsTill100 + addedPointsInTurn else activeStats.pointsTill100
        val newDartsTill100 = if (startScore > 100) activeStats.dartsTill100 + addedDartsInTurn else activeStats.dartsTill100

        val newTotalDartsThrown = activeStats.totalDartsThrown + addedDartsInTurn
        val newTotalPointsScored = activeStats.totalPointsScored + addedPointsInTurn
        val newRemainingScore = if (isBust) startScore else remaining

        val (newFirst9Points, newFirst9Darts) = if (dartsInLegBefore < 9) {
            Pair(activeStats.first9Points + addedPointsInTurn, activeStats.first9Darts + addedDartsInTurn)
        } else {
            Pair(activeStats.first9Points, activeStats.first9Darts)
        }

        val count60Add = if (!isBust && scoredInTurn in 60..79) 1 else 0
        val count80Add = if (!isBust && scoredInTurn in 80..99) 1 else 0
        val count100Add = if (!isBust && scoredInTurn in 100..119) 1 else 0
        val count120Add = if (!isBust && scoredInTurn in 120..139) 1 else 0
        val count140Add = if (!isBust && scoredInTurn in 140..159) 1 else 0
        val count160Add = if (!isBust && scoredInTurn in 160..179) 1 else 0
        val count180Add = if (!isBust && scoredInTurn == 180) 1 else 0
        val count100PlusFinishesAdd = if (isCheckout && startScore >= 100) 1 else 0
        val legsWonAgainstThrowAdd = if (isCheckout && activeId != currentState.legStarterId) 1 else 0

        val newHighFinish = if (isCheckout) maxOf(activeStats.highFinish, startScore) else activeStats.highFinish
        val newCheckoutAttempts = activeStats.checkoutAttempts + if (isCheckout) maxOf(1, checkoutDartsInTurn) else checkoutDartsInTurn
        val newCheckoutsHit = activeStats.checkoutsHit + if (isCheckout) 1 else 0
        val newNeedsDoubleIn = if (isBust) activeStats.needsDoubleIn else needsDoubleIn

        val historyEntry = TurnHistoryEntry(
            remainingAfter = newRemainingScore,
            scored = if (isBust) 0 else scoredInTurn,
            isBust = isBust,
            isCheckout = isCheckout
        )
        val updatedHistory = activeStats.history + historyEntry

        val updatedActiveStats = activeStats.copy(
            remainingScore = newRemainingScore,
            totalPointsScored = newTotalPointsScored,
            totalDartsThrown = newTotalDartsThrown,
            first9Points = newFirst9Points,
            first9Darts = newFirst9Darts,
            currentLegDarts = newCurrentLegDarts,
            pointsTill170 = newPointsTill170,
            dartsTill170 = newDartsTill170,
            pointsTill100 = newPointsTill100,
            dartsTill100 = newDartsTill100,
            count60Plus = activeStats.count60Plus + count60Add,
            count80Plus = activeStats.count80Plus + count80Add,
            count100Plus = activeStats.count100Plus + count100Add,
            count120Plus = activeStats.count120Plus + count120Add,
            count140Plus = activeStats.count140Plus + count140Add,
            count160Plus = activeStats.count160Plus + count160Add,
            count180 = activeStats.count180 + count180Add,
            count100PlusFinishes = activeStats.count100PlusFinishes + count100PlusFinishesAdd,
            legsWonAgainstThrow = activeStats.legsWonAgainstThrow + legsWonAgainstThrowAdd,
            highFinish = newHighFinish,
            checkoutAttempts = newCheckoutAttempts,
            checkoutsHit = newCheckoutsHit,
            needsDoubleIn = newNeedsDoubleIn,
            history = updatedHistory
        )

        if (!isCheckout) {
            val nextActiveId = inactiveStats.playerId
            _state.value = if (activeId == currentState.player1Stats.playerId) {
                currentState.copy(
                    player1Stats = updatedActiveStats,
                    player2Stats = inactiveStats,
                    activePlayerId = nextActiveId
                )
            } else {
                currentState.copy(
                    player1Stats = inactiveStats,
                    player2Stats = updatedActiveStats,
                    activePlayerId = nextActiveId
                )
            }
            return committedRecords
        }

        // Handle Checkout & Leg/Set/Match Progression
        val bestLeg = minOf(updatedActiveStats.bestLegDarts ?: Int.MAX_VALUE, newCurrentLegDarts)
        val worstLeg = maxOf(updatedActiveStats.worstLegDarts ?: 0, newCurrentLegDarts)

        val legWinnerStats = updatedActiveStats.copy(
            legsWon = updatedActiveStats.legsWon + 1,
            totalLegsWon = updatedActiveStats.totalLegsWon + 1,
            bestLegDarts = bestLeg,
            worstLegDarts = worstLeg
        )
        val p1Id = currentState.player1Stats.playerId
        val p2Id = currentState.player2Stats.playerId
        val legLoserStats = if (activeId == p1Id) currentState.player2Stats else currentState.player1Stats
        val updatedLegLoserStats = legLoserStats.copy(
            totalLegsLost = legLoserStats.totalLegsLost + 1
        )

        val p1Stats = if (activeId == p1Id) legWinnerStats else updatedLegLoserStats
        val p2Stats = if (activeId == p2Id) legWinnerStats else updatedLegLoserStats

        val p1Legs = p1Stats.legsWon
        val p2Legs = p2Stats.legsWon
        val p1Sets = p1Stats.setsWon
        val p2Sets = p2Stats.setsWon
        val distance = currentState.matchDistance

        val winnerLegs = if (activeId == p1Id) p1Legs else p2Legs
        val loserLegs = if (activeId == p1Id) p2Legs else p1Legs

        if (distance.format == MatchFormatType.LEGS) {
            val targetLegs = (distance.bestOf / 2) + 1
            val isMatchWon = if (distance.twoClearLegsRule) {
                (winnerLegs >= targetLegs && winnerLegs - loserLegs >= 2) || winnerLegs == targetLegs + 3
            } else {
                winnerLegs == targetLegs
            }

            if (isMatchWon) {
                _state.value = currentState.copy(
                    phase = MatchPhase.MATCH_FINISHED,
                    winnerId = activeId,
                    player1Stats = p1Stats.copy(currentLegDarts = 0),
                    player2Stats = p2Stats.copy(currentLegDarts = 0)
                )
            } else {
                val nextLegStarterId = if (currentState.legStarterId == p1Id) p2Id else p1Id
                val initialNeedsDoubleIn = (format == MatchFormatType.SETS_DOUBLE_IN_OUT)
                val resetP1 = p1Stats.copy(remainingScore = 501, needsDoubleIn = initialNeedsDoubleIn, history = emptyList(), currentLegDarts = 0)
                val resetP2 = p2Stats.copy(remainingScore = 501, needsDoubleIn = initialNeedsDoubleIn, history = emptyList(), currentLegDarts = 0)
                _state.value = currentState.copy(
                    player1Stats = resetP1,
                    player2Stats = resetP2,
                    legStarterId = nextLegStarterId,
                    activePlayerId = nextLegStarterId,
                    currentLegNumber = currentState.currentLegNumber + 1
                )
            }
        } else {
            // Set-based formats
            val targetSets = (distance.bestOf / 2) + 1
            val targetLegsInSet = (distance.legsPerSet / 2) + 1
            val isDecidingSet = (p1Sets == targetSets - 1 && p2Sets == targetSets - 1 && distance.twoClearLegsRule)

            val isSetWon = if (isDecidingSet) {
                (winnerLegs >= targetLegsInSet && winnerLegs - loserLegs >= 2) || winnerLegs == targetLegsInSet + 3
            } else {
                winnerLegs == targetLegsInSet
            }

            if (isSetWon) {
                val newP1Sets = if (activeId == p1Id) p1Sets + 1 else p1Sets
                val newP2Sets = if (activeId == p2Id) p2Sets + 1 else p2Sets
                val winnerSets = if (activeId == p1Id) newP1Sets else newP2Sets
                val isMatchWon = winnerSets == targetSets

                val initialNeedsDoubleIn = (format == MatchFormatType.SETS_DOUBLE_IN_OUT)
                val resetP1 = p1Stats.copy(
                    setsWon = newP1Sets,
                    legsWon = 0,
                    remainingScore = 501,
                    needsDoubleIn = initialNeedsDoubleIn,
                    history = emptyList(),
                    currentLegDarts = 0
                )
                val resetP2 = p2Stats.copy(
                    setsWon = newP2Sets,
                    legsWon = 0,
                    remainingScore = 501,
                    needsDoubleIn = initialNeedsDoubleIn,
                    history = emptyList(),
                    currentLegDarts = 0
                )

                if (isMatchWon) {
                    _state.value = currentState.copy(
                        phase = MatchPhase.MATCH_FINISHED,
                        winnerId = activeId,
                        player1Stats = resetP1,
                        player2Stats = resetP2
                    )
                } else {
                    val nextSetStarterId = if (currentState.setStarterId == p1Id) p2Id else p1Id
                    _state.value = currentState.copy(
                        player1Stats = resetP1,
                        player2Stats = resetP2,
                        setStarterId = nextSetStarterId,
                        legStarterId = nextSetStarterId,
                        activePlayerId = nextSetStarterId,
                        currentSetNumber = currentState.currentSetNumber + 1,
                        currentLegNumber = 1
                    )
                }
            } else {
                // Set still running, next leg in set
                val nextLegStarterId = if (currentState.legStarterId == p1Id) p2Id else p1Id
                val initialNeedsDoubleIn = (format == MatchFormatType.SETS_DOUBLE_IN_OUT)
                val resetP1 = p1Stats.copy(remainingScore = 501, needsDoubleIn = initialNeedsDoubleIn, history = emptyList(), currentLegDarts = 0)
                val resetP2 = p2Stats.copy(remainingScore = 501, needsDoubleIn = initialNeedsDoubleIn, history = emptyList(), currentLegDarts = 0)
                _state.value = currentState.copy(
                    player1Stats = resetP1,
                    player2Stats = resetP2,
                    legStarterId = nextLegStarterId,
                    activePlayerId = nextLegStarterId,
                    currentLegNumber = currentState.currentLegNumber + 1
                )
            }
        }
        return committedRecords
    }

    internal companion object {
        internal const val TARGET_CHECKOUT_CIRCLE_RADIUS_MM = 80.0
        internal const val SETUP_CIRCLE_RADIUS_MM = 50.0
        private const val TARGET_CHECKOUT_CIRCLE_RADIUS_SQ_MM = TARGET_CHECKOUT_CIRCLE_RADIUS_MM * TARGET_CHECKOUT_CIRCLE_RADIUS_MM
        private const val SETUP_CIRCLE_RADIUS_SQ_MM = SETUP_CIRCLE_RADIUS_MM * SETUP_CIRCLE_RADIUS_MM
        private val BOARD_SECTORS = intArrayOf(20, 1, 18, 4, 13, 6, 10, 15, 2, 17, 3, 19, 7, 16, 8, 11, 14, 9, 12, 5)

        internal val OUTER_SINGLE_CENTERS_MM: Map<Int, Pair<Double, Double>> = BOARD_SECTORS.indices.associate { sectorIndex ->
            val sectorNumber = BOARD_SECTORS[sectorIndex]
            val angleRad = Math.toRadians(-90.0 + sectorIndex * 18.0)
            val x = BotThrowGenerator.RADIUS_OUTER_SINGLE_CENTER_MM * kotlin.math.cos(angleRad)
            val y = BotThrowGenerator.RADIUS_OUTER_SINGLE_CENTER_MM * kotlin.math.sin(angleRad)
            sectorNumber to Pair(x, y)
        }

        internal val DOUBLE_CENTERS_MM: Map<Int, Pair<Double, Double>> = BOARD_SECTORS.indices.associate { sectorIndex ->
            val sectorNumber = BOARD_SECTORS[sectorIndex]
            val angleRad = Math.toRadians(-90.0 + sectorIndex * 18.0)
            val x = BotThrowGenerator.RADIUS_DOUBLE_CENTER_MM * kotlin.math.cos(angleRad)
            val y = BotThrowGenerator.RADIUS_DOUBLE_CENTER_MM * kotlin.math.sin(angleRad)
            sectorNumber to Pair(x, y)
        }

        private data class TurnKey(
            val setNumber: Int,
            val legNumber: Int,
            val playerId: Long,
            val turnIndex: Int
        )

        internal fun isOneDartCheckoutPossible(remainingBeforeDart: Int): Boolean =
            remainingBeforeDart == 50 || (remainingBeforeDart in 2..40 && remainingBeforeDart % 2 == 0)

        private fun isWithinCircleMm(xMm: Double, yMm: Double, center: Pair<Double, Double>, radiusSqMm: Double): Boolean {
            val dx = xMm - center.first
            val dy = yMm - center.second
            return (dx * dx + dy * dy) <= radiusSqMm
        }

        private fun isCheckoutAttemptDart(remainingBefore: Int, dart: DartThrowInput): Boolean {
            if (!isOneDartCheckoutPossible(remainingBefore)) {
                return false
            }
            if (dart.hitX == null || dart.hitY == null) {
                return true
            }
            val hitXMm = dart.hitX.toDouble() * BotThrowGenerator.RADIUS_DOUBLE_OUTER_MM
            val hitYMm = dart.hitY.toDouble() * BotThrowGenerator.RADIUS_DOUBLE_OUTER_MM

            val targetCenter = if (remainingBefore == 50) {
                Pair(0.0, 0.0)
            } else {
                DOUBLE_CENTERS_MM.getValue(remainingBefore / 2)
            }
            if (isWithinCircleMm(hitXMm, hitYMm, targetCenter, TARGET_CHECKOUT_CIRCLE_RADIUS_SQ_MM)) {
                return true
            }

            for (sectorNumber in 1..20) {
                val remainingAfterSetup = remainingBefore - sectorNumber
                if (remainingAfterSetup in 2..40 && remainingAfterSetup % 2 == 0) {
                    if (isWithinCircleMm(hitXMm, hitYMm, OUTER_SINGLE_CENTERS_MM.getValue(sectorNumber), SETUP_CIRCLE_RADIUS_SQ_MM)) {
                        return false
                    }
                }
            }

            return true
        }

        private fun createInitialPlaceholderState(): MatchState {
            return MatchState(
                phase = MatchPhase.BULL_OFF,
                bullOffState = BullOffState(
                    firstThrowerId = 1L,
                    secondThrowerId = 2L,
                    currentThrowerId = 1L
                ),
                player1Stats = PlayerMatchStats(playerId = 1L),
                player2Stats = PlayerMatchStats(playerId = 2L),
                activePlayerId = 1L,
                legStarterId = 1L,
                setStarterId = 1L,
                matchDistance = MatchDistance(
                    bestOf = 11,
                    format = MatchFormatType.LEGS,
                    legsPerSet = 5
                ),
                winnerId = null
            )
        }
    }
}