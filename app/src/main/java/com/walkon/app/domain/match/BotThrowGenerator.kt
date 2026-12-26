package com.walkon.app.domain.match

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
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
 * Domain-Komponente zur realistischen 2D-Millimeter-Simulation von CPU-Aufnahmen im Live-Match
 * und in der CPU-Turniersimulation.
 * Arbeitet rein auf Domain-Modellen ohne Android-Framework-Abhängigkeiten.
 */
object BotThrowGenerator {

    /** Offizielle Reihenfolge der 20 Zahlenfelder im Uhrzeigersinn (startend oben bei 20). */
    private val BOARD_SECTORS = intArrayOf(20, 1, 18, 4, 13, 6, 10, 15, 2, 17, 3, 19, 7, 16, 8, 11, 14, 9, 12, 5)

    // Dartboard-Geometrieradien in Millimetern (bezogen auf den äußeren Double-Draht bei 170.0 mm)
    const val RADIUS_DOUBLE_OUTER_MM = 170.0
    const val RADIUS_DOUBLE_INNER_MM = 162.0
    const val RADIUS_DOUBLE_CENTER_MM = 166.0

    const val RADIUS_OUTER_SINGLE_CENTER_MM = 134.5

    const val RADIUS_TRIPLE_OUTER_MM = 107.0
    const val RADIUS_TRIPLE_INNER_MM = 99.0
    const val RADIUS_TRIPLE_CENTER_MM = 103.0

    const val RADIUS_INNER_SINGLE_CENTER_MM = 57.5

    const val RADIUS_OUTER_BULL_MM = 15.9
    const val RADIUS_BULLSEYE_MM = 6.35

    // Multiplikatoren für situativen Druck
    private const val PRESSURE_SCORING = 1.00
    private const val PRESSURE_DOUBLE_IN = 1.03
    private const val PRESSURE_LEG_DART = 1.08
    private const val PRESSURE_SET_DART = 1.10
    private const val PRESSURE_MATCH_DART = 1.18

    private sealed interface TargetSpec {
        object Bullseye : TargetSpec
        object OuterBull : TargetSpec
        data class DoubleTarget(val number: Int) : TargetSpec
        data class TripleTarget(val number: Int) : TargetSpec
        data class OuterSingleTarget(val number: Int) : TargetSpec
        data class InnerSingleTarget(val number: Int) : TargetSpec
    }

    /**
     * Zieht einmalig pro Match einen Tagesform-Faktor aus einer Normalverteilung um 1.00
     * mit Standardabweichung 0.07, begrenzt auf [0.85, 1.15].
     */
    fun rollDailyFormFactor(random: Random = Random.Default): Double {
        val raw = 1.0 + nextGaussian(random) * 0.07
        return raw.coerceIn(0.85, 1.15)
    }

    /**
     * Berechnet die Basis-Streuung sigma_base (in mm) anhand von Karriere-Level (1..25)
     * und CPU-Skill (1..10) basierend auf den Kalibrierungs-Zielkorridoren.
     */
    fun calculateBaseSigmaMm(careerLevel: Int, cpuSkill: Int): Double {
        val skillWeight = 0.35 + ((careerLevel - 1) / 24.0) * 0.65
        val effectiveLevel = (careerLevel + (cpuSkill - 5) * skillWeight).coerceIn(1.0, 28.0)
        val anchors = listOf(
            1.0 to 34.0,
            4.0 to 26.0,
            7.0 to 20.0,
            10.0 to 15.6,
            15.0 to 12.0,
            21.0 to 9.1,
            25.0 to 7.9,
            28.0 to 6.8
        )
        for (i in 0 until anchors.size - 1) {
            val (l1, s1) = anchors[i]
            val (l2, s2) = anchors[i + 1]
            if (effectiveLevel in l1..l2) {
                val t = (effectiveLevel - l1) / (l2 - l1)
                return s1 + t * (s2 - s1)
            }
        }
        return anchors.last().second
    }

