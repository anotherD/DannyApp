package com.walkon.app.ui

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable
import android.util.StateSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewParent
import android.widget.Button
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withSave
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.walkon.app.R
import com.walkon.app.data.db.PLACEHOLDER_OPEN_DRAW_ID
import com.walkon.app.ui.model.MatchUiModel

object CardStyleHelper {

    /**
     * Applies the match card background, border stroke, badge stroke, player names text styles,
     * and scores according to the Modern or Classic style setting.
     */
    fun applyMatchCardStyle(
        card: MaterialCardView,
        item: MatchUiModel,
        player1Name: TextView,
        player1Score: TextView,
        player2Name: TextView,
        player2Score: TextView,
        matchIndexBadge: TextView? = null,
        scoreDivider: TextView? = null,
        highlightUserMatch: Boolean = true
    ) {
        val context = card.context
        val match = item.match

        val colorTextHell = ContextCompat.getColor(context, R.color.text_primary)
        val colorTextGedaempft = ContextCompat.getColor(context, R.color.text_secondary)

        val isByeMatch = match.player1Id == PLACEHOLDER_OPEN_DRAW_ID || match.player2Id == PLACEHOLDER_OPEN_DRAW_ID
        if (isByeMatch) {
            player1Score.visibility = View.INVISIBLE
            player2Score.visibility = View.INVISIBLE
            scoreDivider?.visibility = View.INVISIBLE
            player1Score.text = ""
            player2Score.text = ""
        } else {
            player1Score.visibility = View.VISIBLE
            player2Score.visibility = View.VISIBLE
            scoreDivider?.visibility = View.VISIBLE
        }

        val isHighlightedUser = item.isUserMatch && highlightUserMatch

        val cardBg = when {
            isHighlightedUser -> ContextCompat.getColor(context, R.color.match_card_user)
            !item.isCompleted -> ContextCompat.getColor(context, R.color.match_card_pending)
            else -> ContextCompat.getColor(context, R.color.match_card_completed)
        }

        val badgeStrokeWidth = context.resources.getDimensionPixelSize(R.dimen.match_card_stroke_width)

        if (matchIndexBadge != null) {
            matchIndexBadge.background = null
            card.strokeWidth = 0
            card.cardElevation = 0f
            card.setCardBackgroundColor(Color.TRANSPARENT)

            val defaultTabHeight = context.resources.getDimensionPixelSize(R.dimen.match_card_badge_top_inset)
            val defaultTabWidth = (80 * context.resources.displayMetrics.density).toInt()
            val tabHeightPx = (matchIndexBadge.height.takeIf { it > 0 } ?: defaultTabHeight).toFloat()
            val tabWidthPx = (matchIndexBadge.width.takeIf { it > 0 } ?: defaultTabWidth).toFloat()
            val cornerRadiusPx = context.resources.getDimension(R.dimen.match_card_corner_radius)
            val curveSpreadPx = 18f * context.resources.displayMetrics.density

            val existingDrawable = card.background as? BevelCardDrawable
            val drawable = if (existingDrawable != null) {
                val changed = existingDrawable.fillColor != cardBg ||
                        existingDrawable.strokeWidthPx != badgeStrokeWidth.toFloat() ||
                        existingDrawable.cornerRadiusPx != cornerRadiusPx ||
                        existingDrawable.tabWidthPx != tabWidthPx ||
                        existingDrawable.tabHeightPx != tabHeightPx ||
                        existingDrawable.curveSpreadPx != curveSpreadPx

                existingDrawable.fillColor = cardBg
                existingDrawable.strokeWidthPx = badgeStrokeWidth.toFloat()
                existingDrawable.cornerRadiusPx = cornerRadiusPx
                existingDrawable.tabWidthPx = tabWidthPx
                existingDrawable.tabHeightPx = tabHeightPx
                existingDrawable.curveSpreadPx = curveSpreadPx

                if (changed) {
                    card.invalidate()
                }
                existingDrawable
            } else {
                BevelCardDrawable(
                    fillColor = cardBg,
                    strokeWidthPx = badgeStrokeWidth.toFloat(),
                    cornerRadiusPx = cornerRadiusPx,
                    tabWidthPx = tabWidthPx,
                    tabHeightPx = tabHeightPx,
                    curveSpreadPx = curveSpreadPx
                ).also { card.background = it }
            }

            val oldBadgeListener = matchIndexBadge.tag as? View.OnLayoutChangeListener
            if (oldBadgeListener != null) {
                matchIndexBadge.removeOnLayoutChangeListener(oldBadgeListener)
            }

            val badgeLayoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                val w = v.width
                val h = v.height
                if (w > 0 && h > 0) {
                    drawable.tabWidthPx = w.toFloat()
                    drawable.tabHeightPx = h.toFloat()
                    card.invalidate()
                }
            }
            matchIndexBadge.addOnLayoutChangeListener(badgeLayoutListener)
            matchIndexBadge.tag = badgeLayoutListener
        } else {
            card.setCardBackgroundColor(cardBg)
        }

