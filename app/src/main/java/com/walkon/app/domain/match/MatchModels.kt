package com.walkon.app.domain.match

import com.walkon.app.domain.enums.MatchFormatType
import com.walkon.app.domain.model.MatchDistance

/**
 * Represents a single dart thrown by a player.
 *
 * @property sector Descriptor of the board sector (e.g., "T20", "D16", "S5", "25", "Bull", "MISS").
 * @property score Numeric point value of the throw (0..60).
 * @property isDouble True if the throw hit a double ring sector.
 * @property isBullseye True if the throw hit the inner bullseye (50 points).
 */
data class DartThrowInput(
    val sector: String,
    val score: Int,
    val isDouble: Boolean,
    val isBullseye: Boolean,
    val hitX: Float? = null,
    val hitY: Float? = null
) {
    /**
     * Checks if this dart is a valid double-out finish (Double ring or Bullseye).
     * Note: Outer Bull ("25") explicitly does not count as a double-out finish.
     */
    fun isValidDoubleOut(): Boolean = isDouble || isBullseye

    /**
     * Checks if this dart is a valid double-in entry (Double ring or Bullseye).
     */
    fun isValidDoubleIn(): Boolean = isDouble || isBullseye
}

/**
 * Historical record of a completed turn within the current leg.
 *
 * @property remainingAfter Score remaining for the player after this turn.
 * @property scored Total points scored in this turn (0 if bust).
 * @property isBust True if the turn resulted in a bust.
 * @property isCheckout True if the turn completed a leg checkout.
 */
data class TurnHistoryEntry(
    val remainingAfter: Int,
    val scored: Int,
    val isBust: Boolean,
    val isCheckout: Boolean
)

/**
 * Comprehensive match statistics for a single player.
 *
 * @property playerId Unique identifier of the player.
 * @property remainingScore Current score remaining in the active leg (starts at 501).
 * @property setsWon Total sets won in the match.
 * @property legsWon Total legs won in the active set (or match if leg format).
 * @property totalPointsScored Cumulative points scored across all valid darts in the match.
 * @property totalDartsThrown Cumulative darts thrown across all legs in the match.
 * @property first9Points Cumulative points scored in the first 9 darts of all legs.
 * @property first9Darts Cumulative darts thrown in the first 9 darts of all legs.
 * @property count100Plus Count of 3-dart scores between 100 and 139.
 * @property count140Plus Count of 3-dart scores between 140 and 179.
 * @property count180 Count of maximum 3-dart scores of 180.
 * @property highFinish Highest checkout score achieved in the match.
 * @property checkoutAttempts Total number of darts thrown with a checkout opportunity.
 * @property checkoutsHit Total successful checkouts.
 * @property needsDoubleIn True if the player still needs to hit a double/bullseye to start scoring in the current leg.
 * @property history Turn history entries for the current active leg.
 */
data class PlayerMatchStats(
    val playerId: Long,
    val remainingScore: Int = 501,
    val setsWon: Int = 0,
    val legsWon: Int = 0,
    val totalLegsWon: Int = 0,
    val totalLegsLost: Int = 0,
    val currentLegDarts: Int = 0,
    val bestLegDarts: Int? = null,
    val worstLegDarts: Int? = null,
    val pointsTill170: Int = 0,
    val dartsTill170: Int = 0,
    val pointsTill100: Int = 0,
    val dartsTill100: Int = 0,
    val totalPointsScored: Int = 0,
    val totalDartsThrown: Int = 0,
    val first9Points: Int = 0,
    val first9Darts: Int = 0,
    val count60Plus: Int = 0,
    val count80Plus: Int = 0,
    val count100Plus: Int = 0,
    val count120Plus: Int = 0,
    val count140Plus: Int = 0,
    val count160Plus: Int = 0,
    val count180: Int = 0,
    val count100PlusFinishes: Int = 0,
    val legsWonAgainstThrow: Int = 0,
    val highFinish: Int = 0,
    val checkoutAttempts: Int = 0,
    val checkoutsHit: Int = 0,
    val needsDoubleIn: Boolean = false,
    val history: List<TurnHistoryEntry> = emptyList()
) {
    /**
     * Overall 3-dart average score for the match.
     */
    val threeDartAverage: Double
        get() = if (totalDartsThrown == 0) 0.0 else (totalPointsScored.toDouble() / totalDartsThrown) * 3.0

    /**
     * Average score over the first 9 darts thrown across all legs.
     */
    val first9Average: Double
        get() = if (first9Darts == 0) 0.0 else (first9Points.toDouble() / first9Darts) * 3.0

    /**
     * Checkout success percentage (0..100).
     */
    val checkoutPercentage: Int
        get() = if (checkoutAttempts == 0) 0 else ((checkoutsHit.toDouble() / checkoutAttempts) * 100.0).toInt()

    /**
     * Scoring average when remaining score is > 170.
     */
    val scoringAverage170: Double
        get() = if (dartsTill170 == 0) 0.0 else (pointsTill170.toDouble() / dartsTill170) * 3.0

    /**
     * Scoring average when remaining score is > 100.
     */
    val scoringAverage100: Double
        get() = if (dartsTill100 == 0) 0.0 else (pointsTill100.toDouble() / dartsTill100) * 3.0
}

/**
 * Phase of the 501 Darts match.
 */
enum class MatchPhase {
    BULL_OFF,
    IN_PROGRESS,
    MATCH_FINISHED
}

/**
 * State tracking for the PDC Bull-Off procedure before match start.
 *
 * @property firstThrowerId Player ID who throws first in the current bull-off round.
 * @property secondThrowerId Player ID who throws second in the current bull-off round.
 * @property currentThrowerId Player ID expected to throw next.
 * @property firstThrowScore Score achieved by the first thrower (50, 25, or 0), or null if pending.
 * @property roundNumber Round number of the bull-off (increments on tie).
 */