    /**
     * Generiert einen Ausbull-Wurf (Bull-Off) auf das Bullseye (0, 0) mit regulärer Tagesform-Streuung
     * (kein zusätzlicher Finish-Druck).
     *
     * @param careerLevel Schwierigkeitsgrad der Karriere (1..25).
     * @param cpuSkill Relatives Skill-Level des Gegners (1..10).
     * @param dailyFormFactor Individueller Tagesform-Faktor für das Match (0.85..1.15, Standard 1.0).
     * @param random Injizierbare Random-Instanz für deterministische Tests.
     */
    fun generateBullOffThrow(
        careerLevel: Int,
        cpuSkill: Int,
        dailyFormFactor: Double = 1.0,
        random: Random = Random.Default
    ): DartThrowInput {
        val effectiveSigmaMm = calculateBaseSigmaMm(careerLevel, cpuSkill) * dailyFormFactor
        return executeThrow(TargetSpec.Bullseye, effectiveSigmaMm, random)
    }

    /**
     * Erzeugt eine vollständige 3-Dart-Aufnahme für den CPU-Bot anhand des 2D-Millimeter-Streuungsmodells.
     *
     * @param remainingScore Aktueller Reststand des Bots zu Beginn der Aufnahme.
     * @param needsDoubleIn Gibt an, ob der Bot im aktuellen Leg noch ein Doppel/Bullseye treffen muss, um zu punkten.
     * @param careerLevel Schwierigkeitsgrad der Karriere (1..25).
     * @param cpuSkill Relatives Skill-Level des Gegners (1..10, Standard 5).
     * @param dailyFormFactor Individueller Tagesform-Faktor für das Match (0.85..1.15, Standard 1.0).
     * @param isSetDart Gibt an, ob ein Leg-Gewinn in diesem Leg zum Satzgewinn führen würde.
     * @param isMatchDart Gibt an, ob ein Leg-Gewinn in diesem Leg zum Matchgewinn führen würde.
     * @param random Injizierbare Random-Instanz für deterministische Tests.
     */
    fun generateTurn(
        remainingScore: Int,
        needsDoubleIn: Boolean,
        careerLevel: Int,
        cpuSkill: Int,
        dailyFormFactor: Double = 1.0,
        isSetDart: Boolean = false,
        isMatchDart: Boolean = false,
        random: Random = Random.Default
    ): BotTurnPlan {
        val baseSigmaMm = calculateBaseSigmaMm(careerLevel, cpuSkill)

        var currentRemaining = remainingScore
        var currentNeedsDoubleIn = needsDoubleIn
        var checkoutDartsInTurn = 0
        val darts = mutableListOf<DartThrowInput>()

        for (dartIndex in 0 until 3) {
            val dartsLeft = 3 - dartIndex
            if (currentNeedsDoubleIn) {
                val target = TargetSpec.DoubleTarget(20)
                val pressureFactor = PRESSURE_DOUBLE_IN
                val effectiveSigmaMm = baseSigmaMm * dailyFormFactor * pressureFactor

                val dart = executeThrow(target, effectiveSigmaMm, random)
                darts.add(dart)

                if (dart.isValidDoubleIn()) {
                    currentNeedsDoubleIn = false
                    currentRemaining -= dart.score
                    if (isBust(currentRemaining, isDouble = dart.isValidDoubleOut())) {
                        break
                    }
                }
            } else if ((currentRemaining == 50 && dartsLeft == 1) || (currentRemaining in 2..40 && currentRemaining % 2 == 0)) {
                checkoutDartsInTurn++
                val pressureFactor = when {
                    isMatchDart -> PRESSURE_MATCH_DART
                    isSetDart -> PRESSURE_SET_DART
                    else -> PRESSURE_LEG_DART
                }
                val target = if (currentRemaining == 50) {
                    TargetSpec.Bullseye
                } else {
                    TargetSpec.DoubleTarget(currentRemaining / 2)
                }
                val effectiveSigmaMm = baseSigmaMm * dailyFormFactor * pressureFactor

                val dart = executeThrow(target, effectiveSigmaMm, random)
                darts.add(dart)

                val isDoubleOut = dart.isValidDoubleOut()
                val newRemaining = currentRemaining - dart.score
                if (isBust(newRemaining, isDouble = isDoubleOut)) {
                    break
                }
                currentRemaining = newRemaining
                if (currentRemaining == 0 && isDoubleOut) {
                    break
                }
            } else if (currentRemaining in 3..170) {
                val target = determineSetupTarget(currentRemaining, dartsLeft, random)
                val pressureFactor = PRESSURE_SCORING
                val effectiveSigmaMm = baseSigmaMm * dailyFormFactor * pressureFactor

                val dart = executeThrow(target, effectiveSigmaMm, random)
                darts.add(dart)

                val isDoubleOut = dart.isValidDoubleOut()
                val newRemaining = currentRemaining - dart.score
                if (isBust(newRemaining, isDouble = isDoubleOut)) {
                    break
                }
                currentRemaining = newRemaining
                if (currentRemaining == 0 && isDoubleOut) {
                    break
                }
            } else {
                val target = TargetSpec.TripleTarget(20)
                val pressureFactor = PRESSURE_SCORING
                val effectiveSigmaMm = baseSigmaMm * dailyFormFactor * pressureFactor

                val dart = executeThrow(target, effectiveSigmaMm, random)
                darts.add(dart)

                val isDoubleOut = dart.isValidDoubleOut()
                val newRemaining = currentRemaining - dart.score
                if (isBust(newRemaining, isDouble = isDoubleOut)) {
                    break
                }
                currentRemaining = newRemaining
                if (currentRemaining == 0 && isDoubleOut) {
                    break
                }
            }
        }

        return BotTurnPlan(darts = darts, checkoutDartsInTurn = checkoutDartsInTurn)
    }