        if (item.isCompleted) {
            player1Score.text = match.player1Score.toString()
            player2Score.text = match.player2Score.toString()

            when (item.winnerId) {
                match.player1Id -> {
                    player1Name.setTypeface(null, Typeface.BOLD)
                    player1Score.setTypeface(null, Typeface.BOLD)
                    player1Name.setTextColor(colorTextHell)
                    player1Score.setTextColor(colorTextHell)

                    player2Name.setTypeface(null, Typeface.NORMAL)
                    player2Score.setTypeface(null, Typeface.NORMAL)
                    player2Name.setTextColor(colorTextGedaempft)
                    player2Score.setTextColor(colorTextGedaempft)
                }
                match.player2Id -> {
                    player2Name.setTypeface(null, Typeface.BOLD)
                    player2Score.setTypeface(null, Typeface.BOLD)
                    player2Name.setTextColor(colorTextHell)
                    player2Score.setTextColor(colorTextHell)

                    player1Name.setTypeface(null, Typeface.NORMAL)
                    player1Score.setTypeface(null, Typeface.NORMAL)
                    player1Name.setTextColor(colorTextGedaempft)
                    player1Score.setTextColor(colorTextGedaempft)
                }
                else -> {
                    player1Name.setTypeface(null, Typeface.NORMAL)
                    player1Score.setTypeface(null, Typeface.NORMAL)
                    player1Name.setTextColor(colorTextHell)
                    player1Score.setTextColor(colorTextHell)

                    player2Name.setTypeface(null, Typeface.NORMAL)
                    player2Score.setTypeface(null, Typeface.NORMAL)
                    player2Name.setTextColor(colorTextHell)
                    player2Score.setTextColor(colorTextHell)
                }
            }
        } else {
            player1Score.text = "-"
            player2Score.text = "-"

            player1Name.setTypeface(null, Typeface.NORMAL)
            player1Score.setTypeface(null, Typeface.NORMAL)
            player1Name.setTextColor(colorTextHell)
            player1Score.setTextColor(colorTextHell)

            player2Name.setTypeface(null, Typeface.NORMAL)
            player2Score.setTypeface(null, Typeface.NORMAL)
            player2Name.setTextColor(colorTextHell)
            player2Score.setTextColor(colorTextHell)
        }
    }

    /**
     * Wendet einen einheitlichen Lichtschein-Rahmen auf eine [MaterialCardView] an.
     */
    fun applyBevelCardBorder(
        card: MaterialCardView,
        fillColorOverride: Int? = null,
        strokeWidthPxOverride: Int? = null,
        isInsetOverride: Boolean? = null,
        baseBevelColorOverride: Int? = null
    ) {
        val bevelDrawable = card.background as? BevelCardDrawable
        val fillColor = fillColorOverride
            ?: bevelDrawable?.fillColor
            ?: card.cardBackgroundColor?.defaultColor
            ?: ContextCompat.getColor(card.context, R.color.card_bg)

        val strokeWidthPx = (strokeWidthPxOverride
            ?: bevelDrawable?.strokeWidthPx?.toInt()
            ?: card.strokeWidth).toFloat()

        val cornerRadiusPx = bevelDrawable?.cornerRadiusPx ?: card.radius

        val isInset = isInsetOverride
            ?: bevelDrawable?.isInset
            ?: (card.cardElevation < 0f)

        val baseBevelColor = baseBevelColorOverride
            ?: if (isInset) {
                bevelDrawable?.baseBevelColor ?: ContextCompat.getColor(card.context, R.color.dialog_bg)
            } else {
                fillColor
            }
        card.strokeWidth = 0
        card.cardElevation = 0f
        card.setCardBackgroundColor(Color.TRANSPARENT)

        if (bevelDrawable != null) {
            val changed = bevelDrawable.fillColor != fillColor ||
                    bevelDrawable.strokeWidthPx != strokeWidthPx ||
                    bevelDrawable.cornerRadiusPx != cornerRadiusPx ||
                    bevelDrawable.isInset != isInset ||
                    bevelDrawable.baseBevelColor != baseBevelColor

            bevelDrawable.fillColor = fillColor
            bevelDrawable.strokeWidthPx = strokeWidthPx
            bevelDrawable.cornerRadiusPx = cornerRadiusPx
            bevelDrawable.isInset = isInset
            bevelDrawable.baseBevelColor = baseBevelColor

            if (changed) {
                card.invalidate()
            }
        } else {
            card.background = BevelCardDrawable(
                fillColor = fillColor,
                strokeWidthPx = strokeWidthPx,
                cornerRadiusPx = cornerRadiusPx,
                isInset = isInset,
                baseBevelColor = baseBevelColor
            )
        }
    }

    /**
     * Zeichnet die 5-Zonen-Licht-/Schatten-Geometrie für Karten und Schalter.
     */
    fun drawBevelCardPath(
        canvas: Canvas,
        path: Path,
        strokePaint: Paint,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        strokeWidthPx: Float,
        cornerRadiusPx: Float,
        topRightColor: Int,
        bottomLeftColor: Int,
        baseBevelColor: Int,
        tabHeightPx: Float = 0f
    ) {
        if (strokeWidthPx <= 0f) return

        strokePaint.strokeWidth = strokeWidthPx
        val cornerZone = cornerRadiusPx.coerceAtLeast(strokeWidthPx)
        val topEdgeBottom = top + tabHeightPx + strokeWidthPx
        val topCornerBottom = top + tabHeightPx + cornerZone

        // 1. Obere Rahmenlinie + Ecke oben-rechts (topRightColor)
        strokePaint.shader = null
        strokePaint.color = topRightColor
        canvas.withSave {
            canvas.clipRect(RectF(left, top, right, topEdgeBottom))
            canvas.drawPath(path, strokePaint)
        }
        canvas.withSave {
            canvas.clipRect(RectF(left + cornerZone, topEdgeBottom, right, topCornerBottom))
            canvas.drawPath(path, strokePaint)
        }

        // 2. Rechte Rahmenlinie (topRightColor)
        canvas.withSave {
            canvas.clipRect(RectF(right - strokeWidthPx, topCornerBottom, right, bottom))
            canvas.drawPath(path, strokePaint)
        }

        // 3. Linke & Untere Rahmenlinie + Ecke unten-links (bottomLeftColor)
        strokePaint.shader = null
        strokePaint.color = bottomLeftColor
        canvas.withSave {
            canvas.clipRect(RectF(left, topCornerBottom, left + cornerZone, bottom))
            canvas.drawPath(path, strokePaint)
        }
        canvas.withSave {
            canvas.clipRect(RectF(left + cornerZone, bottom - cornerZone, right - cornerZone, bottom))
            canvas.drawPath(path, strokePaint)
        }

        // 4. Farbverlauf oben-links (unterhalb von y = topEdgeBottom)
        strokePaint.shader = LinearGradient(
            left, topEdgeBottom,
            left, topCornerBottom.coerceAtLeast(topEdgeBottom + 1f),
            intArrayOf(topRightColor, baseBevelColor, bottomLeftColor),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.withSave {
            canvas.clipRect(RectF(left, topEdgeBottom, left + cornerZone, topCornerBottom))
            canvas.drawPath(path, strokePaint)
        }

        // 5. Farbverlauf unten-rechts (links von x = right - strokeWidthPx)
        strokePaint.shader = LinearGradient(
            right - cornerZone, top,
            (right - strokeWidthPx).coerceAtLeast(right - cornerZone + 1f), top,
            intArrayOf(bottomLeftColor, baseBevelColor, topRightColor),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.withSave {
            canvas.clipRect(RectF(right - cornerZone, bottom - cornerZone, right - strokeWidthPx, bottom))
            canvas.drawPath(path, strokePaint)
        }

        strokePaint.shader = null
    }

    /**
     * Gestaltet den Button im "Schalter in einer Fassung"-Look.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun applySwitchButtonStyle(
        button: Button,
        @ColorRes fillColorRes: Int
    ) {
        if (button.background is SwitchButtonStateListDrawable) return

        val context = button.context
        val fillColor = ContextCompat.getColor(context, fillColorRes)
        val frameWidthPx = context.resources.getDimension(R.dimen.action_button_frame_width)
        val cornerRadiusPx = context.resources.getDimension(R.dimen.action_button_corner_radius)
        val bevelWidthPx = context.resources.getDimension(R.dimen.action_button_bevel_width)
        val releasedOverhangPx = context.resources.getDimension(R.dimen.action_button_released_overhang)

        val originalTextSize = button.textSize
        val materialButton = button as? MaterialButton
        val originalIconSize = materialButton?.iconSize ?: 0

        val originalMinWidth = button.minWidth
        val originalMinHeight = button.minHeight

        button.setTextSize(TypedValue.COMPLEX_UNIT_PX, originalTextSize * 1.04f)
        if (materialButton != null && originalIconSize > 0) {
            materialButton.iconSize = (originalIconSize * 1.04f).toInt()
        }

        button.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    if (button.width > 0) button.minWidth = button.width
                    if (button.height > 0) button.minHeight = button.height
                    button.setTextSize(TypedValue.COMPLEX_UNIT_PX, originalTextSize)
                    if (materialButton != null && originalIconSize > 0) {
                        materialButton.iconSize = originalIconSize
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    button.minWidth = originalMinWidth
                    button.minHeight = originalMinHeight
                    button.setTextSize(TypedValue.COMPLEX_UNIT_PX, originalTextSize * 1.04f)
                    if (materialButton != null && originalIconSize > 0) {
                        materialButton.iconSize = (originalIconSize * 1.04f).toInt()
                    }
                }
            }
            false
        }

        val pressedDrawable = SwitchButtonDrawable(
            button = button,
            fillColor = fillColor,
            isPressed = true,
            frameWidthPx = frameWidthPx,
            cornerRadiusPx = cornerRadiusPx,
            bevelWidthPx = bevelWidthPx,
            releasedOverhangPx = releasedOverhangPx
        )

        val defaultDrawable = SwitchButtonDrawable(
            button = button,
            fillColor = fillColor,
            isPressed = false,
            frameWidthPx = frameWidthPx,
            cornerRadiusPx = cornerRadiusPx,
            bevelWidthPx = bevelWidthPx,
            releasedOverhangPx = releasedOverhangPx
        )

        val stateListDrawable = SwitchButtonStateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressedDrawable)
            addState(StateSet.WILD_CARD, defaultDrawable)
        }

        button.backgroundTintList = null
        button.background = stateListDrawable
    }

    /**
     * Durchläuft [rootView] rekursiv und wendet [applyBevelCardBorder] auf alle
     * [MaterialCardView]-Instanzen sowie [applySwitchButtonStyle] auf alle durch Tag markierte Buttons an.
     */
    fun applyBevelCardBordersToHierarchy(rootView: View) {
        if (rootView is MaterialCardView) {
            applyBevelCardBorder(rootView)
        } else if (rootView is Button) {
            when (rootView.tag) {
                "switch_button_primary" -> applySwitchButtonStyle(rootView, R.color.button_primary_bg)
                "switch_button_secondary" -> applySwitchButtonStyle(rootView, R.color.button_secondary_bg)
            }
        }
        if (rootView is ViewGroup) {
            for (i in 0 until rootView.childCount) {
                applyBevelCardBordersToHierarchy(rootView.getChildAt(i))
            }
        }
    }
}

private fun resolveContainerBackgroundColor(view: View): Int {
    var current: ViewParent? = view.parent
    while (current != null) {
        if (current is View) {
            val bg = current.background
            if (bg is BevelCardDrawable) {
                return bg.fillColor
            }
            if (bg is ColorDrawable && Color.alpha(bg.color) == 255) {
                return bg.color
            }
        }
        current = current.parent
    }
    return ContextCompat.getColor(view.context, R.color.screen_bg)
}

private class SwitchButtonStateListDrawable : StateListDrawable()

private class SwitchButtonDrawable(
    private val button: View,
    private val fillColor: Int,
    private val isPressed: Boolean,
    private val frameWidthPx: Float,
    private val cornerRadiusPx: Float,
    private val bevelWidthPx: Float,
    private val releasedOverhangPx: Float
) : Drawable() {
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val switchFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val framePath = Path()
    private val frameStrokePath = Path()
    private val switchFillPath = Path()
    private val switchBevelPath = Path()

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return

        val left = bounds.left.toFloat()
        val top = bounds.top.toFloat()
        val right = bounds.right.toFloat()
        val bottom = bounds.bottom.toFloat()

        // 1. Äußere Fassung
        val containerBgColor = resolveContainerBackgroundColor(button)
        framePaint.color = containerBgColor
        framePath.reset()
        framePath.addRoundRect(
            RectF(left, top, right, bottom),
            cornerRadiusPx,
            cornerRadiusPx,
            Path.Direction.CW
        )
        canvas.drawPath(framePath, framePaint)

        if (frameWidthPx > 0f) {
            val halfFrame = frameWidthPx / 2f
            val strokeLeft = left + halfFrame
            val strokeTop = top + halfFrame
            val strokeRight = right - halfFrame
            val strokeBottom = bottom - halfFrame
            val strokeRadius = (cornerRadiusPx - halfFrame).coerceAtLeast(0f)

            frameStrokePath.reset()
            frameStrokePath.addRoundRect(
                RectF(strokeLeft, strokeTop, strokeRight, strokeBottom),
                strokeRadius,
                strokeRadius,
                Path.Direction.CW
            )

            val (containerShadow, containerHighlight) = computeBevelColors(containerBgColor)
            val holeTopRightColor = containerShadow
            val holeBottomLeftColor = if (isPressed) containerHighlight else containerShadow
            val holeBaseBevelColor = if (isPressed) containerBgColor else containerShadow

            CardStyleHelper.drawBevelCardPath(
                canvas = canvas,
                path = frameStrokePath,
                strokePaint = strokePaint,
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                strokeWidthPx = frameWidthPx,
                cornerRadiusPx = cornerRadiusPx,
                topRightColor = holeTopRightColor,
                bottomLeftColor = holeBottomLeftColor,
                baseBevelColor = holeBaseBevelColor,
                tabHeightPx = 0f
            )
        }

        // 2. Innerer Schalter
        val effectiveInset = if (isPressed) frameWidthPx else (frameWidthPx - releasedOverhangPx).coerceAtLeast(0f)
        val switchLeft = left + effectiveInset
        val switchTop = top + effectiveInset
        val switchRight = right - effectiveInset
        val switchBottom = bottom - effectiveInset
        val innerRadius = (cornerRadiusPx - effectiveInset).coerceAtLeast(0f)

        val pressedFillColor = if (isPressed) {
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(fillColor, hsl)
            hsl[2] = (hsl[2] - 0.06f).coerceIn(0f, 1f)
            ColorUtils.HSLToColor(hsl)
        } else {
            fillColor
        }

        switchFillPaint.color = pressedFillColor
        switchFillPath.reset()
        switchFillPath.addRoundRect(
            RectF(switchLeft, switchTop, switchRight, switchBottom),
            innerRadius,
            innerRadius,
            Path.Direction.CW
        )
        canvas.drawPath(switchFillPath, switchFillPaint)

        // 3. Licht-/Schattenkante am inneren Schalter
        if (bevelWidthPx > 0f) {
            val halfBevel = bevelWidthPx / 2f
            val strokeLeft = switchLeft + halfBevel
            val strokeTop = switchTop + halfBevel
            val strokeRight = switchRight - halfBevel
            val strokeBottom = switchBottom - halfBevel
            val strokeRadius = (innerRadius - halfBevel).coerceAtLeast(0f)

            switchBevelPath.reset()
            switchBevelPath.addRoundRect(
                RectF(strokeLeft, strokeTop, strokeRight, strokeBottom),
                strokeRadius,
                strokeRadius,
                Path.Direction.CW
            )

            val (shadowColor, highlightColor) = computeBevelColors(pressedFillColor)
            val topRightColor = if (isPressed) shadowColor else highlightColor
            val bottomLeftColor = shadowColor
            val baseBevelColor = pressedFillColor

            CardStyleHelper.drawBevelCardPath(
                canvas = canvas,
                path = switchBevelPath,
                strokePaint = strokePaint,
                left = switchLeft,
                top = switchTop,
                right = switchRight,
                bottom = switchBottom,
                strokeWidthPx = bevelWidthPx,
                cornerRadiusPx = innerRadius,
                topRightColor = topRightColor,
                bottomLeftColor = bottomLeftColor,
                baseBevelColor = baseBevelColor,
                tabHeightPx = 0f
            )
        }
    }

    override fun setAlpha(alpha: Int) {
        framePaint.alpha = alpha
        switchFillPaint.alpha = alpha
        strokePaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        framePaint.colorFilter = colorFilter
        switchFillPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
    }

    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

private fun computeBevelColors(baseFillColor: Int): Pair<Int, Int> {
    // Farbe in HSL-Werte zerlegen: hsl[0] = Farbton (0..360), hsl[1] = Sättigung (0..1), hsl[2] = Helligkeit (0..1)
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(baseFillColor, hsl)

    // Schatten (unten/links): Helligkeit um 4,5 % reduzieren (Untergrenze 3 %, damit dunkle Karten nicht tiefschwarz werden)
    val shadowHsl = hsl.copyOf().apply {
        this[2] = (this[2] - 0.045f).coerceIn(0.03f, 1f)
    }
    val shadowColor = ColorUtils.HSLToColor(shadowHsl)

    // Lichtschein (oben/rechts): Helligkeit um 14 % erhöhen (Obergrenze 96 %, damit helle Flächen nicht komplett weiß werden)
    val highlightHsl = hsl.copyOf().apply {
        this[2] = (this[2] + 0.14f).coerceIn(0f, 0.96f)
    }
    val highlightColor = ColorUtils.HSLToColor(highlightHsl)

    return shadowColor to highlightColor
}

private class BevelCardDrawable(
    var fillColor: Int,
    var strokeWidthPx: Float,
    var cornerRadiusPx: Float,
    var isInset: Boolean = false,
    var baseBevelColor: Int = fillColor,
    var tabWidthPx: Float = 0f,
    var tabHeightPx: Float = 0f,
    var curveSpreadPx: Float = 0f
) : Drawable() {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return

        fillPaint.color = fillColor

        val halfStroke = strokeWidthPx / 2f
        val left = bounds.left.toFloat() + halfStroke
        val top = bounds.top.toFloat() + halfStroke
        val right = bounds.right.toFloat() - halfStroke
        val bottom = bounds.bottom.toFloat() - halfStroke

        val width = right - left
        val height = bottom - top

        val actualTabHeight = if (tabHeightPx > 0f && tabWidthPx > 0f) {
            (tabHeightPx * 0.55f).coerceIn(0f, height * 0.35f)
        } else {
            0f
        }
        val maxTabWidth = (width - 2f * cornerRadiusPx - 2f * curveSpreadPx).coerceAtLeast(0f)
        val actualTabWidth = if (actualTabHeight > 0f) {
            tabWidthPx.coerceIn(0f, maxTabWidth)
        } else {
            0f
        }
        val tabLeft = left + (width - actualTabWidth) / 2f
        val tabRight = tabLeft + actualTabWidth

        val bodyTop = top + actualTabHeight
        val bodyHeight = (bottom - bodyTop).coerceAtLeast(0f)
        val cr = cornerRadiusPx.coerceAtMost(bodyHeight / 2f).coerceAtMost(width / 2f).coerceAtLeast(0f)
        val spread = if (actualTabHeight > 0f) {
            curveSpreadPx.coerceAtMost((tabLeft - left - cr).coerceAtLeast(0f))
        } else {
            0f
        }
        val tabTopR = if (actualTabHeight > 0f) {
            (actualTabHeight * 0.42f).coerceAtMost(actualTabWidth / 2f).coerceAtLeast(0f)
        } else {
            0f
        }

        path.reset()
        // Start oben links an der Hauptkachel (nach der oberen linken Rundung)
        path.moveTo(left + cr, bodyTop)
        // Waagerecht bis zum Beginn der linken S-Kurve
        path.lineTo(tabLeft - spread, bodyTop)
        // Weiche S-Kurve nach oben zur Tab-Oberkante
        path.cubicTo(
            tabLeft - spread * 0.35f, bodyTop,
            tabLeft - spread * 0.35f, top,
            tabLeft + tabTopR, top
        )
        // Waagerechte Tab-Oberkante
        path.lineTo(tabRight - tabTopR, top)
        // Weiche S-Kurve nach unten zur Hauptkachel-Oberkante
        path.cubicTo(
            tabRight + spread * 0.35f, top,
            tabRight + spread * 0.35f, bodyTop,
            tabRight + spread, bodyTop
        )
        // Weiter nach rechts oben
        path.lineTo(right - cr, bodyTop)
        path.arcTo(right - 2f * cr, bodyTop, right, bodyTop + 2f * cr, 270f, 90f, false)
        // Rechte Seite & unten rechts
        path.lineTo(right, bottom - cr)
        path.arcTo(right - 2f * cr, bottom - 2f * cr, right, bottom, 0f, 90f, false)
        // Unten & unten links
        path.lineTo(left + cr, bottom)
        path.arcTo(left, bottom - 2f * cr, left + 2f * cr, bottom, 90f, 90f, false)
        // Linke Seite & oben links
        path.lineTo(left, bodyTop + cr)
        path.arcTo(left, bodyTop, left + 2f * cr, bodyTop + 2f * cr, 180f, 90f, false)
        path.close()

        canvas.drawPath(path, fillPaint)

        if (strokeWidthPx > 0f) {
            val (rawShadowColor, rawHighlightColor) = computeBevelColors(baseBevelColor)
            val topRightColor = if (isInset) rawShadowColor else rawHighlightColor
            val bottomLeftColor = if (isInset) rawHighlightColor else rawShadowColor

            CardStyleHelper.drawBevelCardPath(
                canvas = canvas,
                path = path,
                strokePaint = strokePaint,
                left = bounds.left.toFloat(),
                top = bounds.top.toFloat(),
                right = bounds.right.toFloat(),
                bottom = bounds.bottom.toFloat(),
                strokeWidthPx = strokeWidthPx,
                cornerRadiusPx = cr,
                topRightColor = topRightColor,
                bottomLeftColor = bottomLeftColor,
                baseBevelColor = baseBevelColor,
                tabHeightPx = actualTabHeight
            )
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
    }

    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
