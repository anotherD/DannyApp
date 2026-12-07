package com.walkon.app.domain.match

import com.walkon.app.domain.enums.MatchFormatType
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Ergebnis einer generierten 3-Dart-Aufnahme für den CPU-Bot.
 *
 * @property darts Liste der geworfenen Darts in dieser Aufnahme (1 bis 3 Darts).
 * @property checkoutDartsInTurn Anzahl der Darts, die mit einer direkten 1-Dart-Checkout-Chance geworfen wurden.
 */
data class BotTurnPlan(
    val darts: List<DartThrowInput>,
    val checkoutDartsInTurn: Int,
)

/**
 * Domain-Komponente zur realistischen Simulation von CPU-Aufnahmen im Live-Match.
 * Arbeitet rein auf Domain-Modellen ohne Android-Framework-Abhängigkeiten.
 */
object BotThrowGenerator {

    /** Offizielle Reihenfolge der 20 Zahlenfelder im Uhrzeigersinn (startend oben bei 20). */
    private val BOARD_SECTORS = intArrayOf(20, 1, 18, 4, 13, 6, 10, 15, 2, 17, 3, 19, 7, 16, 8, 11, 14, 9, 12, 5)

    // Normierte Ring-Radien auf dem Anzeige-Dartboard (0.0 = Bullseye-Mitte, 1.0 = Außenkante Double-Ring)
    private const val RADIUS_BULLSEYE_CENTER = 0.01f
    private const val RADIUS_OUTER_BULL_CENTER = 0.065f
    private const val RADIUS_INNER_SINGLE_CENTER = 0.40f
    private const val RADIUS_TRIPLE_CENTER = 0.605f
    private const val RADIUS_OUTER_SINGLE_CENTER = 0.79f
    private const val RADIUS_DOUBLE_CENTER = 0.975f
    private const val RADIUS_OUTSIDE_DOUBLE_MISS = 1.08f

    // Zufallsstreuung der Einschlagkoordinaten innerhalb des getroffenen Feldes
    private const val RADIAL_JITTER_RANGE = 0.03
    private const val ANGULAR_JITTER_DEGREES = 12.0
    private const val SECTOR_WIDTH_DEGREES = 18.0
    private const val TOP_SECTOR_ANGLE_DEGREES = -90.0

