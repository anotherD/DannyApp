package com.walkon.app.ui.match

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import com.walkon.app.appContainer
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
 * Custom View zur Darstellung des Dartboards (quadratisch 1:1) inklusive aller gesetzten DartHitPoints
 * sowie der 2D-Dart-Wurf-Animation für CPU-Würfe.
 */
class DartboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        private const val MIN_ANIMATION_DELAY_MS = 400L
        private const val FLIGHT_DURATION_MS = 260L
        private const val WOBBLE_DURATION_MS = 180L
        private const val WOBBLE_MAX_AMPLITUDE_DEG = 7.5
    }

    private val dartHits = mutableListOf<DartHitPoint>()
    private val visibleHitPoints = mutableListOf<DartHitPoint>()
    private val stuckBotDarts = mutableListOf<DartHitPoint>()
    private val renderer = DartboardRenderer(context)

    private var animatingDart: DartHitPoint? = null
    private var animatingFlightProgress: Float = 0f
    private var animatingWobbleAngleDeg: Float = 0f
    private var activeAnimator: Animator? = null

    private var lastDartList: List<DartHitPoint> = emptyList()
    private var lastIsBotTurn: Boolean = false
    private var isTakeoutCleared: Boolean = false

    fun setDarts(darts: List<DartHitPoint>, isBotTurn: Boolean = false) {
        if (!isBotTurn || darts.isEmpty()) {
            cancelActiveAnimator()
            animatingDart = null
            stuckBotDarts.clear()
            dartHits.clear()
            dartHits.addAll(darts)
            visibleHitPoints.clear()
            visibleHitPoints.addAll(darts)
            lastDartList = darts.toList()
            lastIsBotTurn = isBotTurn
            isTakeoutCleared = false
            invalidate()
            return
        }

        if (lastIsBotTurn && darts == lastDartList) {
            return
        }

        cancelActiveAnimator()
        animatingDart = null
        isTakeoutCleared = false

        dartHits.clear()
        dartHits.addAll(darts)
        lastDartList = darts.toList()
        lastIsBotTurn = true

        val settingsManager = context.appContainer.settingsManager
        val availableDelayMs = if (darts.size == 1) {
            settingsManager.botDelayFirstDartMs
        } else {
            settingsManager.botDelayNextDartMs
        }

        if (!settingsManager.showCpuThrowAnimation || availableDelayMs < MIN_ANIMATION_DELAY_MS) {
            visibleHitPoints.clear()
            visibleHitPoints.addAll(darts)
            stuckBotDarts.clear()
            if (settingsManager.showCpuThrowAnimation && settingsManager.keepCpuDartsInBoard) {
                stuckBotDarts.addAll(darts)
            }
            invalidate()
            return
        }

        val previousDarts = darts.dropLast(1)
        val newDart = darts.last()

        visibleHitPoints.clear()
        visibleHitPoints.addAll(previousDarts)

        stuckBotDarts.clear()
        if (settingsManager.keepCpuDartsInBoard) {
            stuckBotDarts.addAll(previousDarts)
        }

        animatingDart = newDart
        animatingFlightProgress = 0f
        animatingWobbleAngleDeg = 0f
        invalidate()

        val flightAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = FLIGHT_DURATION_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                animatingFlightProgress = anim.animatedValue as Float
                animatingWobbleAngleDeg = 0f
                invalidate()
            }
        }

        val wobbleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = WOBBLE_DURATION_MS
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val t = anim.animatedValue as Float
                animatingFlightProgress = 1f
                animatingWobbleAngleDeg = (sin(t * Math.PI * 3.0) * (1.0 - t) * WOBBLE_MAX_AMPLITUDE_DEG).toFloat()
                invalidate()
            }
        }

        val animatorSet = AnimatorSet().apply {
            playSequentially(flightAnimator, wobbleAnimator)
            addListener(object : AnimatorListenerAdapter() {
                private var wasCanceled = false

                override fun onAnimationCancel(animation: Animator) {
                    wasCanceled = true
                }

                override fun onAnimationEnd(animation: Animator) {
                    if (wasCanceled) return
                    animatingDart = null
                    animatingFlightProgress = 1f
                    animatingWobbleAngleDeg = 0f
                    visibleHitPoints.clear()
                    visibleHitPoints.addAll(dartHits)
                    stuckBotDarts.clear()
                    if (!isTakeoutCleared && context.appContainer.settingsManager.keepCpuDartsInBoard) {
                        stuckBotDarts.addAll(dartHits)
                    }
                    activeAnimator = null
                    invalidate()
                }
            })
        }

        activeAnimator = animatorSet
        animatorSet.start()
    }

    fun clearStuckBotDartsForTakeout() {
        cancelActiveAnimator()
        animatingDart = null
        stuckBotDarts.clear()
        visibleHitPoints.clear()
        visibleHitPoints.addAll(dartHits)
        isTakeoutCleared = true
        invalidate()
    }

    fun addDart(dart: DartHitPoint) {
        dartHits.add(dart)
        visibleHitPoints.add(dart)
        invalidate()
    }

    fun clearDarts() {
        cancelActiveAnimator()
        animatingDart = null
        stuckBotDarts.clear()
        dartHits.clear()
        visibleHitPoints.clear()
        lastDartList = emptyList()
        lastIsBotTurn = false
        isTakeoutCleared = false
        invalidate()
    }

    private fun cancelActiveAnimator() {
        activeAnimator?.cancel()
        activeAnimator = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        renderer.refreshColors()
    }

    override fun onDetachedFromWindow() {
        cancelActiveAnimator()
        super.onDetachedFromWindow()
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

        // Haupt-Dartboard inklusive Trefferpunkte zeichnen
        renderer.drawBoardContent(
            canvas,
            mainBoardCx,
            mainBoardCy,
            mainBoardDoubleRadius,
            isZoomView = false,
            dartHits = visibleHitPoints
        )

        // Steckende Bot-Darts zeichnen
        for (stuckDart in stuckBotDarts) {
            val hx = mainBoardCx + stuckDart.x * mainBoardDoubleRadius
            val hy = mainBoardCy + stuckDart.y * mainBoardDoubleRadius
            renderer.drawFlyingOrStuckDart(
                canvas = canvas,
                targetPx = hx,
                targetPy = hy,
                boardRadius = mainBoardDoubleRadius,
                flightProgress = 1f,
                wobbleAngleDeg = 0f
            )
        }

        // Aktuell fliegenden oder nachfedernden Bot-Dart zeichnen
        val activeDart = animatingDart
        if (activeDart != null) {
            val hx = mainBoardCx + activeDart.x * mainBoardDoubleRadius
            val hy = mainBoardCy + activeDart.y * mainBoardDoubleRadius
            renderer.drawFlyingOrStuckDart(
                canvas = canvas,
                targetPx = hx,
                targetPy = hy,
                boardRadius = mainBoardDoubleRadius,
                flightProgress = animatingFlightProgress,
                wobbleAngleDeg = animatingWobbleAngleDeg
            )
        }
    }

    private fun Float.dpToPx(): Float = this * resources.displayMetrics.density
}
