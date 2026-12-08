package com.walkon.app.domain.match

import com.walkon.app.domain.enums.MatchFormatType
import com.walkon.app.domain.model.MatchDistance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BotCalibrationTest {

    companion object {
        private const val LEGS_PER_CONFIG = 10_000
    }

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
        val configs = listOf( // level -> skill
            1 to 1,
            1 to 5,
            1 to 10,
            2 to 5,
            3 to 5,
            4 to 5,
            5 to 1,
            5 to 5,
            5 to 10,
            6 to 5,
            7 to 5,
            8 to 5,
            9 to 1,
            9 to 3,
            9 to 5,
            9 to 6,
            9 to 8,
            9 to 10,
            10 to 1,
            10 to 3,
            10 to 4,
            10 to 5,
            10 to 6,
            10 to 8,
            10 to 10,
            11 to 1,
            11 to 3,
            11 to 4,
            11 to 5,
            11 to 6,
            11 to 8,
            11 to 10,
            12 to 5,
            13 to 5,
            14 to 5,
            15 to 5,
            16 to 5,
            17 to 5,
            18 to 1,
            18 to 5,
            18 to 10,
            19 to 5,
            20 to 5,
            21 to 5,
            22 to 5,
            23 to 5,
            24 to 5,
            25 to 1,
            25 to 5,
            25 to 10
        )

        /**
         * Kalibrierungs-Zielkorridore für alle 25 Karriere-Level sowie Skill-Spreizungen.
         * - Das Karriere-Level (1–25) steigt in ca. 3-Average-Schritten an, damit der Spieler
         *   bei eigener Leistungssteigerung beim Saisonwechsel passend hochstufen kann.
         * - Ein SkillLevel-Punkt (1..10) entspricht im BotThrowGenerator 0.6 Karriere-Leveln
         *   (Gesamtspreizung Skill 1..10 = 5.4 Karriere-Level), sodass Level 23–25 realistisches
         *   PDC-Tour-Niveau (~86–100 Avg) abbilden und die Checkout-Korridore aus empirischen
         *   Amateur-/Liga-/PDC-Statistiken stammen.
         */
        val targetCorridors = mapOf(
            (1 to 5) to ("~25" to "3-5%"),
            (2 to 5) to ("~28" to "4-6%"),
            (3 to 5) to ("~31" to "5-7%"),
            (4 to 5) to ("~34" to "6-9%"),
            (5 to 5) to ("~37" to "7-10%"),
            (6 to 5) to ("~40" to "8-11%"),
            (7 to 5) to ("~43" to "9-12%"),
            (8 to 5) to ("~46" to "10-14%"),
            (9 to 5) to ("~49" to "11-15%"),
            (10 to 5) to ("~52" to "12-16%"),
            (11 to 5) to ("~55" to "14-18%"),
            (12 to 5) to ("~58" to "16-20%"),
            (13 to 5) to ("~61" to "18-22%"),
            (14 to 5) to ("~64" to "19-23%"),
            (15 to 5) to ("~67" to "21-25%"),
            (16 to 5) to ("~70" to "23-27%"),
            (17 to 5) to ("~73" to "25-29%"),
            (18 to 5) to ("~76" to "27-31%"),
            (19 to 5) to ("~79" to "28-32%"),
            (20 to 5) to ("~82" to "29-33%"),
            (21 to 5) to ("~84" to "30-34%"),
            (22 to 5) to ("~86" to "31-35%"),
            (23 to 5) to ("~88" to "32-36%"),
            (24 to 5) to ("~90" to "33-37%"),
            (25 to 1) to ("~85" to "30-34%"),
            (25 to 5) to ("~93" to "33-38%"),
            (25 to 10) to ("~100" to "37-43%")
        )

        val results = mutableListOf<CalibrationResult>()

        for ((level, skill) in configs) {
            val random = Random(42)
            val legsToSimulate = LEGS_PER_CONFIG
            val (targetAvg, targetCheckout) = targetCorridors[level to skill] ?: ("-" to "-")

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
                        needsDoubleIn = activeStats.needsDoubleIn,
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

        println("=== BOT KALIBRIERUNG ($LEGS_PER_CONFIG Legs pro Stufe) ===")
        println("-----------------------------------------------------------------------------------------------------------------------------------")
        println(String.format("%-8s | %-5s | %-9s | %-8s | %-11s | %-11s | %-10s | %-10s | %-10s | %-12s", "Level", "Skill", "Sigma(mm)", "Soll-Avg", "3-Dart-Avg", "First-9-Avg", "Soll-Chk-%", "Checkout-%", "180s/Leg", "Ø Darts/Leg"))
        println("-----------------------------------------------------------------------------------------------------------------------------------")
        var previousLevel = -1
        for (res in results) {
            if (previousLevel != -1 && res.level != previousLevel) {
                println("-----------------------------------------------------------------------------------------------------------------------------------")
            }
            previousLevel = res.level
            println(
                String.format(
                    "Level %-2d | %-5d | %-9.2f | %-8s | %-11.2f | %-11.2f | %-10s | %-9.1f%% | %-10.3f | %-12.2f",
                    res.level, res.skill, res.sigmaMm, res.targetAvg, res.threeDartAvg, res.first9Avg, res.targetCheckout, res.checkoutPct, res.count180PerLeg, res.avgDartsPerLeg
                )
            )
        }
        println("-----------------------------------------------------------------------------------------------------------------------------------")

        // 1. Check monotonic increase of First-9-Average across standard level progression (skill == 5)
        val skill5Results = results.filter { it.skill == 5 }.sortedBy { it.level }
        for (i in 0 until skill5Results.size - 1) {
            val current = skill5Results[i]
            val next = skill5Results[i + 1]
            assertTrue(
                "First-9-Average sollte bei Skill 5 monoton steigen, war aber Level ${current.level} = ${current.first9Avg} vs. Level ${next.level} = ${next.first9Avg}",
                next.first9Avg > current.first9Avg
            )
        }

        // 2. Check Level 1 Corridor: ~20-30 Avg
        results.find { it.level == 1 && it.skill == 5 }?.let { lvl1 ->
            assertTrue("Level 1 3-Dart-Avg (${lvl1.threeDartAvg}) sollte im Bereich 20..30 liegen", lvl1.threeDartAvg in 20.0..30.0)
        }

        // 3. Check Level 10 Corridor: ~46-56 Avg, ~11-19% Checkout %
        results.find { it.level == 10 && it.skill == 5 }?.let { lvl10 ->
            assertTrue("Level 10 3-Dart-Avg (${lvl10.threeDartAvg}) sollte im Bereich 46..56 liegen", lvl10.threeDartAvg in 46.0..56.0)
            assertTrue("Level 10 Checkout-% (${lvl10.checkoutPct}) sollte im Bereich 11..19% liegen", lvl10.checkoutPct in 11.0..19.0)
        }

        // 4. Check Level 25 / Skill 10 Corridor: ~90-106 Avg, ~36-48% Checkout %
        results.find { it.level == 25 && it.skill == 10 }?.let { lvl25Max ->
            assertTrue("Level 25/10 3-Dart-Avg (${lvl25Max.threeDartAvg}) sollte im Bereich 90..106 liegen", lvl25Max.threeDartAvg in 90.0..106.0)
            assertTrue("Level 25/10 Checkout-% (${lvl25Max.checkoutPct}) sollte im Bereich 36..48% liegen", lvl25Max.checkoutPct in 36.0..48.0)
        }
    }

    @Test
    fun validateCheckoutRoutesJson() {
        val bogeyNumbers = setOf(159, 162, 163, 165, 166, 168, 169)

        fun parseScore(token: String): Int {
            return when {
                token == "Bull" -> 50
                token == "25" -> 25
                token.startsWith("T") -> (token.substring(1).toIntOrNull() ?: 0) * 3
                token.startsWith("D") -> (token.substring(1).toIntOrNull() ?: 0) * 2
                else -> token.toIntOrNull() ?: 0
            }
        }

        fun isDoubleOrBull(token: String): Boolean {
            return token == "Bull" || token.startsWith("D")
        }

        val allScores = (3..39 step 2).toList() + (41..170).toList()
        for (remaining in allScores) {
            val entry = CheckoutTableLoader.getRoute(remaining)
            assertNotNull("Eintrag für Rest $remaining muss existieren", entry)
            entry!!

            if (remaining in bogeyNumbers) {
                assertEquals("Bogey-Zahl $remaining muss genau 1 Setup-Ziel in threeDarts haben", 1, entry.threeDarts.size)
                assertTrue("twoDarts für Bogey-Zahl $remaining muss null sein", entry.twoDarts == null)
            } else {
                val sum3 = entry.threeDarts.sumOf { parseScore(it) }
                assertEquals("threeDarts Summe für Rest $remaining muss $remaining entsprechen", remaining, sum3)
                assertTrue("Letzter Dart von threeDarts für Rest $remaining muss Doppel/Bull sein (war ${entry.threeDarts.last()})", isDoubleOrBull(entry.threeDarts.last()))

                entry.threeDartsAlt?.let { alt ->
                    val sumAlt = alt.sumOf { parseScore(it) }
                    assertEquals("threeDartsAlt Summe für Rest $remaining muss $remaining entsprechen", remaining, sumAlt)
                    assertTrue("Letzter Dart von threeDartsAlt für Rest $remaining muss Doppel/Bull sein (war ${alt.last()})", isDoubleOrBull(alt.last()))
                }

                entry.twoDarts?.let { two ->
                    val sumTwo = two.sumOf { parseScore(it) }
                    assertEquals("twoDarts Summe für Rest $remaining muss $remaining entsprechen", remaining, sumTwo)
                    assertTrue("Letzter Dart von twoDarts für Rest $remaining muss Doppel/Bull sein (war ${two.last()})", isDoubleOrBull(two.last()))
                }
            }
        }

        // Konkrete Wurf-Prüfungen
        val route61 = CheckoutTableLoader.getRoute(61)!!
        assertEquals("T15", route61.threeDarts.first())
        assertEquals("T11", route61.twoDarts?.first())

        val route99 = CheckoutTableLoader.getRoute(99)!!
        assertEquals("T19", route99.threeDarts.first())

        val route82 = CheckoutTableLoader.getRoute(82)!!
        assertEquals("Bull", route82.threeDarts.first())
    }
}