    /**
     * Erzeugt eine vollständige 3-Dart-Aufnahme für den CPU-Bot anhand von Reststand, Spielmodus und Spielstärke.
     *
     * @param remainingScore Aktueller Reststand des Bots zu Beginn der Aufnahme.
     * @param hasDoubledIn Gibt an, ob der Bot im aktuellen Leg bereits ein Doppel getroffen hat (für Double-In).
     * @param format Aktuelles Match-Format (z. B. LEGS oder SETS_DOUBLE_IN_OUT).
     * @param careerLevel Schwierigkeitsgrad der Karriere (1..25).
     * @param cpuSkill Relatives Skill-Level des Gegners (1..10, Standard 5).
     * @param random Injizierbare Random-Instanz für deterministische Tests.
     */
    fun generateTurn(
        remainingScore: Int,
        hasDoubledIn: Boolean,
        format: MatchFormatType,
        careerLevel: Int,
        cpuSkill: Int,
        random: Random = Random.Default
    ): BotTurnPlan {
        // Ziel-Average aus Karriere-Level (Basis 25..97) + relativem Spieler-Skill (-6..+7.5)
        val targetAverage = (22.0 + (careerLevel * 3.0) + ((cpuSkill - 5) * 1.5)).coerceIn(20.0, 115.0)

        var currentRemaining = remainingScore
        var isDoubledIn = (format != MatchFormatType.SETS_DOUBLE_IN_OUT || hasDoubledIn)
        var checkoutDartsInTurn = 0
        val darts = mutableListOf<DartThrowInput>()

        repeat(3) {
            if (format == MatchFormatType.SETS_DOUBLE_IN_OUT && !isDoubledIn) {
                // 1. Double-In-Phase: Bot zielt auf D20, bis ein Doppel getroffen wird
                val doubleInHitChance = (targetAverage / 140.0).coerceIn(0.12, 0.70)
                if (random.nextDouble() < doubleInHitChance) {
                    val dart = createDartInput(
                        sector = "D20",
                        score = 40,
                        isDouble = true,
                        isBullseye = false,
                        targetNumber = 20,
                        centerRadius = RADIUS_DOUBLE_CENTER,
                        random = random
                    )
                    darts.add(dart)
                    isDoubledIn = true
                    currentRemaining -= 40
                    if (isBust(currentRemaining, isDouble = true)) {
                        return@repeat
                    }
                } else {
                    // Fehlwurf beim Double-In auf D20 -> Single 20, Nachbarfelder (1 / 5) oder Miss
                    val missRoll = random.nextDouble()
                    val dart = when {
                        missRoll < 0.70 -> createDartInput("20", 20, isDouble = false, isBullseye = false, targetNumber = 20, centerRadius = RADIUS_OUTER_SINGLE_CENTER, random = random)
                        missRoll < 0.82 -> createDartInput("1", 1, isDouble = false, isBullseye = false, targetNumber = 1, centerRadius = RADIUS_OUTER_SINGLE_CENTER, random = random)
                        missRoll < 0.94 -> createDartInput("5", 5, isDouble = false, isBullseye = false, targetNumber = 5, centerRadius = RADIUS_OUTER_SINGLE_CENTER, random = random)
                        else -> createDartInput("MISS", 0, isDouble = false, isBullseye = false, targetNumber = 20, centerRadius = RADIUS_OUTSIDE_DOUBLE_MISS, random = random)
                    }
                    darts.add(dart)
                    // Vor erfolgreichem Double-In zählen 0 Punkte; Reststand bleibt unverändert
                }
            } else if (currentRemaining == 50 || (currentRemaining in 2..40 && currentRemaining % 2 == 0)) {
                // 2. Direkter 1-Dart-Checkout möglich (Bullseye = 50 oder gerades Doppel 2..40)
                checkoutDartsInTurn++
                val checkoutHitChance = (targetAverage * 0.45 / 100.0).coerceIn(0.10, 0.65)

                if (currentRemaining == 50) {
                    // Ziel: Bullseye (50) -> bei Fehlwurf meist Outer Bull (25) oder Miss
                    if (random.nextDouble() < checkoutHitChance) {
                        val dart = createDartInput("Bull", 50, isDouble = false, isBullseye = true, targetNumber = null, centerRadius = RADIUS_BULLSEYE_CENTER, random = random)
                        darts.add(dart)
                        currentRemaining = 0
                        return@repeat
                    } else {
                        val missRoll = random.nextDouble()
                        val dart = if (missRoll < 0.80) {
                            createDartInput("25", 25, isDouble = false, isBullseye = false, targetNumber = null, centerRadius = RADIUS_OUTER_BULL_CENTER, random = random)
                        } else {
                            createDartInput("MISS", 0, isDouble = false, isBullseye = false, targetNumber = null, centerRadius = RADIUS_OUTSIDE_DOUBLE_MISS, random = random)
                        }
                        darts.add(dart)
                        currentRemaining -= dart.score
                        if (isBust(currentRemaining, isDouble = dart.isValidDoubleOut())) {
                            return@repeat
                        }
                    }
                } else {
                    // Ziel: Doppel-Ring (D1 bis D20) -> bei Fehlwurf meist Single-Segment oder Miss
                    val targetDoubleNumber = currentRemaining / 2
                    if (random.nextDouble() < checkoutHitChance) {
                        val dart = createDartInput("D$targetDoubleNumber", targetDoubleNumber * 2, isDouble = true, isBullseye = false, targetNumber = targetDoubleNumber, centerRadius = RADIUS_DOUBLE_CENTER, random = random)
                        darts.add(dart)
                        currentRemaining = 0
                        return@repeat
                    } else {
                        val missRoll = random.nextDouble()
                        val dart = when {
                            missRoll < 0.75 -> {
                                val singleRadius = if (random.nextBoolean()) RADIUS_INNER_SINGLE_CENTER else RADIUS_OUTER_SINGLE_CENTER
                                createDartInput(targetDoubleNumber.toString(), targetDoubleNumber, isDouble = false, isBullseye = false, targetNumber = targetDoubleNumber, centerRadius = singleRadius, random = random)
                            }
                            else -> createDartInput("MISS", 0, isDouble = false, isBullseye = false, targetNumber = targetDoubleNumber, centerRadius = RADIUS_OUTSIDE_DOUBLE_MISS, random = random)
                        }
                        darts.add(dart)
                        val newRemaining = currentRemaining - dart.score
                        if (isBust(newRemaining, isDouble = false)) {
                            return@repeat
                        }
                        currentRemaining = newRemaining
                    }
                }
            } else if (currentRemaining in 41..170) {
                // 3. Setup-Phase (41..170 Rest): Bot stellt sich ein sauberes Doppel (z. B. D20 oder D16)
                val target = determineSetupTarget(currentRemaining)
                val dart = simulateSetupThrow(target, targetAverage, random)
                darts.add(dart)
                val newRemaining = currentRemaining - dart.score
                if (isBust(newRemaining, isDouble = dart.isValidDoubleOut())) {
                    return@repeat
                }
                currentRemaining = newRemaining
            } else {
                // 4. Scoring-Phase (> 170 Rest): Bot wirft auf T20 für maximale Punkte
                val dart = simulateScoringThrow(targetAverage, random)
                darts.add(dart)
                val newRemaining = currentRemaining - dart.score
                if (isBust(newRemaining, isDouble = dart.isValidDoubleOut())) {
                    return@repeat
                }
                currentRemaining = newRemaining
            }
        }

        return BotTurnPlan(darts = darts, checkoutDartsInTurn = checkoutDartsInTurn)
    }

