package com.walkon.app.domain.match

import com.walkon.app.domain.enums.MatchFormatType
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Data class representing the generated turn plan for a CPU bot.
 *
 * @property darts List of dart inputs thrown in this turn (1 to 3 darts).
 * @property checkoutDartsInTurn Number of darts in this turn thrown with a 1-dart checkout opportunity.
 */
data class BotTurnPlan(
    val darts: List<DartThrowInput>,
    val checkoutDartsInTurn: Int,
)

/**
 * Domain component responsible for generating realistic CPU opponent dart turns.
 * Operates purely on domain models without any Android framework dependencies.
 */
object BotThrowGenerator {

    private val SECTORS = intArrayOf(20, 1, 18, 4, 13, 6, 10, 15, 2, 17, 3, 19, 7, 16, 8, 11, 14, 9, 12, 5)

    fun generateTurn(
        remainingScore: Int,
        hasDoubledIn: Boolean,
        format: MatchFormatType,
        careerLevel: Int,
        cpuSkill: Int,
        random: Random = Random.Default
    ): BotTurnPlan {
        val targetAverage = (22.0 + (careerLevel * 3.0) + ((cpuSkill - 5) * 1.5)).coerceIn(20.0, 115.0)

        var currentRemaining = remainingScore
        var isDoubledIn = (format != MatchFormatType.SETS_DOUBLE_IN_OUT || hasDoubledIn)
        var checkoutDartsInTurn = 0
        val darts = mutableListOf<DartThrowInput>()

        repeat(3) {
            if (format == MatchFormatType.SETS_DOUBLE_IN_OUT && !isDoubledIn) {
                // Double-In required: target D20
                val doubleInHitChance = (targetAverage / 140.0).coerceIn(0.12, 0.70)
                if (random.nextDouble() < doubleInHitChance) {
                    val dart = createDartInput(
                        sector = "D20",
                        score = 40,
                        isDouble = true,
                        isBullseye = false,
                        targetNumber = 20,
                        rBase = 0.975f,
                        random = random
                    )
                    darts.add(dart)
                    isDoubledIn = true
                    currentRemaining -= 40
                    if (isBust(currentRemaining, isDouble = true)) {
                        return@repeat
                    }
                } else {
                    val missVal = random.nextDouble()
                    val dart = when {
                        missVal < 0.70 -> createDartInput("20", 20, isDouble = false, isBullseye = false, targetNumber = 20, rBase = 0.79f, random = random)
                        missVal < 0.82 -> createDartInput("1", 1, isDouble = false, isBullseye = false, targetNumber = 1, rBase = 0.79f, random = random)
                        missVal < 0.94 -> createDartInput("5", 5, isDouble = false, isBullseye = false, targetNumber = 5, rBase = 0.79f, random = random)
                        else -> createDartInput("MISS", 0, isDouble = false, isBullseye = false, targetNumber = 20, rBase = 1.08f, random = random)
                    }
                    darts.add(dart)
                    // Scores 0 points until doubled in, remaining stays unchanged
                }
            } else if (currentRemaining == 50 || (currentRemaining in 2..40 && currentRemaining % 2 == 0)) {
                // 1-Dart Checkout possible
                checkoutDartsInTurn++
                val checkoutHitChance = (targetAverage * 0.45 / 100.0).coerceIn(0.10, 0.65)

                if (currentRemaining == 50) {
                    // Target Bull
                    if (random.nextDouble() < checkoutHitChance) {
                        val dart = createDartInput("Bull", 50, isDouble = false, isBullseye = true, targetNumber = null, rBase = 0.01f, random = random)
                        darts.add(dart)
                        currentRemaining = 0
                        return@repeat
                    } else {
                        val missVal = random.nextDouble()
                        val dart = if (missVal < 0.80) {
                            createDartInput("25", 25, isDouble = false, isBullseye = false, targetNumber = null, rBase = 0.065f, random = random)
                        } else {
                            createDartInput("MISS", 0, isDouble = false, isBullseye = false, targetNumber = null, rBase = 1.08f, random = random)
                        }
                        darts.add(dart)
                        currentRemaining -= dart.score
                        if (isBust(currentRemaining, isDouble = dart.isValidDoubleOut())) {
                            return@repeat
                        }
                    }
                } else {
                    // Target D{currentRemaining / 2}
                    val targetD = currentRemaining / 2
                    if (random.nextDouble() < checkoutHitChance) {
                        val dart = createDartInput("D$targetD", targetD * 2, isDouble = true, isBullseye = false, targetNumber = targetD, rBase = 0.975f, random = random)
                        darts.add(dart)
                        currentRemaining = 0
                        return@repeat
                    } else {
                        val missVal = random.nextDouble()
                        val dart = when {
                            missVal < 0.75 -> {
                                val rBase = if (random.nextBoolean()) 0.40f else 0.79f
                                createDartInput(targetD.toString(), targetD, isDouble = false, isBullseye = false, targetNumber = targetD, rBase = rBase, random = random)
                            }
                            else -> createDartInput("MISS", 0, isDouble = false, isBullseye = false, targetNumber = targetD, rBase = 1.08f, random = random)
                        }
                        darts.add(dart)
                        val points = dart.score
                        val newRemaining = currentRemaining - points
                        if (isBust(newRemaining, isDouble = false)) {
                            return@repeat
                        }
                        currentRemaining = newRemaining
                    }
                }
            } else if (currentRemaining in 41..170) {
                // Setup throw
                val target = determineSetupTarget(currentRemaining)
                val dart = simulateSetupThrow(target, targetAverage, random)
                darts.add(dart)
                val points = dart.score
                val newRemaining = currentRemaining - points
                if (isBust(newRemaining, isDouble = dart.isValidDoubleOut())) {
                    return@repeat
                }
                currentRemaining = newRemaining
            } else {
                // Scoring throw (> 170)
                val dart = simulateScoringThrow(targetAverage, random)
                darts.add(dart)
                val points = dart.score
                val newRemaining = currentRemaining - points
                if (isBust(newRemaining, isDouble = dart.isValidDoubleOut())) {
                    return@repeat
                }
                currentRemaining = newRemaining
            }
        }

        return BotTurnPlan(darts = darts, checkoutDartsInTurn = checkoutDartsInTurn)
    }

