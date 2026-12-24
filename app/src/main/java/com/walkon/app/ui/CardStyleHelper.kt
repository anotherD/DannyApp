package com.walkon.app.ui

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
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withSave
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

            val existingDrawable = card.background as? MatchTabCardDrawable
            val drawable = if (existingDrawable != null) {
                existingDrawable.fillColor = cardBg
                existingDrawable.strokeWidthPx = badgeStrokeWidth.toFloat()
                existingDrawable.cornerRadiusPx = cornerRadiusPx
                existingDrawable.tabWidthPx = tabWidthPx
                existingDrawable.tabHeightPx = tabHeightPx
                existingDrawable.curveSpreadPx = curveSpreadPx
                existingDrawable
            } else {
                MatchTabCardDrawable(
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
     * Ausgenommen sind Karten mit [MatchTabCardDrawable].
     */
    fun applyBevelCardBorder(
        card: MaterialCardView,
        fillColorOverride: Int? = null,
        strokeWidthPxOverride: Int? = null,
        isInsetOverride: Boolean? = null,
        baseBevelColorOverride: Int? = null
    ) {
        if (card.background is MatchTabCardDrawable) return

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
     * Durchläuft [rootView] rekursiv und wendet [applyBevelCardBorder] auf alle
     * [MaterialCardView]-Instanzen an.
     */
    fun applyBevelCardBordersToHierarchy(rootView: View) {
        when (rootView) {
            is MaterialCardView -> applyBevelCardBorder(rootView)
            is ViewGroup -> {
                for (i in 0 until rootView.childCount) {
                    applyBevelCardBordersToHierarchy(rootView.getChildAt(i))
                }
            }
        }
    }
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

private class MatchTabCardDrawable(
    var fillColor: Int,
    var strokeWidthPx: Float,
    var cornerRadiusPx: Float,
    var tabWidthPx: Float,
    var tabHeightPx: Float,
    var curveSpreadPx: Float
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
        strokePaint.strokeWidth = strokeWidthPx

        val halfStroke = strokeWidthPx / 2f
        val left = bounds.left.toFloat() + halfStroke
        val top = bounds.top.toFloat() + halfStroke
        val right = bounds.right.toFloat() - halfStroke
        val bottom = bounds.bottom.toFloat() - halfStroke

        val width = right - left
        val height = bottom - top

        val actualTabHeight = (tabHeightPx * 0.55f).coerceIn(0f, height * 0.35f)
        val maxTabWidth = (width - 2f * cornerRadiusPx - 2f * curveSpreadPx).coerceAtLeast(0f)
        val actualTabWidth = tabWidthPx.coerceIn(0f, maxTabWidth)
        val tabLeft = left + (width - actualTabWidth) / 2f
        val tabRight = tabLeft + actualTabWidth

        val bodyTop = top + actualTabHeight
        val bodyHeight = (bottom - bodyTop).coerceAtLeast(0f)
        val cr = cornerRadiusPx.coerceAtMost(bodyHeight / 2f).coerceAtMost(width / 2f).coerceAtLeast(0f)
        val spread = curveSpreadPx.coerceAtMost((tabLeft - left - cr).coerceAtLeast(0f))
        val tabTopR = (actualTabHeight * 0.42f).coerceAtMost(actualTabWidth / 2f).coerceAtLeast(0f)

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
            val (shadowColor, highlightColor) = computeBevelColors(fillColor)
            strokePaint.shader = LinearGradient(
                0f, 0f, 0f, bounds.height().toFloat(),
                intArrayOf(highlightColor, fillColor, shadowColor),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(path, strokePaint)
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

private class BevelCardDrawable(
    var fillColor: Int,
    var strokeWidthPx: Float,
    var cornerRadiusPx: Float,
    var isInset: Boolean = false,
    var baseBevelColor: Int = fillColor
) : Drawable() {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val rectF = RectF()

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return

        val halfStroke = strokeWidthPx / 2f
        rectF.set(
            bounds.left + halfStroke,
            bounds.top + halfStroke,
            bounds.right - halfStroke,
            bounds.bottom - halfStroke
        )

        val (rawShadowColor, rawHighlightColor) = computeBevelColors(baseBevelColor)
        val topRightColor = if (isInset) rawShadowColor else rawHighlightColor
        val bottomLeftColor = if (isInset) rawHighlightColor else rawShadowColor

        fillPaint.color = fillColor
        canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, fillPaint)

        if (strokeWidthPx > 0f) {
            strokePaint.strokeWidth = strokeWidthPx
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            val cornerZone = cornerRadiusPx.coerceAtLeast(strokeWidthPx)

            // 1. Obere Rahmenlinie + Ecke oben-rechts (topRightColor)
            strokePaint.shader = null
            strokePaint.color = topRightColor
            canvas.withSave {
                canvas.clipRect(RectF(0f, 0f, w, strokeWidthPx))
                canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, strokePaint)
            }
            canvas.withSave {
                canvas.clipRect(RectF(cornerZone, strokeWidthPx, w, cornerZone))
                canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, strokePaint)
            }

            // 2. Rechte Rahmenlinie (topRightColor)
            canvas.withSave {
                canvas.clipRect(RectF(w - strokeWidthPx, cornerZone, w, h))
                canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, strokePaint)
            }

            // 3. Linke & Untere Rahmenlinie + Ecke unten-links (bottomLeftColor)
            strokePaint.shader = null
            strokePaint.color = bottomLeftColor
            canvas.withSave {
                canvas.clipRect(RectF(0f, cornerZone, cornerZone, h))
                canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, strokePaint)
            }
            canvas.withSave {
                canvas.clipRect(RectF(cornerZone, h - cornerZone, w - cornerZone, h))
                canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, strokePaint)
            }

            // 4. Farbverlauf oben-links (unterhalb von y = strokeWidthPx)
            strokePaint.shader = LinearGradient(
                0f, strokeWidthPx,
                0f, cornerZone.coerceAtLeast(strokeWidthPx + 1f),
                intArrayOf(topRightColor, baseBevelColor, bottomLeftColor),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.withSave {
                canvas.clipRect(RectF(0f, strokeWidthPx, cornerZone, cornerZone))
                canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, strokePaint)
            }

            // 5. Farbverlauf unten-rechts (links von x = w - strokeWidthPx)
            strokePaint.shader = LinearGradient(
                w - cornerZone, 0f,
                (w - strokeWidthPx).coerceAtLeast(w - cornerZone + 1f), 0f,
                intArrayOf(bottomLeftColor, baseBevelColor, topRightColor),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.withSave {
                canvas.clipRect(RectF(w - cornerZone, h - cornerZone, w - strokeWidthPx, h))
                canvas.drawRoundRect(rectF, cornerRadiusPx, cornerRadiusPx, strokePaint)
            }

            strokePaint.shader = null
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