data class BullOffState(
    val firstThrowerId: Long,
    val secondThrowerId: Long,
    val currentThrowerId: Long,
    val firstThrowScore: Int? = null,
    val roundNumber: Int = 1
)

/**
 * Non-mutating preview evaluation of a turn.
 *
 * @property isFinishedEarly True if the turn ended early (due to Bust or Checkout before 3 darts).
 * @property isCheckout True if the turn produces a successful checkout.
 * @property isBust True if the turn results in a bust.
 * @property previewRemaining Predicted score remaining after evaluating the turn.
 * @property dartsUsed Number of darts evaluated in this turn (1..3).
 * @property maxPossibleCheckoutDarts Maximum number of darts thrown when a 1-dart checkout was possible immediately before the throw.
 */
data class TurnEvaluation(
    val isFinishedEarly: Boolean,
    val isCheckout: Boolean,
    val isBust: Boolean,
    val previewRemaining: Int,
    val dartsUsed: Int,
    val maxPossibleCheckoutDarts: Int,
    val estimatedCheckoutDarts: Int
)

/**
 * Complete immutable state snapshot of an active or completed darts match.
 *
 * @property phase Current lifecycle phase of the match.
 * @property bullOffState Active bull-off state during [MatchPhase.BULL_OFF], null otherwise.
 * @property player1Stats Match statistics for player 1.
 * @property player2Stats Match statistics for player 2.
 * @property activePlayerId Player ID whose turn it currently is.
 * @property legStarterId Player ID who threw first in the current leg.
 * @property setStarterId Player ID who threw first in the current set.
 * @property matchDistance Target distance configuration for legs/sets.
 * @property winnerId Player ID of the match winner during [MatchPhase.MATCH_FINISHED], null otherwise.
 * @property currentSetNumber Current set number (1-based).
 * @property currentLegNumber Current leg number in the active set or match (1-based).
 */
data class MatchState(
    val phase: MatchPhase,
    val bullOffState: BullOffState?,
    val player1Stats: PlayerMatchStats,
    val player2Stats: PlayerMatchStats,
    val activePlayerId: Long,
    val legStarterId: Long,
    val setStarterId: Long,
    val matchDistance: MatchDistance,
    val winnerId: Long?,
    val currentSetNumber: Int = 1,
    val currentLegNumber: Int = 1
) {
    /**
     * Returns the [PlayerMatchStats] for the currently active player.
     */
    val activePlayerStats: PlayerMatchStats
        get() = if (activePlayerId == player1Stats.playerId) player1Stats else player2Stats

    /**
     * Returns the [PlayerMatchStats] for the currently inactive player.
     */
    val inactivePlayerStats: PlayerMatchStats
        get() = if (activePlayerId == player1Stats.playerId) player2Stats else player1Stats

    /**
     * Retrieves stats for a player by ID.
     */
    fun getPlayerStats(playerId: Long): PlayerMatchStats {
        return when (playerId) {
            player1Stats.playerId -> player1Stats
            player2Stats.playerId -> player2Stats
            else -> error("Spieler-ID $playerId gehört nicht zu diesem Match (Spieler 1: ${player1Stats.playerId}, Spieler 2: ${player2Stats.playerId}).")
        }
    }

    /**
     * Determines whether a leg win by the active player would win the current set and/or the match.
     *
     * @return A Pair where first is isSetDart and second is isMatchDart.
     */
    fun isActivePlayerOnSetOrMatchDart(): Pair<Boolean, Boolean> {
        if (phase != MatchPhase.IN_PROGRESS) return Pair(false, false)

        val activeStats = activePlayerStats
        val inactiveStats = inactivePlayerStats
        val potentialWinnerLegs = activeStats.legsWon + 1
        val loserLegs = inactiveStats.legsWon

        return if (matchDistance.format == MatchFormatType.LEGS) {
            val targetLegs = (matchDistance.bestOf / 2) + 1
            val isMatchWon = if (matchDistance.twoClearLegsRule) {
                (potentialWinnerLegs >= targetLegs && potentialWinnerLegs - loserLegs >= 2) || potentialWinnerLegs == targetLegs + 3
            } else {
                potentialWinnerLegs == targetLegs
            }
            Pair(false, isMatchWon)
        } else {
            val targetSets = (matchDistance.bestOf / 2) + 1
            val targetLegsInSet = (matchDistance.legsPerSet / 2) + 1
            val isDecidingSet = (activeStats.setsWon == targetSets - 1 && inactiveStats.setsWon == targetSets - 1 && matchDistance.twoClearLegsRule)

            val isSetWon = if (isDecidingSet) {
                (potentialWinnerLegs >= targetLegsInSet && potentialWinnerLegs - loserLegs >= 2) || potentialWinnerLegs == targetLegsInSet + 3
            } else {
                potentialWinnerLegs == targetLegsInSet
            }

            if (isSetWon) {
                val isMatchWon = (activeStats.setsWon + 1 == targetSets)
                Pair(true, isMatchWon)
            } else {
                Pair(false, false)
            }
        }
    }
}

/**
 * Record of a single committed dart throw within a turn.
 */
data class CommittedDartRecord(
    val playerId: Long,
    val setNumber: Int,
    val legNumber: Int,
    val turnIndex: Int,
    val dartIndex: Int,
    val sector: String,
    val score: Int,
    val hitX: Float?,
    val hitY: Float?,
    val remainingBefore: Int,
    val remainingAfter: Int,
    val isBust: Boolean,
    val isCheckout: Boolean,
    val isCheckoutAttempt: Boolean,
    val isLegStarter: Boolean
)

