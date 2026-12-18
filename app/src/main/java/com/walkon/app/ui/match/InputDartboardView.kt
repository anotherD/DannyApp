package com.walkon.app.ui.match

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.walkon.app.R
import com.walkon.app.domain.match.DartThrowInput
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Repräsentiert das Ergebnis einer Dart-Eingabe über das Touch-Board.
 */
data class DartInputResult(
    val sector: String,
    val score: Int,
    val hitPoint: DartHitPoint
)

/**
 * Wandelt ein [DartInputResult] in ein [DartThrowInput] um.
 */
fun DartInputResult.toDartThrowInput(): DartThrowInput {
    val isBullseye = (sector == "Bull" || score == 50)
    val isDouble = sector.startsWith("D")
    return DartThrowInput(
        sector = sector,
        score = score,
        isDouble = isDouble,
        isBullseye = isBullseye,
        hitX = hitPoint.x,
        hitY = hitPoint.y
    )
}

/**
 * Interaktives, vergrößertes Eingabe-Dartboard für manuelle Würfe gemäß Live-Match-Fachkonzept.
 */
class InputDartboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val renderer = DartboardRenderer(context)
    var onDartSelected: ((DartInputResult) -> Unit)? = null

    private var debugCheckoutCircles: List<CheckoutDebugCircle> = emptyList()

    fun setDebugCheckoutCircles(circles: List<CheckoutDebugCircle>) {
        debugCheckoutCircles = circles
        invalidate()
    }

    private val targetFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dartboard_debug_target_fill)
    }
    private val targetStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f.dpToPx()
        color = ContextCompat.getColor(context, R.color.dartboard_debug_target_stroke)
    }
    private val setupFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ContextCompat.getColor(context, R.color.dartboard_debug_setup_fill)
    }
    private val setupStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f.dpToPx()
        color = ContextCompat.getColor(context, R.color.dartboard_debug_setup_stroke)
    }

    var isBullOffMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        renderer.refreshColors()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val size = min(measuredWidth, measuredHeight)
        setMeasuredDimension(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        renderer.refreshColors()
        super.onDraw(canvas)

        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return

        val cx = viewW / 2f
        val cy = viewH / 2f
        val maxBoardRadius = (min(viewW, viewH) / 2f).coerceAtLeast(10f)
        val rDouble = (maxBoardRadius - 6f.dpToPx()) / DartboardRenderer.INPUT_R_NUMBER_RING

        if (isBullOffMode) {
            val rOuterMiss = rDouble * DartboardRenderer.INPUT_R_INNER_SINGLE
            val rOuterBull = rDouble * DartboardRenderer.INPUT_R_OUTER_BULL
            val rBullseye = rDouble * DartboardRenderer.INPUT_R_BULLSEYE
            renderer.drawBullOffBoard(canvas, cx, cy, rOuterMiss, rOuterBull, rBullseye)
        } else {
            renderer.drawBoardWithRadii(
                canvas = canvas,
                cx = cx,
                cy = cy,
                rDouble = rDouble,
                rNumRing = rDouble * DartboardRenderer.INPUT_R_NUMBER_RING,
                rOuterSingle = rDouble * DartboardRenderer.INPUT_R_OUTER_SINGLE,
                rTripleOuter = rDouble * DartboardRenderer.INPUT_R_TRIPLE_OUTER,
                rTripleInner = rDouble * DartboardRenderer.INPUT_R_INNER_SINGLE,
                rInnerSingle = rDouble * DartboardRenderer.INPUT_R_INNER_SINGLE,
                rOuterBull = rDouble * DartboardRenderer.INPUT_R_OUTER_BULL,
                rBullseye = rDouble * DartboardRenderer.INPUT_R_BULLSEYE,
                isZoomView = false,
                dartHits = emptyList()
            )
        }

        // Debug-Kreise zeichnen
        for (circle in debugCheckoutCircles) {
            val circleCx = cx + circle.normX * rDouble
            val circleCy = cy + circle.normY * rDouble
            val radius = circle.normRadius * rDouble
            val fillPaint = if (circle.isTargetCheckout) targetFillPaint else setupFillPaint
            val strokePaint = if (circle.isTargetCheckout) targetStrokePaint else setupStrokePaint
            canvas.drawCircle(circleCx, circleCy, radius, fillPaint)
            canvas.drawCircle(circleCx, circleCy, radius, strokePaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_UP -> {
                val viewW = width.toFloat()
                val viewH = height.toFloat()
                if (viewW <= 0f || viewH <= 0f) return false

                val cx = viewW / 2f
                val cy = viewH / 2f
                val maxBoardRadius = (min(viewW, viewH) / 2f).coerceAtLeast(10f)
                val rDouble = (maxBoardRadius - 6f.dpToPx()) / DartboardRenderer.INPUT_R_NUMBER_RING

                val touchX = event.x
                val touchY = event.y
                val normX = (touchX - cx) / rDouble
                val normY = (touchY - cy) / rDouble
                val radius = hypot(normX, normY)
                val angle = atan2(normY, normX)

                val sector: String
                val score: Int
                val visualR: Float
                val isMiss: Boolean

                if (isBullOffMode) {
                    if (radius <= DartboardRenderer.INPUT_R_BULLSEYE) {
                        sector = "Bull"
                        score = 50
                        visualR = 0.0f
                        isMiss = false
                    } else if (radius <= DartboardRenderer.INPUT_R_OUTER_BULL) {
                        sector = "25"
                        score = 25
                        visualR = 0.18f
                        isMiss = false
                    } else {
                        sector = "MISS"
                        score = 0
                        visualR = 0.38f
                        isMiss = true
                    }
                } else {
                    if (radius <= DartboardRenderer.INPUT_R_BULLSEYE) {
                        sector = "Bull"
                        score = 50
                        visualR = 0.0f
                        isMiss = false
                    } else if (radius <= DartboardRenderer.INPUT_R_OUTER_BULL) {
                        sector = "25"
                        score = 25
                        visualR = 0.065f
                        isMiss = false
                    } else if (radius > DartboardRenderer.INPUT_R_DOUBLE_OUTER) {
                        sector = "MISS"
                        score = 0
                        visualR = 1.08f
                        isMiss = true
                    } else {
                        val cartesianDeg = Math.toDegrees(angle.toDouble())
                        var angleFromTop = cartesianDeg + 90.0
                        if (angleFromTop < 0.0) angleFromTop += 360.0
                        val adjustedAngle = (angleFromTop + 9.0) % 360.0
                        val sectorIndex = (adjustedAngle / 18.0).toInt().coerceIn(0, 19)
                        val baseNumber = DartboardRenderer.SECTORS[sectorIndex]

                        if (radius <= DartboardRenderer.INPUT_R_INNER_SINGLE) {
                            sector = baseNumber.toString()
                            score = baseNumber
                            visualR = 0.40f
                            isMiss = false
                        } else if (radius <= DartboardRenderer.INPUT_R_TRIPLE_OUTER) {
                            sector = "T$baseNumber"
                            score = baseNumber * 3
                            visualR = 0.605f
                            isMiss = false
                        } else if (radius <= DartboardRenderer.INPUT_R_OUTER_SINGLE) {
                            sector = baseNumber.toString()
                            score = baseNumber
                            visualR = 0.79f
                            isMiss = false
                        } else {
                            sector = "D$baseNumber"
                            score = baseNumber * 2
                            visualR = 0.975f
                            isMiss = false
                        }
                    }
                }

                val visualX = visualR * cos(angle).toFloat()
                val visualY = visualR * sin(angle).toFloat()
                val hitPoint = DartHitPoint(visualX, visualY, isMiss)
                val result = DartInputResult(sector, score, hitPoint)
                onDartSelected?.invoke(result)
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun Float.dpToPx(): Float = this * resources.displayMetrics.density
}
