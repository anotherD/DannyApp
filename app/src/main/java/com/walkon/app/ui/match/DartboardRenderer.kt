package com.walkon.app.ui.match

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.content.ContextCompat
import com.walkon.app.R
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
        color = ContextCompat.getColor(context, R.color.anthrazit_container)
    }

    val paintContainerStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.resources.getDimension(R.dimen.live_match_dart_card_stroke_width)
        color = ContextCompat.getColor(context, R.color.grau_rahmen_dunkel)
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

    init {
        refreshColors()
    }

    fun refreshColors() {
        val useAlt = context.appContainer.settingsManager.useAlternativeDartboardColors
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
    }

    private val rectArc = RectF()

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
        paintNumberText.textSize = rDouble * 0.15f
        val rNumbers = rNumRing - (rNumRing - rDouble) / 2f
        val textYOffset = (paintNumberText.descent() + paintNumberText.ascent()) / 2f

        for (i in 0..19) {
            val angleRad = Math.toRadians((-90.0 + i * 18.0))
            val nx = cx + rNumbers * cos(angleRad).toFloat()
            val ny = cy + rNumbers * sin(angleRad).toFloat() - textYOffset
            canvas.drawText(SECTORS[i].toString(), nx, ny, paintNumberText)
        }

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

    private fun Float.dpToPx(): Float = this * context.resources.displayMetrics.density
}
