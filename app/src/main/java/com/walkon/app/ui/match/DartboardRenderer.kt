package com.walkon.app.ui.match

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.content.ContextCompat
import com.walkon.app.R
import com.walkon.app.WalkOnApplication
import com.walkon.app.appContainer
import kotlin.math.cos
import kotlin.math.sin

/**
 * Gemeinsame Renderer-Klasse für Dartboard und DartZoomView zur Vermeidung von Code-Duplikation.
 */
class DartboardRenderer(private val context: Context) {
    companion object {
        val SECTORS = intArrayOf(20, 1, 18, 4, 13, 6, 10, 15, 2, 17, 3, 19, 7, 16, 8, 11, 14, 9, 12, 5)
        const val ZOOM_SCALE = 3.5f

        // Eingabe-Board Radien (normiert auf rDouble = 1.0f)
        const val INPUT_R_BULLSEYE = 0.12f
        const val INPUT_R_OUTER_BULL = 0.24f
        const val INPUT_R_INNER_SINGLE = 0.50f
        const val INPUT_R_TRIPLE_OUTER = 0.62f
        const val INPUT_R_OUTER_SINGLE = 0.88f
        const val INPUT_R_DOUBLE_OUTER = 1.00f
        const val INPUT_R_NUMBER_RING = 1.22f
    }