    /** Prüft, ob der Reststand nach dem Wurf überworfen (Bust) ist. */
    private fun isBust(remaining: Int, isDouble: Boolean): Boolean {
        return remaining < 0 || remaining == 1 || (remaining == 0 && !isDouble)
    }

    private sealed interface TargetSpec {
        data class TripleTarget(val number: Int) : TargetSpec
        data class SingleTarget(val number: Int) : TargetSpec
    }

    /** Bestimmt das ideale Setup-Ziel bei Restständen zwischen 41 und 170 (bevorzugt D20 = 40 oder D16 = 32). */
    private fun determineSetupTarget(remaining: Int): TargetSpec {
        if (remaining > 100) {
            return TargetSpec.TripleTarget(20)
        }
        if (remaining in 41..60) {
            val pointsToLeave40 = remaining - 40
            return TargetSpec.SingleTarget(pointsToLeave40)
        }
        val pointsToLeave32 = remaining - 32
        return if (pointsToLeave32 in 1..20) TargetSpec.SingleTarget(pointsToLeave32) else TargetSpec.TripleTarget(20)
    }

    /** Simuliert einen gezielten Setup-Wurf auf ein Triple- oder Single-Feld inkl. Nachbarfeld-Streuung. */
    private fun simulateSetupThrow(target: TargetSpec, targetAverage: Double, random: Random): DartThrowInput {
        return when (target) {
            is TargetSpec.TripleTarget -> {
                val targetNumber = target.number
                val tripleHitChance = (targetAverage / 150.0).coerceIn(0.10, 0.65)
                if (random.nextDouble() < tripleHitChance) {
                    createDartInput("T$targetNumber", targetNumber * 3, isDouble = false, isBullseye = false, targetNumber = targetNumber, centerRadius = RADIUS_TRIPLE_CENTER, random = random)
                } else {
                    val missRoll = random.nextDouble()
                    when {
                        missRoll < 0.70 -> createDartInput(targetNumber.toString(), targetNumber, isDouble = false, isBullseye = false, targetNumber = targetNumber, centerRadius = RADIUS_OUTER_SINGLE_CENTER, random = random)
                        missRoll < 0.85 -> {
                            val neighbor = getNeighborSector(targetNumber, random)
                            createDartInput(neighbor.toString(), neighbor, isDouble = false, isBullseye = false, targetNumber = neighbor, centerRadius = RADIUS_OUTER_SINGLE_CENTER, random = random)
                        }
                        else -> createDartInput("MISS", 0, isDouble = false, isBullseye = false, targetNumber = targetNumber, centerRadius = RADIUS_OUTSIDE_DOUBLE_MISS, random = random)
                    }
                }
            }
            is TargetSpec.SingleTarget -> {
                val targetNumber = target.number.coerceIn(1, 20)
                val singleHitChance = (0.50 + targetAverage / 200.0).coerceIn(0.60, 0.95)
                if (random.nextDouble() < singleHitChance) {
                    val singleRadius = if (random.nextBoolean()) RADIUS_INNER_SINGLE_CENTER else RADIUS_OUTER_SINGLE_CENTER
                    createDartInput(targetNumber.toString(), targetNumber, isDouble = false, isBullseye = false, targetNumber = targetNumber, centerRadius = singleRadius, random = random)
                } else {
                    val missRoll = random.nextDouble()
                    if (missRoll < 0.80) {
                        val neighbor = getNeighborSector(targetNumber, random)
                        createDartInput(neighbor.toString(), neighbor, isDouble = false, isBullseye = false, targetNumber = neighbor, centerRadius = RADIUS_OUTER_SINGLE_CENTER, random = random)
                    } else {
                        createDartInput("MISS", 0, isDouble = false, isBullseye = false, targetNumber = targetNumber, centerRadius = RADIUS_OUTSIDE_DOUBLE_MISS, random = random)
                    }
                }
            }
        }
    }

