package com.walkon.app.domain.usecase

import com.walkon.app.data.db.TournamentRepository
import com.walkon.app.data.db.USER_ID
import com.walkon.app.data.db.UserThrowWithMatchTimestamp
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.roundToInt

private const val TOP_CHECKOUTS_LIMIT = 5

enum class StatsPeriodGranularity {
    DAY,
    MONTH,
    YEAR
}

data class DoubleCheckoutCount(
    val sector: String,
    val count: Int
) {
    init {
        require(sector.isNotBlank()) { "Sector must not be blank" }
        require(count >= 0) { "Count cannot be negative, got $count" }
    }
}

data class CareerPeriodStatsColumn(
    val periodKey: String,
    val epochStartMillis: Long,
    val matchesPlayed: Int,
    val matchesWon: Int,
    val matchWinPercentage: Int?,
    val setsPlayed: Int,
    val setsWon: Int,
    val setWinPercentage: Int?,
    val legsPlayed: Int,
    val legsWon: Int,
    val legWinPercentage: Int?,
    val holdPercentage: Int?,
    val breakPercentage: Int?,
    val dartsThrown: Int,
    val threeDartAverage: Double?,
    val first9Average: Double?,
    val averageTill170: Double?,
    val averageTill100: Double?,
    val dartsPerLeg: Double?,
    val firstDartAverage: Double?,
    val secondDartAverage: Double?,
    val thirdDartAverage: Double?,
    val bestLegDarts: Int?,
    val bestLegAverage: Double?,
    val highestTurnScore: Int?,
    val highestCheckout: Int?,
    val checkoutsHit: Int,
    val checkoutAttempts: Int,
    val checkoutPercentage: Int?,
    val averageCheckoutScore: Double?,
    val topCheckoutDoubles: List<DoubleCheckoutCount>,
    val checkoutPercentDart1: Int?,
    val checkoutPercentDart2: Int?,
    val checkoutPercentDart3: Int?,
    val totalDurationMillis: Long
) {
    init {
        require(periodKey.isNotBlank()) { "periodKey must not be blank" }
        require(matchesPlayed >= 0) { "matchesPlayed cannot be negative, got $matchesPlayed" }
        require(matchesWon >= 0) { "matchesWon cannot be negative, got $matchesWon" }
        require(setsPlayed >= 0) { "setsPlayed cannot be negative, got $setsPlayed" }
        require(setsWon >= 0) { "setsWon cannot be negative, got $setsWon" }
        require(legsPlayed >= 0) { "legsPlayed cannot be negative, got $legsPlayed" }
        require(legsWon >= 0) { "legsWon cannot be negative, got $legsWon" }
        require(dartsThrown >= 0) { "dartsThrown cannot be negative, got $dartsThrown" }
        require(checkoutsHit >= 0) { "checkoutsHit cannot be negative, got $checkoutsHit" }
        require(checkoutAttempts >= 0) { "checkoutAttempts cannot be negative, got $checkoutAttempts" }
        require(totalDurationMillis >= 0L) { "totalDurationMillis cannot be negative, got $totalDurationMillis" }
    }
}