    private fun isBust(remaining: Int, isDouble: Boolean): Boolean {
        return remaining < 0 || remaining == 1 || (remaining == 0 && !isDouble)
    }

    private sealed interface TargetSpec {
        data class TripleTarget(val number: Int) : TargetSpec
        data class SingleTarget(val number: Int) : TargetSpec
    }

    private fun determineSetupTarget(remaining: Int): TargetSpec {
        if (remaining > 100) {
            return TargetSpec.TripleTarget(20)
        }
        if (remaining in 41..60) {
            val toLeave40 = remaining - 40
            return TargetSpec.SingleTarget(toLeave40)
        }
        val sub32 = remaining - 32
        return if (sub32 in 1..20) TargetSpec.SingleTarget(sub32) else TargetSpec.TripleTarget(20)
    }

    private fun simulateSetupThrow(target: TargetSpec, targetAverage: Double, random: Random): DartThrowInput {
        return when (target) {
            is TargetSpec.TripleTarget -> {
                val tNum = target.number
                val tripleHitChance = (targetAverage / 150.0).coerceIn(0.10, 0.65)
                if (random.nextDouble() < tripleHitChance) {
                    createDartInput("T$tNum", tNum * 3, isDouble = false, isBullseye = false, targetNumber = tNum, rBase = 0.605f, random = random)
                } else {
                    val missVal = random.nextDouble()
                    when {
                        missVal < 0.70 -> createDartInput(tNum.toString(), tNum, isDouble = false, isBullseye = false, targetNumber = tNum, rBase = 0.79f, random = random)
                        missVal < 0.85 -> {
                            val neighbor = getNeighborSector(tNum, random)
                            createDartInput(neighbor.toString(), neighbor, isDouble = false, isBullseye = false, targetNumber = neighbor, rBase = 0.79f, random = random)
                        }
                        else -> createDartInput("MISS", 0, isDouble = false, isBullseye = false, targetNumber = tNum, rBase = 1.08f, random = random)
                    }
                }
            }
            is TargetSpec.SingleTarget -> {
                val sNum = target.number.coerceIn(1, 20)
                val singleHitChance = (0.50 + targetAverage / 200.0).coerceIn(0.60, 0.95)
                if (random.nextDouble() < singleHitChance) {
                    val rBase = if (random.nextBoolean()) 0.40f else 0.79f
                    createDartInput(sNum.toString(), sNum, isDouble = false, isBullseye = false, targetNumber = sNum, rBase = rBase, random = random)
                } else {
                    val missVal = random.nextDouble()
                    if (missVal < 0.80) {
                        val neighbor = getNeighborSector(sNum, random)
                        createDartInput(neighbor.toString(), neighbor, isDouble = false, isBullseye = false, targetNumber = neighbor, rBase = 0.79f, random = random)
                    } else {
                        createDartInput("MISS", 0, isDouble = false, isBullseye = false, targetNumber = sNum, rBase = 1.08f, random = random)
                    }
                }
            }
        }
    }

