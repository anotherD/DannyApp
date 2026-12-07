package com.walkon.app.domain.match

import com.walkon.app.domain.enums.MatchFormatType
import com.walkon.app.domain.model.MatchDistance
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BotCalibrationTest {

    private data class CalibrationResult(
        val level: Int,
        val skill: Int,
        val sigmaMm: Double,
        val targetAvg: String,
        val threeDartAvg: Double,
        val first9Avg: Double,
        val targetCheckout: String,
        val checkoutPct: Double,
        val count180PerLeg: Double,
        val avgDartsPerLeg: Double
    )

    @Test
    fun printCalibrationTable() {
        val configs = listOf(
            1 to 5,
            4 to 5,
            7 to 5,
            10 to 5,
            13 to 5,
            16 to 5,
            19 to 5,
            22 to 5,
            25 to 5,
            25 to 10
        )

        val targetCorridors = mapOf(
            (1 to 5) to ("~25" to "3-5%"),
            (4 to 5) to ("~33" to "6-9%"),
            (7 to 5) to ("~41" to "9-12%"),
            (10 to 5) to ("~50" to "12-16%"),
            (13 to 5) to ("~60" to "18-22%"),
            (16 to 5) to ("~70" to "23-27%"),
            (19 to 5) to ("~80" to "28-32%"),
            (22 to 5) to ("~86" to "31-35%"),
            (25 to 5) to ("~92" to "33-38%"),
            (25 to 10) to ("~100" to "37-43%")
        )

        val results = mutableListOf<CalibrationResult>()

        for ((level, skill) in configs) {
            val random = Random(42)
            val legsToSimulate = 1000
            val (targetAvg, targetCheckout) = checkNotNull(targetCorridors[level to skill])

            var totalPointsScored = 0L
            var totalDartsThrown = 0L
            var first9Points = 0L
            var first9Darts = 0L
            var totalCheckoutAttempts = 0L
            var totalCheckoutsHit = 0L
            var total180s = 0L
            var totalWinningLegDarts = 0L

            repeat(legsToSimulate) { legIndex ->
                val formP1 = BotThrowGenerator.rollDailyFormFactor(random)
                val formP2 = BotThrowGenerator.rollDailyFormFactor(random)

                val engine = MatchEngine()
                val matchDistance = MatchDistance(bestOf = 1, format = MatchFormatType.LEGS, legsPerSet = 1)
                engine.startMatchWithStarter(player1Id = 1L, player2Id = 2L, starterPlayerId = if (legIndex % 2 == 0) 1L else 2L, matchDistance = matchDistance)

                while (engine.state.value.phase == MatchPhase.IN_PROGRESS) {
                    val state = engine.state.value
                    val activeStats = state.activePlayerStats
                    val activeId = activeStats.playerId
                    val (isSetDart, isMatchDart) = state.isActivePlayerOnSetOrMatchDart()
                    val formFactor = if (activeId == 1L) formP1 else formP2

                    val plan = BotThrowGenerator.generateTurn(
                        remainingScore = activeStats.remainingScore,
                        hasDoubledIn = activeStats.hasDoubledIn,
                        format = MatchFormatType.LEGS,
                        careerLevel = level,
                        cpuSkill = skill,
                        dailyFormFactor = formFactor,
                        isSetDart = isSetDart,
                        isMatchDart = isMatchDart,
                        random = random
                    )

                    engine.commitTurn(plan.darts, plan.checkoutDartsInTurn)
                }

                val finalState = engine.state.value
                val p1 = finalState.player1Stats
                val p2 = finalState.player2Stats
                val winnerId = checkNotNull(finalState.winnerId)
                val winnerStats = finalState.getPlayerStats(winnerId)

                totalPointsScored += p1.totalPointsScored + p2.totalPointsScored
                totalDartsThrown += p1.totalDartsThrown + p2.totalDartsThrown
                first9Points += p1.first9Points + p2.first9Points
                first9Darts += p1.first9Darts + p2.first9Darts
                totalCheckoutAttempts += p1.checkoutAttempts + p2.checkoutAttempts
                totalCheckoutsHit += p1.checkoutsHit + p2.checkoutsHit
                total180s += p1.count180 + p2.count180
                totalWinningLegDarts += winnerStats.totalDartsThrown
            }

            val sigmaMm = BotThrowGenerator.calculateBaseSigmaMm(level, skill)
            val threeDartAvg = if (totalDartsThrown == 0L) 0.0 else (totalPointsScored.toDouble() / totalDartsThrown) * 3.0
            val first9Avg = if (first9Darts == 0L) 0.0 else (first9Points.toDouble() / first9Darts) * 3.0
            val checkoutPct = if (totalCheckoutAttempts == 0L) 0.0 else (totalCheckoutsHit.toDouble() / totalCheckoutAttempts) * 100.0
            val count180PerLeg = total180s.toDouble() / legsToSimulate
            val avgDartsPerLeg = totalWinningLegDarts.toDouble() / legsToSimulate

            results.add(
                CalibrationResult(
                    level = level,
                    skill = skill,
                    sigmaMm = sigmaMm,
                    targetAvg = targetAvg,
                    threeDartAvg = threeDartAvg,
                    first9Avg = first9Avg,
                    targetCheckout = targetCheckout,
                    checkoutPct = checkoutPct,
                    count180PerLeg = count180PerLeg,
                    avgDartsPerLeg = avgDartsPerLeg
                )
            )
        }

        println("=== BOT KALIBRIERUNG (1.000 Legs pro Stufe) ===")
        println("-----------------------------------------------------------------------------------------------------------------------------------")
        println(String.format("%-7s | %-5s | %-9s | %-8s | %-11s | %-11s | %-10s | %-10s | %-10s | %-12s", "Level", "Skill", "Sigma(mm)", "Soll-Avg", "3-Dart-Avg", "First-9-Avg", "Soll-Chk-%", "Checkout-%", "180s/Leg", "Ø Darts/Leg"))
        println("-----------------------------------------------------------------------------------------------------------------------------------")
        for (res in results) {
            println(
                String.format(
                    "Level %-2d | %-5d | %-9.2f | %-8s | %-11.2f | %-11.2f | %-10s | %-9.1f%% | %-10.3f | %-12.2f",
                    res.level, res.skill, res.sigmaMm, res.targetAvg, res.threeDartAvg, res.first9Avg, res.targetCheckout, res.checkoutPct, res.count180PerLeg, res.avgDartsPerLeg
                )
            )
        }
        println("-----------------------------------------------------------------------------------------------------------------------------------")

        // 1. Check monotonic increase of 3-Dart-Average
        for (i in 0 until results.size - 1) {
            val current = results[i]
            val next = results[i + 1]
            assertTrue(
                "3-Dart-Average sollte monoton steigen, war aber Level ${current.level} (Skill ${current.skill}) = ${current.threeDartAvg} vs. Level ${next.level} (Skill ${next.skill}) = ${next.threeDartAvg}",
                next.threeDartAvg > current.threeDartAvg
            )
        }

        // 2. Check Level 1 Corridor: ~20-30 Avg
        val lvl1 = results.first { it.level == 1 && it.skill == 5 }
        assertTrue("Level 1 3-Dart-Avg (${lvl1.threeDartAvg}) sollte im Bereich 20..30 liegen", lvl1.threeDartAvg in 20.0..30.0)

        // 3. Check Level 10 Corridor: ~46-56 Avg, ~11-19% Checkout %
        val lvl10 = results.first { it.level == 10 && it.skill == 5 }
        assertTrue("Level 10 3-Dart-Avg (${lvl10.threeDartAvg}) sollte im Bereich 46..56 liegen", lvl10.threeDartAvg in 46.0..56.0)
        assertTrue("Level 10 Checkout-% (${lvl10.checkoutPct}) sollte im Bereich 11..19% liegen", lvl10.checkoutPct in 11.0..19.0)

        // 4. Check Level 25 / Skill 10 Corridor: ~93-106 Avg, ~36-48% Checkout %
        val lvl25Max = results.first { it.level == 25 && it.skill == 10 }
        assertTrue("Level 25/10 3-Dart-Avg (${lvl25Max.threeDartAvg}) sollte im Bereich 93..106 liegen", lvl25Max.threeDartAvg in 93.0..106.0)
        assertTrue("Level 25/10 Checkout-% (${lvl25Max.checkoutPct}) sollte im Bereich 36..48% liegen", lvl25Max.checkoutPct in 36.0..48.0)
    }
}