class GetCareerPeriodStatsUseCase(
    private val tournamentRepository: TournamentRepository
) {

    private data class PeriodInfo(
        val key: String,
        val epochStartMillis: Long
    )

    private data class TurnKey(
        val matchId: Long,
        val setNumber: Int,
        val legNumber: Int,
        val turnIndex: Int
    )

    suspend operator fun invoke(
        careerId: Long,
        granularity: StatsPeriodGranularity,
        userId: Long = USER_ID
    ): List<CareerPeriodStatsColumn> {
        require(careerId > 0L) { "Ungültige Karriere-ID: $careerId" }

        val matchStatsList = tournamentRepository.getCompletedUserMatchStatsForCareer(careerId, userId)
        val throwsList = tournamentRepository.getCompletedUserThrowsForCareer(careerId, userId)

        val validStatsList = matchStatsList.filter { it.completedAt != null }
        val validThrowsList = throwsList.filter { it.completedAt != null }

        if (validStatsList.isEmpty() && validThrowsList.isEmpty()) {
            return emptyList()
        }

        val zoneId = ZoneId.systemDefault()

        fun getPeriodInfo(completedAt: Long): PeriodInfo {
            val date = Instant.ofEpochMilli(completedAt).atZone(zoneId).toLocalDate()
            return when (granularity) {
                StatsPeriodGranularity.DAY -> {
                    PeriodInfo(
                        key = date.toString(),
                        epochStartMillis = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
                    )
                }
                StatsPeriodGranularity.MONTH -> {
                    val yearMonth = YearMonth.from(date)
                    PeriodInfo(
                        key = yearMonth.toString(),
                        epochStartMillis = yearMonth.atDay(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                    )
                }
                StatsPeriodGranularity.YEAR -> {
                    val year = date.year
                    PeriodInfo(
                        key = year.toString(),
                        epochStartMillis = LocalDate.of(year, 1, 1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                    )
                }
            }
        }

        val statsByPeriodKey = validStatsList.groupBy { getPeriodInfo(it.completedAt!!).key }
        val throwsByPeriodKey = validThrowsList.groupBy { getPeriodInfo(it.completedAt!!).key }

        val allPeriodKeys = (statsByPeriodKey.keys + throwsByPeriodKey.keys).distinct()

        val columns = allPeriodKeys.map { key ->
            val statsForPeriod = statsByPeriodKey[key] ?: emptyList()
            val throwsForPeriod = throwsByPeriodKey[key] ?: emptyList()

            val representativeTimestamp = statsForPeriod.firstOrNull()?.completedAt
                ?: throwsForPeriod.first().completedAt!!
            val periodInfo = getPeriodInfo(representativeTimestamp)

            val matchesPlayed = statsForPeriod.size
            val matchesWon = statsForPeriod.count { it.winnerId == userId }
            val matchWinPercentage = if (matchesPlayed == 0) null else ((matchesWon.toDouble() / matchesPlayed) * 100.0).roundToInt()

            val setsWon = statsForPeriod.sumOf { it.stats.setsWon }
            val setsLost = statsForPeriod.sumOf { it.stats.setsLost }
            val setsPlayed = setsWon + setsLost
            val setWinPercentage = if (setsPlayed == 0) null else ((setsWon.toDouble() / setsPlayed) * 100.0).roundToInt()

            val legsWon = statsForPeriod.sumOf { it.stats.legsWon }
            val legsLost = statsForPeriod.sumOf { it.stats.legsLost }
            val legsPlayed = legsWon + legsLost
            val legWinPercentage = if (legsPlayed == 0) null else ((legsWon.toDouble() / legsPlayed) * 100.0).roundToInt()

            val legsByLegKey = throwsForPeriod.groupBy {
                Triple(it.dartThrow.matchId, it.dartThrow.setNumber, it.dartThrow.legNumber)
            }
            var totalUserStarterLegs = 0
            var wonUserStarterLegs = 0
            var totalOpponentStarterLegs = 0
            var wonOpponentStarterLegs = 0

            for ((_, legThrows) in legsByLegKey) {
                val legWon = legThrows.any { it.dartThrow.isCheckout }
                val firstUserThrow = legThrows.minByOrNull { it.dartThrow.turnIndex * 10 + it.dartThrow.dartIndex }
                if (firstUserThrow != null) {
                    if (firstUserThrow.dartThrow.isLegStarter) {
                        totalUserStarterLegs++
                        if (legWon) {
                            wonUserStarterLegs++
                        }
                    } else {
                        totalOpponentStarterLegs++
                        if (legWon) {
                            wonOpponentStarterLegs++
                        }
                    }
                }
            }

            val holdPercentage = if (totalUserStarterLegs == 0) {
                null
            } else {
                ((wonUserStarterLegs.toDouble() / totalUserStarterLegs) * 100.0).roundToInt()
            }

            val breakPercentage = if (totalOpponentStarterLegs == 0) {
                null
            } else {
                ((wonOpponentStarterLegs.toDouble() / totalOpponentStarterLegs) * 100.0).roundToInt()
            }

            val dartsThrown = statsForPeriod.sumOf { it.stats.totalDartsThrown }
            val totalPointsScored = statsForPeriod.sumOf { it.stats.totalPointsScored }

            val threeDartAverage = if (dartsThrown == 0) {
                null
            } else {
                (totalPointsScored.toDouble() / dartsThrown) * 3.0
            }

            // First 9 average
            val first9Average = if (throwsForPeriod.isNotEmpty()) {
                val throwsByLeg = throwsForPeriod.groupBy {
                    Triple(it.dartThrow.matchId, it.dartThrow.setNumber, it.dartThrow.legNumber)
                }
                var first9Points = 0
                var first9Darts = 0
                for ((_, legThrows) in throwsByLeg) {
                    val sortedLegThrows = legThrows.sortedWith(
                        compareBy<UserThrowWithMatchTimestamp> { it.dartThrow.turnIndex }
                            .thenBy { it.dartThrow.dartIndex }
                    ).take(9)

                    for (item in sortedLegThrows) {
                        first9Darts++
                        first9Points += if (item.dartThrow.isBust) 0 else item.dartThrow.score
                    }
                }
                if (first9Darts == 0) null else (first9Points.toDouble() / first9Darts) * 3.0
            } else {
                val validFirst9Stats = statsForPeriod.filter { it.stats.first9Average > 0.0 }
                if (validFirst9Stats.isNotEmpty()) {
                    validFirst9Stats.map { it.stats.first9Average }.average()
                } else null
            }

            // Average till 170
            val pointsTill170 = statsForPeriod.sumOf { it.stats.pointsTill170 }
            val dartsTill170 = statsForPeriod.sumOf { it.stats.dartsTill170 }
            val averageTill170 = if (dartsTill170 == 0) null else (pointsTill170.toDouble() / dartsTill170) * 3.0

            // Average till 100
            val pointsTill100 = statsForPeriod.sumOf { it.stats.pointsTill100 }
            val dartsTill100 = statsForPeriod.sumOf { it.stats.dartsTill100 }
            val averageTill100 = if (dartsTill100 == 0) null else (pointsTill100.toDouble() / dartsTill100) * 3.0

            // Darts per leg
            val dartsPerLeg = if (legsPlayed == 0) null else dartsThrown.toDouble() / legsPlayed

            // Single dart averages
            fun calculateDartAverage(targetDartIndex: Int): Double? {
                if (throwsForPeriod.isEmpty()) return null
                val turns = throwsForPeriod.groupBy {
                    TurnKey(it.dartThrow.matchId, it.dartThrow.setNumber, it.dartThrow.legNumber, it.dartThrow.turnIndex)
                }
                var totalScore = 0
                var count = 0
                for ((_, turnThrows) in turns) {
                    val isBustTurn = turnThrows.any { it.dartThrow.isBust }
                    val dartThrow = turnThrows.find { it.dartThrow.dartIndex == targetDartIndex }
                    if (dartThrow != null) {
                        count++
                        totalScore += if (isBustTurn) 0 else dartThrow.dartThrow.score
                    }
                }
                return if (count == 0) null else totalScore.toDouble() / count
            }

            val firstDartAverage = calculateDartAverage(1)
            val secondDartAverage = calculateDartAverage(2)
            val thirdDartAverage = calculateDartAverage(3)

            // Best leg darts & average
            val bestLegDarts = statsForPeriod.mapNotNull { it.stats.bestLegDarts }.minOrNull()
            val bestLegAverage = if (bestLegDarts == null || bestLegDarts <= 0) {
                null
            } else {
                501.0 * 3.0 / bestLegDarts
            }

            // Highest turn score
            val highestTurnScoreFromThrows = if (throwsForPeriod.isNotEmpty()) {
                val turns = throwsForPeriod.groupBy {
                    TurnKey(it.dartThrow.matchId, it.dartThrow.setNumber, it.dartThrow.legNumber, it.dartThrow.turnIndex)
                }
                turns.values.mapNotNull { turnThrows ->
                    if (turnThrows.any { it.dartThrow.isBust }) {
                        null
                    } else {
                        turnThrows.sumOf { it.dartThrow.score }
                    }
                }.maxOrNull()
            } else null

            val matchesWithThrows = throwsForPeriod.map { it.dartThrow.matchId }.toSet()
            val statsWithoutThrows = statsForPeriod.filter { it.stats.matchId !in matchesWithThrows }
            val highestTurnScoreFromStats = statsWithoutThrows.mapNotNull { stats ->
                when {
                    stats.stats.count180 > 0 -> 180
                    stats.stats.count160Plus > 0 -> 160
                    stats.stats.count140Plus > 0 -> 140
                    stats.stats.count120Plus > 0 -> 120
                    stats.stats.count100Plus > 0 -> 100
                    stats.stats.count80Plus > 0 -> 80
                    stats.stats.count60Plus > 0 -> 60
                    else -> null
                }
            }.maxOrNull()

            val highestTurnScore = listOfNotNull(highestTurnScoreFromThrows, highestTurnScoreFromStats).maxOrNull()

            // Highest checkout
            val maxHighFinish = statsForPeriod.map { it.stats.highFinish }.maxOrNull() ?: 0
            val highestCheckout = if (maxHighFinish > 0) maxHighFinish else null

            // Checkouts hit & attempts
            val checkoutsHit = statsForPeriod.sumOf { it.stats.checkoutsHit }
            val checkoutAttempts = statsForPeriod.sumOf { it.stats.checkoutAttempts }
            val checkoutPercentage = if (checkoutAttempts == 0) {
                null
            } else {
                ((checkoutsHit.toDouble() / checkoutAttempts) * 100.0).roundToInt()
            }

            // Average checkout score
            val checkoutThrows = throwsForPeriod.filter { it.dartThrow.isCheckout }
            val averageCheckoutScore = if (checkoutThrows.isEmpty()) {
                null
            } else {
                checkoutThrows.map { it.dartThrow.remainingBefore }.average()
            }

            // Top checkout doubles
            val topCheckoutDoubles = checkoutThrows
                .groupBy { it.dartThrow.sector }
                .map { (sector, items) -> DoubleCheckoutCount(sector, items.size) }
                .sortedWith(
                    compareByDescending<DoubleCheckoutCount> { it.count }
                        .thenBy { it.sector }
                )
                .take(TOP_CHECKOUTS_LIMIT)

            // Checkout percentages per dart
            fun calculateCheckoutPercentForDart(targetDartIndex: Int): Int? {
                if (throwsForPeriod.isEmpty()) return null
                val attempts = throwsForPeriod.filter {
                    it.dartThrow.isCheckoutAttempt && it.dartThrow.dartIndex == targetDartIndex
                }
                if (attempts.isEmpty()) return null
                val hits = attempts.count { it.dartThrow.isCheckout }
                return ((hits.toDouble() / attempts.size) * 100.0).roundToInt()
            }

            val checkoutPercentDart1 = calculateCheckoutPercentForDart(1)
            val checkoutPercentDart2 = calculateCheckoutPercentForDart(2)
            val checkoutPercentDart3 = calculateCheckoutPercentForDart(3)

            // Total duration in millis
            val totalDurationMillis = statsForPeriod.sumOf { it.durationMillis }

            CareerPeriodStatsColumn(
                periodKey = key,
                epochStartMillis = periodInfo.epochStartMillis,
                matchesPlayed = matchesPlayed,
                matchesWon = matchesWon,
                matchWinPercentage = matchWinPercentage,
                setsPlayed = setsPlayed,
                setsWon = setsWon,
                setWinPercentage = setWinPercentage,
                legsPlayed = legsPlayed,
                legsWon = legsWon,
                legWinPercentage = legWinPercentage,
                holdPercentage = holdPercentage,
                breakPercentage = breakPercentage,
                dartsThrown = dartsThrown,
                threeDartAverage = threeDartAverage,
                first9Average = first9Average,
                averageTill170 = averageTill170,
                averageTill100 = averageTill100,
                dartsPerLeg = dartsPerLeg,
                firstDartAverage = firstDartAverage,
                secondDartAverage = secondDartAverage,
                thirdDartAverage = thirdDartAverage,
                bestLegDarts = bestLegDarts,
                bestLegAverage = bestLegAverage,
                highestTurnScore = highestTurnScore,
                highestCheckout = highestCheckout,
                checkoutsHit = checkoutsHit,
                checkoutAttempts = checkoutAttempts,
                checkoutPercentage = checkoutPercentage,
                averageCheckoutScore = averageCheckoutScore,
                topCheckoutDoubles = topCheckoutDoubles,
                checkoutPercentDart1 = checkoutPercentDart1,
                checkoutPercentDart2 = checkoutPercentDart2,
                checkoutPercentDart3 = checkoutPercentDart3,
                totalDurationMillis = totalDurationMillis
            )
        }

        return columns.sortedByDescending { it.epochStartMillis }
    }
}