    private fun simulateScoringThrow(targetAverage: Double, random: Random): DartThrowInput {
        val tripleHitChance = (targetAverage / 160.0).coerceIn(0.08, 0.60)
        val singleHitChance = (0.60 + targetAverage / 300.0).coerceIn(0.65, 0.90)

        return if (random.nextDouble() < tripleHitChance) {
            createDartInput("T20", 60, isDouble = false, isBullseye = false, targetNumber = 20, rBase = 0.605f, random = random)
        } else if (random.nextDouble() < singleHitChance) {
            createDartInput("20", 20, isDouble = false, isBullseye = false, targetNumber = 20, rBase = 0.79f, random = random)
        } else {
            val missVal = random.nextDouble()
            when {
                missVal < 0.45 -> createDartInput("1", 1, isDouble = false, isBullseye = false, targetNumber = 1, rBase = 0.79f, random = random)
                missVal < 0.90 -> createDartInput("5", 5, isDouble = false, isBullseye = false, targetNumber = 5, rBase = 0.79f, random = random)
                else -> createDartInput("MISS", 0, isDouble = false, isBullseye = false, targetNumber = 20, rBase = 1.08f, random = random)
            }
        }
    }

    private fun getNeighborSector(sectorNumber: Int, random: Random): Int {
        val idx = SECTORS.indexOf(sectorNumber)
        if (idx == -1) return 1
        val left = SECTORS[(idx + 19) % 20]
        val right = SECTORS[(idx + 1) % 20]
        return if (random.nextBoolean()) left else right
    }

    private fun createDartInput(
        sector: String,
        score: Int,
        isDouble: Boolean,
        isBullseye: Boolean,
        targetNumber: Int?,
        rBase: Float,
        random: Random
    ): DartThrowInput {
        val r = (rBase + (random.nextDouble() - 0.5) * 0.03).toFloat()
        val angleRad = if (targetNumber != null && targetNumber in 1..20) {
            val idx = SECTORS.indexOf(targetNumber)
            val centerRad = Math.toRadians(-90.0 + idx * 18.0)
            centerRad + (random.nextDouble() - 0.5) * Math.toRadians(12.0)
        } else {
            random.nextDouble() * 2.0 * Math.PI
        }
        val hitX = (r * cos(angleRad)).toFloat()
        val hitY = (r * sin(angleRad)).toFloat()

        return DartThrowInput(
            sector = sector,
            score = score,
            isDouble = isDouble,
            isBullseye = isBullseye,
            hitX = hitX,
            hitY = hitY
        )
    }
}