    private fun determineSetupTarget(remaining: Int, dartsLeft: Int, random: Random): TargetSpec {
        if (remaining !in 2..170) return TargetSpec.TripleTarget(20)
        val entry = CheckoutTableLoader.getRoute(remaining) ?: return TargetSpec.TripleTarget(20)
        val twoDartList = listOfNotNull(entry.twoDarts, entry.twoDartsAlt)
        val route = if (dartsLeft == 2 && twoDartList.isNotEmpty()) {
            twoDartList.random(random)
        } else {
            listOfNotNull(entry.threeDarts, entry.threeDartsAlt).random(random)
        }
        val token = route.first()
        return parseTargetSpec(token)
    }

    private fun parseTargetSpec(token: String): TargetSpec {
        return when {
            token == "Bull" -> TargetSpec.Bullseye
            token == "25" -> TargetSpec.OuterBull
            token.startsWith("T") -> {
                val num = token.substring(1).toIntOrNull()
                requireNotNull(num) { "Ungültiges Triple-Token: $token" }
                TargetSpec.TripleTarget(num)
            }
            token.startsWith("D") -> {
                val num = token.substring(1).toIntOrNull()
                requireNotNull(num) { "Ungültiges Double-Token: $token" }
                TargetSpec.DoubleTarget(num)
            }
            else -> {
                val num = token.toIntOrNull()
                requireNotNull(num) { "Ungültiges Target-Token: $token" }
                TargetSpec.OuterSingleTarget(num)
            }
        }
    }

    private fun executeThrow(target: TargetSpec, effectiveSigmaMm: Double, random: Random): DartThrowInput {
        val (tx, ty) = getTargetCoordinatesMm(target)
        val hitXMm = tx + nextGaussian(random) * effectiveSigmaMm
        val hitYMm = ty + nextGaussian(random) * effectiveSigmaMm
        return evaluateHit(hitXMm, hitYMm)
    }

    private fun getTargetCoordinatesMm(target: TargetSpec): Pair<Double, Double> {
        return when (target) {
            is TargetSpec.Bullseye -> Pair(0.0, 0.0)
            is TargetSpec.OuterBull -> Pair(0.0, -(RADIUS_BULLSEYE_MM + RADIUS_OUTER_BULL_MM) / 2.0)
            is TargetSpec.DoubleTarget -> getSectorCoordinatesMm(target.number, RADIUS_DOUBLE_CENTER_MM)
            is TargetSpec.TripleTarget -> getSectorCoordinatesMm(target.number, RADIUS_TRIPLE_CENTER_MM)
            is TargetSpec.OuterSingleTarget -> getSectorCoordinatesMm(target.number, RADIUS_OUTER_SINGLE_CENTER_MM)
            is TargetSpec.InnerSingleTarget -> getSectorCoordinatesMm(target.number, RADIUS_INNER_SINGLE_CENTER_MM)
        }
    }