    val paintContainerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.live_match_detail_hit_card_empty_bg)
    }

    val paintContainerStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.resources.getDimension(R.dimen.live_match_dart_card_stroke_width)
        color = ContextCompat.getColor(context, R.color.live_match_detail_hit_card_stroke)
    }

    val paintNumberRingBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    val paintRed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    val paintGreen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    val paintDarkSingle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    val paintCremeSingle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    val paintWire = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f.dpToPx()
    }

    val paintNumberText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    val paintGlowOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    val paintGlowInner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    val paintHitCenter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    val paintDartFlightPrimary = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    val paintDartFlightSecondary = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    val paintDartShaft = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    val paintDartBarrel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    val paintDartBarrelGrip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }

    val paintDartPoint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    init {
        refreshColors()
    }

    fun refreshColors() {
        val useAlt = if (context.applicationContext is WalkOnApplication) {
            context.appContainer.settingsManager.useAlternativeDartboardColors
        } else {
            false
        }
        paintRed.color = ContextCompat.getColor(context, if (useAlt) R.color.dartboard_alt_red else R.color.dartboard_red)
        paintGreen.color = ContextCompat.getColor(context, if (useAlt) R.color.dartboard_alt_green else R.color.dartboard_green)
        paintDarkSingle.color = ContextCompat.getColor(context, if (useAlt) R.color.dartboard_alt_dark_single else R.color.dartboard_dark_single)
        paintCremeSingle.color = ContextCompat.getColor(context, if (useAlt) R.color.dartboard_alt_creme else R.color.dartboard_creme)
        paintNumberRingBg.color = ContextCompat.getColor(context, if (useAlt) R.color.dartboard_alt_border else R.color.dartboard_border)
        paintNumberText.color = ContextCompat.getColor(context, if (useAlt) R.color.dartboard_alt_numbers else R.color.dartboard_numbers)
        paintWire.color = ContextCompat.getColor(context, if (useAlt) R.color.dartboard_alt_wire else R.color.dartboard_wire)
        paintGlowOuter.color = ContextCompat.getColor(context, if (useAlt) R.color.dartboard_alt_hit_glow else R.color.dartboard_hit_glow)
        paintGlowInner.color = ContextCompat.getColor(context, if (useAlt) R.color.dartboard_alt_hit_core else R.color.dartboard_hit_core)
        paintHitCenter.color = ContextCompat.getColor(context, if (useAlt) R.color.dartboard_alt_hit_center else R.color.dartboard_hit_center)
        paintDartFlightPrimary.color = ContextCompat.getColor(context, R.color.dart_flight_primary)
        paintDartFlightSecondary.color = ContextCompat.getColor(context, R.color.dart_flight_secondary)
        paintDartShaft.color = ContextCompat.getColor(context, R.color.dart_shaft)
        paintDartBarrel.color = ContextCompat.getColor(context, R.color.dart_barrel)
        paintDartBarrelGrip.color = ContextCompat.getColor(context, R.color.dart_barrel_grip)
        paintDartPoint.color = ContextCompat.getColor(context, R.color.dart_point)
    }

    private val rectArc = RectF()
    private val dartPath = Path()

    fun drawBullOffBoard(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rOuterMiss: Float,
        rOuterBull: Float,
        rBullseye: Float
    ) {
        // 1. Äußerer Miss-Ring mit Radius rOuterMiss in der Farbe des Zahlenrings (paintNumberRingBg)
        canvas.drawCircle(cx, cy, rOuterMiss, paintNumberRingBg)

        // 2. Outer Bull mit Radius rOuterBull in paintGreen
        canvas.drawCircle(cx, cy, rOuterBull, paintGreen)

        // 3. Bullseye mit Radius rBullseye in paintRed
        canvas.drawCircle(cx, cy, rBullseye, paintRed)

        // 4. Zeichnet die 3 konzentrischen Spider-Drahtlinien (rBullseye, rOuterBull, rOuterMiss) mit paintWire
        canvas.drawCircle(cx, cy, rBullseye, paintWire)
        canvas.drawCircle(cx, cy, rOuterBull, paintWire)
        canvas.drawCircle(cx, cy, rOuterMiss, paintWire)
    }

    fun drawBoardContent(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rDouble: Float,
        isZoomView: Boolean,
        dartHits: List<DartHitPoint> = emptyList()
    ) {
        drawBoardWithRadii(
            canvas = canvas,
            cx = cx,
            cy = cy,
            rDouble = rDouble,
            rNumRing = rDouble * 1.32f,
            rOuterSingle = rDouble * 0.95f,
            rTripleOuter = rDouble * 0.63f,
            rTripleInner = rDouble * 0.58f,
            rInnerSingle = rDouble * 0.58f,
            rOuterBull = rDouble * 0.094f,
            rBullseye = rDouble * 0.037f,
            isZoomView = isZoomView,
            dartHits = dartHits
        )
    }

    /**
     * Zeichnet das Dartboard mit anpassbaren Ring-Radien (z. B. für das vergrößerte Eingabe-Board).
     */
    fun drawBoardWithRadii(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rDouble: Float,
        rNumRing: Float,
        rOuterSingle: Float,
        rTripleOuter: Float,
        rTripleInner: Float,
        rInnerSingle: Float,
        rOuterBull: Float,
        rBullseye: Float,
        isZoomView: Boolean,
        dartHits: List<DartHitPoint> = emptyList()
    ) {
        val originalStrokeWidth = paintWire.strokeWidth
        if (isZoomView) {
            paintWire.strokeWidth = 1.2f.dpToPx() / ZOOM_SCALE
        }

        // 1. Schwarzen Zahlenring-Hintergrund
        canvas.drawCircle(cx, cy, rNumRing, paintNumberRingBg)

        // 2. Double Ring
        drawRingSectors(canvas, cx, cy, rDouble, isRedRing = true)

        // 3. Outer Single
        drawRingSectors(canvas, cx, cy, rOuterSingle, isRedRing = false)

        // 4. Triple Ring
        drawRingSectors(canvas, cx, cy, rTripleOuter, isRedRing = true)

        // 5. Inner Single
        drawRingSectors(canvas, cx, cy, rInnerSingle, isRedRing = false)

        // 6. Outer Bull (Grün)
        canvas.drawCircle(cx, cy, rOuterBull, paintGreen)

        // 7. Bullseye (Rot)
        canvas.drawCircle(cx, cy, rBullseye, paintRed)

        // 8. Spider-Drahtlinien
        val wireRadii = floatArrayOf(rBullseye, rOuterBull, rTripleInner, rTripleOuter, rOuterSingle, rDouble)
        for (wr in wireRadii) {
            canvas.drawCircle(cx, cy, wr, paintWire)
        }

        for (i in 0..19) {
            val angleRad = Math.toRadians((-99.0 + i * 18.0))
            val xStart = cx + rOuterBull * cos(angleRad).toFloat()
            val yStart = cy + rOuterBull * sin(angleRad).toFloat()
            val xEnd = cx + rDouble * cos(angleRad).toFloat()
            val yEnd = cy + rDouble * sin(angleRad).toFloat()
            canvas.drawLine(xStart, yStart, xEnd, yEnd, paintWire)
        }

        // 9. Zahlen im Zahlenring
        // 9. Zahlen im Zahlenring
        drawNumberRing(canvas, cx, cy, rDouble, rNumRing, paintNumberText)

        // 10. Trefferpunkte auf dem Hauptboard
        if (!isZoomView) {
            for (hit in dartHits) {
                val hx = cx + hit.x * rDouble
                val hy = cy + hit.y * rDouble
                drawHitMarker(canvas, hx, hy)
            }
        }

        if (isZoomView) {
            paintWire.strokeWidth = originalStrokeWidth
        }
    }

    fun drawNumberRing(
        canvas: Canvas,
        centerX: Float,
        centerY: Float,
        rDouble: Float,
        rNumRing: Float,
        numberPaint: Paint
    ) {
        // Zahlen-Schriftgröße proportional zum Double-Radius (Faktor 0.15f gemäß Standard)
        numberPaint.textSize = rDouble * 0.15f
        val numbersRadius = rNumRing - (rNumRing - rDouble) / 2f
        val textVerticalOffset = -((numberPaint.descent() + numberPaint.ascent()) / 2f)

        for (sectorIndex in 0..19) {
            val midAngle = -90f + sectorIndex * 18f
            var normalizedAngle = (midAngle + 180f) % 360f
            if (normalizedAngle < 0f) {
                normalizedAngle += 360f
            }
            normalizedAngle -= 180f

            val angleRadians = Math.toRadians(normalizedAngle.toDouble())
            // Obere Hälfte inklusive 6 (rechts) und 11 (links): sin(rad) <= 1e-3
            val rotationDeg = if (sin(angleRadians) <= 1e-3) {
                normalizedAngle + 90f
            } else {
                normalizedAngle - 90f
            }

            val midAngleRadians = Math.toRadians(midAngle.toDouble())
            val numberX = centerX + numbersRadius * cos(midAngleRadians).toFloat()
            val numberY = centerY + numbersRadius * sin(midAngleRadians).toFloat()
            val numberString = SECTORS[sectorIndex].toString()

            canvas.save()
            canvas.translate(numberX, numberY)
            canvas.rotate(rotationDeg)
            canvas.drawText(numberString, 0f, textVerticalOffset, numberPaint)
            canvas.restore()
        }
    }

    private fun drawRingSectors(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        isRedRing: Boolean = false
    ) {
        rectArc.set(cx - radius, cy - radius, cx + radius, cy + radius)
        for (i in 0..19) {
            val startAngle = -99f + i * 18f
            val paint = if (isRedRing) {
                if (i % 2 == 0) paintRed else paintGreen
            } else {
                if (i % 2 == 0) paintDarkSingle else paintCremeSingle
            }
            canvas.drawArc(rectArc, startAngle, 18f, true, paint)
        }
    }

    fun drawHitMarker(canvas: Canvas, px: Float, py: Float) {
        val rGlow = context.resources.getDimension(R.dimen.live_match_hit_glow_radius)
        val rCore = context.resources.getDimension(R.dimen.live_match_hit_core_radius)
        val rCenter = context.resources.getDimension(R.dimen.live_match_hit_center_radius)
        canvas.drawCircle(px, py, rGlow, paintGlowOuter)
        canvas.drawCircle(px, py, rCore, paintGlowInner)
        canvas.drawCircle(px, py, rCenter, paintHitCenter)
    }

    /**
     * Zeichnet einen stilisierten, perspektivisch verkürzten 2D-Dart (während des Flugs oder im Board steckend).
     * Die Spitze landet exakt auf (targetPx, targetPy).
     */
    fun drawFlyingOrStuckDart(
        canvas: Canvas,
        targetPx: Float,
        targetPy: Float,
        boardRadius: Float,
        flightProgress: Float,
        wobbleAngleDeg: Float
    ) {
        val viewW = canvas.width.toFloat().takeIf { it > 0f } ?: (targetPx * 2f)
        val viewH = canvas.height.toFloat().takeIf { it > 0f } ?: (targetPy * 2f)
        val centerX = viewW * 0.5f

        val isFlying = flightProgress < 1f
        val p = flightProgress.coerceIn(0f, 1f)

        val safeBoardRadius = boardRadius.coerceAtLeast(1f)
        val dxRatio = ((targetPx - centerX) / safeBoardRadius).coerceIn(-1.2f, 1.2f)
        val baseAngleDeg = -18f - dxRatio * 8f

        val curX: Float
        val curY: Float
        val scale: Float
        val angleDeg: Float

        if (isFlying) {
            val startX = centerX + safeBoardRadius * 0.22f + (targetPx - centerX) * 0.15f
            val startY = viewH + safeBoardRadius * 0.55f
            val arcHeight = safeBoardRadius * 0.30f
            val arcOffset = -4f * p * (1f - p) * arcHeight

            curX = startX + (targetPx - startX) * p
            curY = startY + (targetPy - startY) * p + arcOffset
            scale = 2.2f - 1.2f * p
            angleDeg = baseAngleDeg * (0.5f + 0.5f * p)
        } else {
            curX = targetPx
            curY = targetPy
            scale = 1.0f
            angleDeg = baseAngleDeg + wobbleAngleDeg
        }

        val dartLen = safeBoardRadius * 0.48f

        canvas.save()
        canvas.translate(curX, curY)
        canvas.rotate(angleDeg)
        canvas.scale(scale, scale)

        // 1. 4-Flügel-Flight (hintere/obere Flügel zuerst, dann vordere/untere Flügel für 3D-Tiefe)
        val yFlightBackFront = dartLen * 0.67f
        val yFlightBackShoulder = dartLen * 0.77f
        val yFlightBackTip = dartLen * 0.92f
        val wFlightBack = dartLen * 0.145f

        // Oberer/hinterer linker Flügel
        dartPath.reset()
        dartPath.moveTo(0f, yFlightBackFront)
        dartPath.lineTo(-wFlightBack * 0.85f, yFlightBackShoulder)
        dartPath.lineTo(-wFlightBack, yFlightBackTip)
        dartPath.lineTo(0f, dartLen * 0.88f)
        dartPath.close()
        canvas.drawPath(dartPath, paintDartFlightSecondary)

        // Oberer/hinterer rechter Flügel
        dartPath.reset()
        dartPath.moveTo(0f, yFlightBackFront)
        dartPath.lineTo(wFlightBack * 0.85f, yFlightBackShoulder)
        dartPath.lineTo(wFlightBack, yFlightBackTip)
        dartPath.lineTo(0f, dartLen * 0.88f)
        dartPath.close()
        canvas.drawPath(dartPath, paintDartFlightSecondary)

        // Vordere/untere Hauptflügel
        val yFlightFront = dartLen * 0.71f
        val yFlightShoulder = dartLen * 0.83f
        val yFlightTip = dartLen * 1.00f
        val wFlightFront = dartLen * 0.195f

        // Vorderer linker Flügel
        dartPath.reset()
        dartPath.moveTo(0f, yFlightFront)
        dartPath.lineTo(-wFlightFront * 0.78f, yFlightShoulder)
        dartPath.lineTo(-wFlightFront, yFlightTip * 0.97f)
        dartPath.lineTo(0f, yFlightTip * 0.93f)
        dartPath.close()
        canvas.drawPath(dartPath, paintDartFlightPrimary)

        // Vorderer rechter Flügel
        dartPath.reset()
        dartPath.moveTo(0f, yFlightFront)
        dartPath.lineTo(wFlightFront * 0.78f, yFlightShoulder)
        dartPath.lineTo(wFlightFront, yFlightTip * 0.97f)
        dartPath.lineTo(0f, yFlightTip * 0.93f)
        dartPath.close()
        canvas.drawPath(dartPath, paintDartFlightPrimary)

        // Zentraler Flight-Rücken (4. Perspektiv-Grat)
        val wFlightSpine = dartLen * 0.030f
        dartPath.reset()
        dartPath.moveTo(0f, yFlightFront)
        dartPath.lineTo(-wFlightSpine, yFlightShoulder)
        dartPath.lineTo(0f, yFlightTip)
        dartPath.lineTo(wFlightSpine, yFlightShoulder)
        dartPath.close()
        canvas.drawPath(dartPath, paintDartFlightSecondary)

        // 2. Schaft
        val yBarrelEnd = dartLen * 0.50f
        val yShaftEnd = dartLen * 0.85f
        val wShaftTop = dartLen * 0.032f
        val wShaftBot = dartLen * 0.018f
        dartPath.reset()
        dartPath.moveTo(-wShaftTop, yBarrelEnd)
        dartPath.lineTo(-wShaftBot, yShaftEnd)
        dartPath.lineTo(wShaftBot, yShaftEnd)
        dartPath.lineTo(wShaftTop, yBarrelEnd)
        dartPath.close()
        canvas.drawPath(dartPath, paintDartShaft)

        // 3. Barrel mit Grip-Ringen
        val yBarrelStart = dartLen * 0.15f
        val yBarrelMid1 = dartLen * 0.22f
        val yBarrelMid2 = dartLen * 0.43f
        val wBarrelFront = dartLen * 0.034f
        val wBarrelBody = dartLen * 0.052f
        val wBarrelRear = dartLen * 0.036f
        dartPath.reset()
        dartPath.moveTo(-wBarrelFront, yBarrelStart)
        dartPath.lineTo(-wBarrelBody, yBarrelMid1)
        dartPath.lineTo(-wBarrelBody, yBarrelMid2)
        dartPath.lineTo(-wBarrelRear, yBarrelEnd)
        dartPath.lineTo(wBarrelRear, yBarrelEnd)
        dartPath.lineTo(wBarrelBody, yBarrelMid2)
        dartPath.lineTo(wBarrelBody, yBarrelMid1)
        dartPath.lineTo(wBarrelFront, yBarrelStart)
        dartPath.close()
        canvas.drawPath(dartPath, paintDartBarrel)

        paintDartBarrelGrip.strokeWidth = (dartLen * 0.016f).coerceAtLeast(1.2f)
        val gripCount = 5
        for (g in 0 until gripCount) {
            val gy = yBarrelMid1 + (yBarrelMid2 - yBarrelMid1) * (g + 0.5f) / gripCount
            canvas.drawLine(-wBarrelBody * 0.92f, gy, wBarrelBody * 0.92f, gy, paintDartBarrelGrip)
        }

        // 4. Spitze (trifft exakt bei (0, 0) -> (targetPx, targetPy))
        val wPoint = dartLen * 0.022f
        dartPath.reset()
        dartPath.moveTo(0f, 0f)
        dartPath.lineTo(-wPoint, yBarrelStart)
        dartPath.lineTo(wPoint, yBarrelStart)
        dartPath.close()
        canvas.drawPath(dartPath, paintDartPoint)

        canvas.restore()
    }

    private fun Float.dpToPx(): Float = this * context.resources.displayMetrics.density
}
