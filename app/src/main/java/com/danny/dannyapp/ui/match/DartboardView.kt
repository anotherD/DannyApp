package com.danny.dannyapp.ui.match

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.danny.dannyapp.R
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Repräsentiert einen Dart-Trefferpunkt in normierten Dartboard-Koordinaten.
 *
 * @param x X-Koordinate (-1.0f = linker Rand des Double-Rings, 0.0f = Bullseye-Mitte, +1.0f = rechter Rand des Double-Rings)
 * @param y Y-Koordinate (-1.0f = oberer Rand des Double-Rings / 20er-Feld, 0.0f = Bullseye-Mitte, +1.0f = unterer Rand / 3er-Feld)
 * @param isMiss True, wenn der Dart das Board verfehlt hat.
 */
data class DartHitPoint(
    val x: Float,
    val y: Float,
    val isMiss: Boolean = false
)

/**
 * Custom View zur Darstellung des Dartboards inklusive 3 Zoom-Kacheln für die einzelnen Darts.
 */
class DartboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        private val SECTORS = intArrayOf(20, 1, 18, 4, 13, 6, 10, 15, 2, 17, 3, 19, 7, 16, 8, 11, 14, 9, 12, 5)
        private const val ZOOM_SCALE = 3.5f
    }

    private val dartHits = mutableListOf<DartHitPoint>()

    // Paints (wiederverwendet für hohe Performance ohne Allocations in onDraw)
    private val paintContainerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.anthrazit_container)
    }

    private val paintContainerStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f.dpToPx()
        color = ContextCompat.getColor(context, R.color.grau_rahmen_dunkel)
    }

    private val paintNumberRingBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.anthrazit_tief)
    }

    private val paintRed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.rot_haupt)
    }

    private val paintGreen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dartboard_green)
    }

    private val paintDarkSingle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dartboard_dark_single)
    }

    private val paintCremeSingle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dartboard_creme)
    }

    private val paintWire = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f.dpToPx()
        color = ContextCompat.getColor(context, R.color.dartboard_wire)
    }

    private val paintNumberText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private val paintGlowOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dartboard_hit_glow)
    }

    private val paintGlowInner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dartboard_hit_core)
    }

    private val paintHitCenter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.BLACK
    }

    private val paintCrosshair = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f.dpToPx()
        color = ContextCompat.getColor(context, R.color.dartboard_crosshair)
    }

    private val pathTileClip = Path()
    private val rectTile = RectF()
    private val rectArc = RectF()

    fun setDarts(darts: List<DartHitPoint>) {
        dartHits.clear()
        dartHits.addAll(darts)
        invalidate()
    }

    fun addDart(dart: DartHitPoint) {
        dartHits.add(dart)
        invalidate()
    }

    fun clearDarts() {
        dartHits.clear()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return

        val spacing = resources.getDimension(R.dimen.live_match_dart_card_spacing)
        val tileW = (viewW - 2f * spacing) / 3f
        val tileH = (tileW * 0.75f).coerceAtMost(viewH * 0.28f)
        val cornerRadius = 8f.dpToPx()

        // 1. Zoom-Kacheln oben berechnen und zeichnen
        val gapBelowTiles = spacing
        val boardAreaTop = tileH + gapBelowTiles
        val boardAreaH = viewH - boardAreaTop

        val mainBoardCx = viewW / 2f
        val mainBoardCy = boardAreaTop + boardAreaH / 2f
        val maxBoardRadius = (min(viewW, boardAreaH) / 2f).coerceAtLeast(10f)
        val mainBoardDoubleRadius = (maxBoardRadius - 6f.dpToPx()) / 1.32f

        for (k in 0..2) {
            val tileLeft = k * (tileW + spacing)
            val tileTop = 0f
            val tileRight = tileLeft + tileW
            val tileBottom = tileH

            rectTile.set(tileLeft, tileTop, tileRight, tileBottom)

            // Kachel-Hintergrund & Rahmen
            canvas.drawRoundRect(rectTile, cornerRadius, cornerRadius, paintContainerBg)
            canvas.drawRoundRect(rectTile, cornerRadius, cornerRadius, paintContainerStroke)

            if (k < dartHits.size) {
                val hit = dartHits[k]
                val hitPx = mainBoardCx + hit.x * mainBoardDoubleRadius
                val hitPy = mainBoardCy + hit.y * mainBoardDoubleRadius

                val tileCx = rectTile.centerX()
                val tileCy = rectTile.centerY()

                pathTileClip.reset()
                pathTileClip.addRoundRect(rectTile, cornerRadius, cornerRadius, Path.Direction.CW)

                canvas.save()
                canvas.clipPath(pathTileClip)

                // Transformation für 3.5x Zoom um den jeweiligen Trefferpunkt
                canvas.translate(tileCx, tileCy)
                canvas.scale(ZOOM_SCALE, ZOOM_SCALE)
                canvas.translate(-hitPx, -hitPy)

                // Board im Zoom-Ausschnitt zeichnen
                drawBoardContent(canvas, mainBoardCx, mainBoardCy, mainBoardDoubleRadius, isZoomView = true)

                canvas.restore()

                // Subtiles Fadenkreuz in Zoom-Kachel
                val chSize = 6f.dpToPx()
                canvas.drawLine(tileCx - chSize, tileCy, tileCx + chSize, tileCy, paintCrosshair)
                canvas.drawLine(tileCx, tileCy - chSize, tileCx, tileCy + chSize, paintCrosshair)

                // Leuchtender Einschlagpunkt genau in der Kachel-Mitte
                drawHitMarker(canvas, tileCx, tileCy)

                // Kachel-Rahmen erneut aufbringen
                canvas.drawRoundRect(rectTile, cornerRadius, cornerRadius, paintContainerStroke)
            }
        }

        // 2. Haupt-Dartboard darunter zeichnen
        drawBoardContent(canvas, mainBoardCx, mainBoardCy, mainBoardDoubleRadius, isZoomView = false)
    }

    private fun drawBoardContent(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rDouble: Float,
        isZoomView: Boolean
    ) {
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

    private fun drawHitMarker(canvas: Canvas, px: Float, py: Float) {
        canvas.drawCircle(px, py, 6.5f.dpToPx(), paintGlowOuter)
        canvas.drawCircle(px, py, 3.5f.dpToPx(), paintGlowInner)
        canvas.drawCircle(px, py, 1.2f.dpToPx(), paintHitCenter)
    }

    private fun Float.dpToPx(): Float = this * resources.displayMetrics.density
}