    /** Simuliert einen Scoring-Wurf auf T20 (Treffer T20, Single 20, Nachbarfelder 1/5 oder Miss). */
    private fun simulateScoringThrow(targetAverage: Double, random: Random): DartThrowInput {
        val tripleHitChance = (targetAverage / 160.0).coerceIn(0.08, 0.60)
        val singleHitChance = (0.60 + targetAverage / 300.0).coerceIn(0.65, 0.90)

        return if (random.nextDouble() < tripleHitChance) {
            createDartInput("T20", 60, isDouble = false, isBullseye = false, targetNumber = 20, centerRadius = RADIUS_TRIPLE_CENTER, random = random)
        } else if (random.nextDouble() < singleHitChance) {
            createDartInput("20", 20, isDouble = false, isBullseye = false, targetNumber = 20, centerRadius = RADIUS_OUTER_SINGLE_CENTER, random = random)
        } else {
            val missRoll = random.nextDouble()
            when {
                missRoll < 0.45 -> createDartInput("1", 1, isDouble = false, isBullseye = false, targetNumber = 1, centerRadius = RADIUS_OUTER_SINGLE_CENTER, random = random)
                missRoll < 0.90 -> createDartInput("5", 5, isDouble = false, isBullseye = false, targetNumber = 5, centerRadius = RADIUS_OUTER_SINGLE_CENTER, random = random)
                else -> createDartInput("MISS", 0, isDouble = false, isBullseye = false, targetNumber = 20, centerRadius = RADIUS_OUTSIDE_DOUBLE_MISS, random = random)
            }
        }
    }

    /** Liefert zufällig das linke oder rechte Nachbarfeld eines Sektors auf dem Dartboard. */
    private fun getNeighborSector(sectorNumber: Int, random: Random): Int {
        val sectorIndex = BOARD_SECTORS.indexOf(sectorNumber)
        if (sectorIndex == -1) return 1
        val leftNeighbor = BOARD_SECTORS[(sectorIndex + 19) % 20]
        val rightNeighbor = BOARD_SECTORS[(sectorIndex + 1) % 20]
        return if (random.nextBoolean()) leftNeighbor else rightNeighbor
    }

    /**
     * Erzeugt das [DartThrowInput]-Objekt samt realistischen (x, y)-Einschlagkoordinaten.
     * Streut den Einschlagpunkt leicht um den Ring-Mittelpunkt ([centerRadius]) und den Sektorwinkel,
     * damit nicht alle Darts exakt auf demselben Pixel landen.
     */
    private fun createDartInput(
        sector: String,
        score: Int,
        isDouble: Boolean,
        isBullseye: Boolean,
        targetNumber: Int?,
        centerRadius: Float,
        random: Random
    ): DartThrowInput {
        // Zufällige radiale Abweichung (-0.015 .. +0.015) um den Ring-Mittelpunkt
        val radialOffset = (random.nextDouble() - 0.5) * RADIAL_JITTER_RANGE
        val radius = (centerRadius + radialOffset).toFloat()

        // Winkel des Sektors auf dem Board bestimmen und leicht innerhalb des 18°-Segments streuen (-6° .. +6°)
        val angleRadians = if (targetNumber != null && targetNumber in 1..20) {
            val sectorIndex = BOARD_SECTORS.indexOf(targetNumber)
            val sectorCenterRadians = Math.toRadians(TOP_SECTOR_ANGLE_DEGREES + sectorIndex * SECTOR_WIDTH_DEGREES)
            val angularOffsetRadians = (random.nextDouble() - 0.5) * Math.toRadians(ANGULAR_JITTER_DEGREES)
            sectorCenterRadians + angularOffsetRadians
        } else {
            // Für Bull / Outer Bull / Miss ohne Zielsektor: beliebiger Winkel (0..360°)
            random.nextDouble() * 2.0 * Math.PI
        }

        val hitX = (radius * cos(angleRadians)).toFloat()
        val hitY = (radius * sin(angleRadians)).toFloat()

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
