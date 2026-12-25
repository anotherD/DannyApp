package com.walkon.app.ui.match

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.walkon.app.R
import com.walkon.app.ui.CardStyleHelper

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
    private val pathTileStroke = Path()
    private val rectTile = RectF()
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    init {
        if (isInEditMode) {
            dartHit = DartHitPoint(0.0f, -0.605f)
        }
    }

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

        val cornerRadius = resources.getDimension(R.dimen.live_match_dart_card_corner_radius)
        val strokeWidthPx = resources.getDimension(R.dimen.live_match_dart_card_stroke_width)
        val halfStroke = strokeWidthPx / 2f
        rectTile.set(halfStroke, halfStroke, viewW - halfStroke, viewH - halfStroke)

        val screenBgColor = ContextCompat.getColor(context, R.color.screen_bg)
        val (shadowColor, highlightColor) = CardStyleHelper.computeBevelColors(screenBgColor)

        val strokeRadius = (cornerRadius - halfStroke).coerceAtLeast(0f)
        pathTileStroke.reset()
        pathTileStroke.addRoundRect(
            rectTile,
            strokeRadius,
            strokeRadius,
            Path.Direction.CW
        )

        // Kachel-Hintergrund für leere Kachel
        canvas.drawRoundRect(rectTile, cornerRadius, cornerRadius, renderer.paintContainerBg)

        // Eingedrückter Bevel-Rahmen für leere Kachel
        CardStyleHelper.drawBevelCardPath(
            canvas = canvas,
            path = pathTileStroke,
            strokePaint = strokePaint,
            left = 0f,
            top = 0f,
            right = viewW,
            bottom = viewH,
            strokeWidthPx = strokeWidthPx,
            cornerRadiusPx = cornerRadius,
            topRightColor = shadowColor,
            bottomLeftColor = highlightColor,
            baseBevelColor = screenBgColor
        )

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

            // Leuchtender Einschlagpunkt genau in der Kachel-Mitte
            renderer.drawHitMarker(canvas, tileCx, tileCy)

            // Eingedrückter Bevel-Rahmen erneut aufbringen
            CardStyleHelper.drawBevelCardPath(
                canvas = canvas,
                path = pathTileStroke,
                strokePaint = strokePaint,
                left = 0f,
                top = 0f,
                right = viewW,
                bottom = viewH,
                strokeWidthPx = strokeWidthPx,
                cornerRadiusPx = cornerRadius,
                topRightColor = shadowColor,
                bottomLeftColor = highlightColor,
                baseBevelColor = screenBgColor
            )
        }
    }

    private fun Float.dpToPx(): Float = this * resources.displayMetrics.density
}
