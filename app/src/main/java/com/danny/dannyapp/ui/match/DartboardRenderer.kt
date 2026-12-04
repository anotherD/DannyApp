package com.danny.dannyapp.ui.match

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.content.ContextCompat
import com.danny.dannyapp.R
import com.danny.dannyapp.appContainer
import kotlin.math.cos
import kotlin.math.sin

/**
 * Gemeinsame Renderer-Klasse für Dartboard und DartZoomView zur Vermeidung von Code-Duplikation.
 */
class DartboardRenderer(private val context: Context) {
    companion object {
        val SECTORS = intArrayOf(20, 1, 18, 4, 13, 6, 10, 15, 2, 17, 3, 19, 7, 16, 8, 11, 14, 9, 12, 5)
        const val ZOOM_SCALE = 3.5f
    }

    val paintContainerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.anthrazit_container)
    }

    val paintContainerStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f.dpToPx()
        color = ContextCompat.getColor(context, R.color.grau_rahmen_dunkel)
    }

    val paintNumberRingBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dartboard_border)
    }

    val paintRed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dartboard_red)
    }

    val paintGreen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dartboard_green)
    }

    val paintDarkSingle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dartboard_dark_single)
    }

    val paintCremeSingle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dartboard_creme)
    }

    val paintWire = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f.dpToPx()
        color = ContextCompat.getColor(context, R.color.dartboard_wire)
    }

    val paintNumberText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.dartboard_numbers)
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    val paintGlowOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dartboard_hit_glow)
    }

    val paintGlowInner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dartboard_hit_core)
    }

    val paintHitCenter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, android.R.color.black)
    }

    val paintCrosshair = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f.dpToPx()
        color = ContextCompat.getColor(context, R.color.dartboard_hit_crosshair)
    }

    init {
        refreshColors()
    }

    fun refreshColors() {
        val useAlt = try {
            context.appContainer.settingsManager.useAlternativeDartboardColors
        } catch (e: Exception) {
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
        paintCrosshair.color = ContextCompat.getColor(context, if (useAlt) R.color.dartboard_alt_hit_crosshair else R.color.dartboard_hit_crosshair)
    }

    private val rectArc = RectF()

    fun drawBoardContent(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rDouble: Float,
        isZoomView: Boolean,
        dartHits: List<DartHitPoint> = emptyList()
    ) {
        val originalStrokeWidth = paintWire.strokeWidth
        if (isZoomView) {
            paintWire.strokeWidth = 1.2f.dpToPx() / ZOOM_SCALE
        }

        val rNumRing = rDouble * 1.32f
        val rOuterSingle = rDouble * 0.95f
        val rTripleOuter = rDouble * 0.63f
        val rTripleInner = rDouble * 0.58f
        val rInnerSingle = rDouble * 0.58f
        val rOuterBull = rDouble * 0.094f
        val rBullseye = rDouble * 0.037f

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
        val rNumbers = rDouble * 1.15f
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
