package com.danny.dannyapp.ui.match

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View
import kotlin.math.min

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
 * Custom View zur Darstellung des Dartboards (quadratisch 1:1) inklusive aller gesetzten DartHitPoints.
 */
class DartboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val dartHits = mutableListOf<DartHitPoint>()
    private val renderer = DartboardRenderer(context)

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

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        renderer.refreshColors()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val width = measuredWidth
        setMeasuredDimension(width, width) // 1:1 Square proportion
    }

    override fun onDraw(canvas: Canvas) {
        renderer.refreshColors()
        super.onDraw(canvas)

        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return

        val mainBoardCx = viewW / 2f
        val mainBoardCy = viewH / 2f
        val maxBoardRadius = (min(viewW, viewH) / 2f).coerceAtLeast(10f)
        val mainBoardDoubleRadius = (maxBoardRadius - 6f.dpToPx()) / 1.32f

        // Haupt-Dartboard zeichnen
        renderer.drawBoardContent(canvas, mainBoardCx, mainBoardCy, mainBoardDoubleRadius, isZoomView = false, dartHits = dartHits)
    }

    private fun Float.dpToPx(): Float = this * resources.displayMetrics.density
}