    private fun getSectorCoordinatesMm(sectorNumber: Int, radiusMm: Double): Pair<Double, Double> {
        val sectorIndex = BOARD_SECTORS.indexOf(sectorNumber)
        require(sectorIndex != -1) { "Ungültiger Sektor: $sectorNumber" }
        val angleDeg = -90.0 + sectorIndex * 18.0
        val angleRad = Math.toRadians(angleDeg)
        val x = radiusMm * cos(angleRad)
        val y = radiusMm * sin(angleRad)
        return Pair(x, y)
    }

    private fun evaluateHit(hitXMm: Double, hitYMm: Double): DartThrowInput {
        val rMm = hypot(hitXMm, hitYMm)

        val hitX = (hitXMm / RADIUS_DOUBLE_OUTER_MM).toFloat()
        val hitY = (hitYMm / RADIUS_DOUBLE_OUTER_MM).toFloat()

        if (rMm <= RADIUS_BULLSEYE_MM) {
            return DartThrowInput(
                sector = "Bull",
                score = 50,
                isDouble = false,
                isBullseye = true,
                hitX = hitX,
                hitY = hitY
            )
        }

        if (rMm <= RADIUS_OUTER_BULL_MM) {
            return DartThrowInput(
                sector = "25",
                score = 25,
                isDouble = false,
                isBullseye = false,
                hitX = hitX,
                hitY = hitY
            )
        }

        if (rMm > RADIUS_DOUBLE_OUTER_MM) {
            return DartThrowInput(
                sector = "MISS",
                score = 0,
                isDouble = false,
                isBullseye = false,
                hitX = hitX,
                hitY = hitY
            )
        }

        val angleRad = atan2(hitYMm, hitXMm)
        val angleDeg = Math.toDegrees(angleRad)
        var shiftedDeg = (angleDeg + 90.0 + 9.0) % 360.0
        if (shiftedDeg < 0) {
            shiftedDeg += 360.0
        }
        val sectorIndex = (shiftedDeg / 18.0).toInt() % 20
        val sectorNumber = BOARD_SECTORS[sectorIndex]

        return when {
            rMm <= RADIUS_TRIPLE_INNER_MM -> {
                DartThrowInput(
                    sector = sectorNumber.toString(),
                    score = sectorNumber,
                    isDouble = false,
                    isBullseye = false,
                    hitX = hitX,
                    hitY = hitY
                )
            }
            rMm <= RADIUS_TRIPLE_OUTER_MM -> {
                DartThrowInput(
                    sector = "T$sectorNumber",
                    score = sectorNumber * 3,
                    isDouble = false,
                    isBullseye = false,
                    hitX = hitX,
                    hitY = hitY
                )
            }
            rMm <= RADIUS_DOUBLE_INNER_MM -> {
                DartThrowInput(
                    sector = sectorNumber.toString(),
                    score = sectorNumber,
                    isDouble = false,
                    isBullseye = false,
                    hitX = hitX,
                    hitY = hitY
                )
            }
            else -> {
                DartThrowInput(
                    sector = "D$sectorNumber",
                    score = sectorNumber * 2,
                    isDouble = true,
                    isBullseye = false,
                    hitX = hitX,
                    hitY = hitY
                )
            }
        }
    }

    private fun isBust(remaining: Int, isDouble: Boolean): Boolean {
        return remaining < 0 || remaining == 1 || (remaining == 0 && !isDouble)
    }

    private fun nextGaussian(random: Random): Double {
        var u1 = random.nextDouble()
        while (u1 <= 1e-15) {
            u1 = random.nextDouble()
        }
        val u2 = random.nextDouble()
        return kotlin.math.sqrt(-2.0 * kotlin.math.ln(u1)) * cos(2.0 * Math.PI * u2)
    }
}
