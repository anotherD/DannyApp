package com.danny.dannyapp.ui.match

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import com.danny.dannyapp.R

/**
 * Custom View zur Darstellung einer einzelnen 3.5x vergrößerten Dart-Zoom-Kachel.
 */
class DartZoomView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var dartHit: DartHitPoint? = null
    private val renderer = DartboardRenderer(context)
    private val pathTileClip = Path()
    private val rectTile = RectF()

    fun setDartHit(hit: DartHitPoint?) {
        dartHit = hit
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        renderer.refreshColors()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val width = measuredWidth
        val height = (width * 0.75f).toInt()
        setMeasuredDimension(width, height)
    }

    override fun onDraw(canvas: Canvas) {
        renderer.refreshColors()
        super.onDraw(canvas)

        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return

        val cornerRadius = 8f.dpToPx()
        rectTile.set(0f, 0f, viewW, viewH)

        // Kachel-Hintergrund & Rahmen
        canvas.drawRoundRect(rectTile, cornerRadius, cornerRadius, renderer.paintContainerBg)
        canvas.drawRoundRect(rectTile, cornerRadius, cornerRadius, renderer.paintContainerStroke)

        val hit = dartHit
        if (hit != null) {
            val virtualCx = viewW / 2f
            val virtualCy = viewH / 2f
            val referenceBoardSize = viewW * 3.0f + 2f * resources.getDimension(R.dimen.live_match_dart_card_spacing)
            val maxBoardRadius = (referenceBoardSize / 2f).coerceAtLeast(10f)
            val virtualDoubleRadius = (maxBoardRadius - 6f.dpToPx()) / 1.32f

            val hitPx = virtualCx + hit.x * virtualDoubleRadius
            val hitPy = virtualCy + hit.y * virtualDoubleRadius

            val tileCx = rectTile.centerX()
            val tileCy = rectTile.centerY()

            pathTileClip.reset()
            pathTileClip.addRoundRect(rectTile, cornerRadius, cornerRadius, Path.Direction.CW)

            canvas.save()
            canvas.clipPath(pathTileClip)

            // Transformation für 3.5x Zoom um den jeweiligen Trefferpunkt
            canvas.translate(tileCx, tileCy)
            canvas.scale(DartboardRenderer.ZOOM_SCALE, DartboardRenderer.ZOOM_SCALE)
            canvas.translate(-hitPx, -hitPy)

            // Board im Zoom-Ausschnitt zeichnen
            renderer.drawBoardContent(canvas, virtualCx, virtualCy, virtualDoubleRadius, isZoomView = true)

            canvas.restore()

            // Subtiles Fadenkreuz in Zoom-Kachel
            val chSize = 6f.dpToPx()
            canvas.drawLine(tileCx - chSize, tileCy, tileCx + chSize, tileCy, renderer.paintCrosshair)
            canvas.drawLine(tileCx, tileCy - chSize, tileCx, tileCy + chSize, renderer.paintCrosshair)

            // Leuchtender Einschlagpunkt genau in der Kachel-Mitte
            renderer.drawHitMarker(canvas, tileCx, tileCy)

            // Kachel-Rahmen erneut aufbringen
            canvas.drawRoundRect(rectTile, cornerRadius, cornerRadius, renderer.paintContainerStroke)
        }
    }

    private fun Float.dpToPx(): Float = this * resources.displayMetrics.density
}
