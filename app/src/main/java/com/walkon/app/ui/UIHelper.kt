package com.walkon.app.ui

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ImageSpan
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.snackbar.Snackbar
import com.walkon.app.R
import com.walkon.app.data.db.CareerWithProfile
import com.walkon.app.data.db.PLACEHOLDER_OPEN_DRAW_ID
import com.walkon.app.data.db.Player
import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.SkillLevel
import com.walkon.app.domain.model.Country
import com.walkon.app.ui.enums.RoundStatus
import com.walkon.app.ui.model.MatchTickerUi
import com.walkon.app.ui.model.MatchUiModel
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.ui.tournament.SimulationOverlayState
import java.io.File
import java.io.IOException

/**
 * Returns the corresponding color resource ID for a [SkillLevel].
 */
fun SkillLevel.toColorResId(): Int {
    return when (this) {
        SkillLevel.LEVEL_1 -> R.color.skill_level_1
        SkillLevel.LEVEL_2 -> R.color.skill_level_2
        SkillLevel.LEVEL_3 -> R.color.skill_level_3
        SkillLevel.LEVEL_4 -> R.color.skill_level_4
        SkillLevel.LEVEL_5 -> R.color.skill_level_5
        SkillLevel.LEVEL_6 -> R.color.skill_level_6
        SkillLevel.LEVEL_7 -> R.color.skill_level_7
        SkillLevel.LEVEL_8 -> R.color.skill_level_8
        SkillLevel.LEVEL_9 -> R.color.skill_level_9
        SkillLevel.LEVEL_10 -> R.color.skill_level_10
    }
}

object UIHelper {

    /**
     * Lädt und schneidet das Spielerporträt oben bündig zu.
     */
    fun loadPlayerPortrait(
        context: Context,
        playerName: String,
        imageView: ImageView,
        customAvatarPath: String? = null
    ) {
        val bitmap = if (!customAvatarPath.isNullOrBlank() && File(customAvatarPath).exists()) {
            BitmapFactory.decodeFile(customAvatarPath)
        } else {
            val slug = playerName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "anonymous" }
            try {
                if (slug == "anonymous") {
                    context.assets.open("players/anonymous.webp").use { inputStream ->
                        BitmapFactory.decodeStream(inputStream)
                    }
                } else {
                    try {
                        context.assets.open("players/$slug.webp").use { inputStream ->
                            BitmapFactory.decodeStream(inputStream)
                        }
                    } catch (_: IOException) {
                        context.assets.open("players/anonymous.webp").use { inputStream ->
                            BitmapFactory.decodeStream(inputStream)
                        }
                    }
                }
            } catch (_: IOException) {
                null
            }
        }
        imageView.setImageBitmap(bitmap)
        if (bitmap != null) {
            imageView.post {
                if (imageView.width > 0 && imageView.height > 0) {
                    val scale = maxOf(imageView.width.toFloat() / bitmap.width.toFloat(), imageView.height.toFloat() / bitmap.height.toFloat())
                    val dx = (imageView.width.toFloat() - bitmap.width.toFloat() * scale) / 2f
                    imageView.imageMatrix = Matrix().apply { setScale(scale, scale); postTranslate(dx, 0f) }
                } else {
                    imageView.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                        override fun onLayoutChange(
                            v: View,
                            left: Int,
                            top: Int,
                            right: Int,
                            bottom: Int,
                            oldLeft: Int,
                            oldTop: Int,
                            oldRight: Int,
                            oldBottom: Int
                        ) {
                            imageView.removeOnLayoutChangeListener(this)
                            if (imageView.width > 0 && imageView.height > 0) {
                                val scale = maxOf(imageView.width.toFloat() / bitmap.width.toFloat(), imageView.height.toFloat() / bitmap.height.toFloat())
                                val dx = (imageView.width.toFloat() - bitmap.width.toFloat() * scale) / 2f
                                imageView.imageMatrix = Matrix().apply { setScale(scale, scale); postTranslate(dx, 0f) }
                            }
                        }
                    })
                }
            }
        }
    }

    /**
     * Zeigt eine Material-3-Snackbar mit anpassbaren Farben und automatischer Mehrzeiligkeit (max. 3 Zeilen) an.
     */
    fun showSnackbar(
        anchorView: View,
        message: String,
        isError: Boolean = false,
        duration: Int = Snackbar.LENGTH_SHORT,
    ) {
        val actualDuration = if ((isError || duration == Snackbar.LENGTH_INDEFINITE)) Snackbar.LENGTH_INDEFINITE else duration
        val snackbar = Snackbar.make(anchorView, message, actualDuration)
        val context = anchorView.context
        val bgColorRes = if (isError) R.color.match_card_user else R.color.dialog_bg
        val textColorRes = if (isError) R.color.text_accent else R.color.text_primary

        snackbar.setBackgroundTint(ContextCompat.getColor(context, bgColorRes))
        snackbar.setTextColor(ContextCompat.getColor(context, textColorRes))

        if (isError || duration == Snackbar.LENGTH_INDEFINITE) {
            snackbar.setAction(R.string.dialog_close) {
                snackbar.dismiss()
            }
            snackbar.setActionTextColor(ContextCompat.getColor(context, textColorRes))
        }

        val textView = snackbar.view.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)
        textView?.maxLines = if (isError) 15 else 3

        snackbar.show()
    }

    /**
     * Erstellt die Spieler-UI-Informationen für den Nutzer basierend auf der verknüpften Karriere und dem Profil.
     */
    fun createUserPlayerUiInfo(
        careerWithProfile: CareerWithProfile,
        seed: Int? = null
    ): PlayerUiInfo {
        return PlayerUiInfo(
            id = USER_ID,
            name = careerWithProfile.playerName,
            countryCode = careerWithProfile.countryCode,
            skill = SkillLevel.DEFAULT.value,
            seed = seed,
            avatarPath = careerWithProfile.avatarPath
        )
    }

    fun createCpuPlayerUiInfo(
        playerId: Long,
        player: Player?,
        seed: Int? = null
    ): PlayerUiInfo {
        val cpuPlayer = requireNotNull(player) { "CPU-Spieler mit ID $playerId nicht gefunden" }
        return PlayerUiInfo(
            id = cpuPlayer.id,
            name = cpuPlayer.name,
            countryCode = cpuPlayer.countryCode,
            skill = cpuPlayer.skill,
            seed = seed
        )
    }

    /**
     * Ermittelt die Spieler-UI-Informationen basierend auf der Spieler-ID (Nutzer oder CPU-Spieler).
     */
    fun resolvePlayerUiInfo(
        playerId: Long,
        player: Player?,
        careerWithProfile: CareerWithProfile,
        seed: Int? = null
    ): PlayerUiInfo {
        return if (playerId == USER_ID) {
            createUserPlayerUiInfo(careerWithProfile, seed)
        } else {
            createCpuPlayerUiInfo(playerId, player, seed)
        }
    }

    class VerticalCenteredImageSpan(
        drawable: Drawable
    ) : ImageSpan(drawable, ALIGN_BASELINE) {
        override fun draw(
            canvas: Canvas,
            text: CharSequence?,
            start: Int,
            end: Int,
            x: Float,
            top: Int,
            y: Int,
            bottom: Int,
            paint: Paint
        ) {
            val boundDrawable = drawable
            canvas.withSave {
                val transY = y + (paint.fontMetricsInt.ascent + paint.fontMetricsInt.descent - boundDrawable.bounds.bottom) / 2
                translate(x, transY.toFloat())
                boundDrawable.draw(this)
            }
        }
    }

    // baut Flagge und Text zusammen und setzt den text in die TextView, flagge immer links
    fun formatFlagAndText(
        textView: TextView,
        countryCode: String,
        text: String,
        isLeft: Boolean = true
    ) {
        val flagResId = if (Country.hasCustomFlag(countryCode)) R.drawable.ic_flag_nir else null
        // Sonderfall Nordirland
        if (flagResId != null) {
            val drawable = ContextCompat.getDrawable(textView.context, flagResId)
            if (drawable != null) {
                val spanBuilder = if (isLeft) {
                    SpannableStringBuilder("  $text")
                } else {
                    SpannableStringBuilder("$text ")
                }
                val heightPx = (textView.textSize * 1.17f).toInt()
                val widthPx = if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
                    (heightPx * drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight.toFloat()).toInt()
                } else {
                    (heightPx * 1.5f).toInt()
                }
                val sidePaddingPx = 2
                if (isLeft) {
                    drawable.setBounds(sidePaddingPx, 0, widthPx + sidePaddingPx, heightPx)
                } else {
                    drawable.setBounds(0, 0, widthPx, heightPx)
                }
                val imageSpan = VerticalCenteredImageSpan(drawable)
                if (isLeft) {
                    spanBuilder.setSpan(imageSpan, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                } else {
                    spanBuilder.setSpan(imageSpan, spanBuilder.length - 1, spanBuilder.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }

                textView.text = spanBuilder
                return
            }
        }
        textView.text = if (isLeft) {
            "${Country.getFlagEmoji(countryCode)} $text"
        } else {
            "$text ${Country.getFlagEmoji(countryCode)}"
        }
    }

    /**
     * Baut die UI-Daten des Live-Tickers eines simulierten Matches.
     */
    fun formatMatchTicker(
        match: TournamentMatch,
        allPlayers: Map<Long, Player>,
        careerWithProfile: CareerWithProfile
    ): MatchTickerUi {
        val p1Info = resolvePlayerUiInfo(match.player1Id, allPlayers[match.player1Id], careerWithProfile)
        val p2Info = resolvePlayerUiInfo(match.player2Id, allPlayers[match.player2Id], careerWithProfile)
        val p1Name = abbreviateName(p1Info.name)
        val p2Name = abbreviateName(p2Info.name)

        return MatchTickerUi(
            player1CountryCode = p1Info.countryCode ?: Country.DEFAULT_CODE,
            player1Name = p1Name,
            score1 = match.player1Score.toString(),
            score2 = match.player2Score.toString(),
            player2CountryCode = p2Info.countryCode ?: Country.DEFAULT_CODE,
            player2Name = p2Name
        )
    }

    // Vornamen kürzen und mit Punkt verbinden
    fun abbreviateName(name: String): String {
        val parts = name.trim().split("\\s+".toRegex())
        if (parts.size <= 1) return name
        val firstName = parts[0]
        val lastName = parts.subList(1, parts.size).joinToString(" ")
        return "${firstName.first()}.$lastName"
    }

    private val smartNameCache = android.util.LruCache<String, String>(256)

    // generiert eine Spielerzeile aus Name, Flagge und Setzlistenposition
    fun bindSmartPlayerName(
        textView: TextView,
        player: PlayerUiInfo,
        isLeft: Boolean = true,
    ) {
        val context = textView.context
        val name = player.name
        val countryCode = player.countryCode
        val seed = player.seed

        fun setFormattedText(playerText: String) {
            val textWithSeed = if (seed != null) {
                if (isLeft) context.getString(R.string.player_with_seed_right, playerText, seed)
                else context.getString(R.string.player_with_seed, seed, playerText)
            } else {
                playerText
            }
            if (!countryCode.isNullOrBlank()) {
                formatFlagAndText(textView, countryCode, textWithSeed, isLeft)
            } else {
                textView.text = textWithSeed
            }
        }

        setFormattedText(name)

        fun applySmartTruncation() {
            val width = textView.width - textView.paddingStart - textView.paddingEnd
            if (width <= 0) return
            val safetyBufferPx = 4f * context.resources.displayMetrics.density
            val effectiveWidth = (width - safetyBufferPx).coerceAtLeast(0f)
            val paint = textView.paint

            val cacheKey = "${name}|${countryCode}|${seed}|${isLeft}|${effectiveWidth.toInt()}|${paint.textSize.toInt()}"
            val cachedName = smartNameCache.get(cacheKey)
            if (cachedName != null) {
                setFormattedText(cachedName)
                return
            }

            val seedText = if (seed != null) {
                if (isLeft) " ($seed)" else "($seed) "
            } else ""
            val seedWidth = if (seed != null) paint.measureText(seedText) else 0f

            val flagExtraWidth = if (!countryCode.isNullOrBlank()) {
                // Sonderfall Nordirland
                val flagResId = if (Country.hasCustomFlag(countryCode)) R.drawable.ic_flag_nir else null
                if (flagResId != null) {
                    val heightPx = (textView.textSize * 1.17f).toInt()
                    val drawable = ContextCompat.getDrawable(context, flagResId)
                    val widthPx = if (drawable != null && drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
                        (heightPx * drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight.toFloat()).toInt()
                    } else {
                        (heightPx * 1.5f).toInt()
                    }
                    widthPx.toFloat() + paint.measureText("  ")
                } else {
                    val flagEmoji = Country.getFlagEmoji(countryCode)
                    paint.measureText(if (isLeft) "$flagEmoji " else " $flagEmoji")
                }
            } else 0f

            fun totalWidth(playerText: String): Float {
                val textWithSeed = if (seed != null) {
                    if (isLeft) context.getString(R.string.player_with_seed_right, playerText, seed)
                    else context.getString(R.string.player_with_seed, seed, playerText)
                } else {
                    playerText
                }
                return paint.measureText(textWithSeed) + flagExtraWidth
            }

            val finalPlayerText = when {
                // 1. Full name fits?
                totalWidth(name) <= effectiveWidth -> name
                else -> {
                    // 2. Abbreviated name fits?
                    val abbrName = abbreviateName(name)
                    if (totalWidth(abbrName) <= effectiveWidth) {
                        abbrName
                    } else {
                        // 3. Ellipsize abbreviated name part only so seed is never cut off
                        val availableForName = (effectiveWidth - seedWidth - flagExtraWidth).coerceAtLeast(0f)
                        TextUtils.ellipsize(abbrName, paint, availableForName, TextUtils.TruncateAt.END).toString()
                    }
                }
            }

            smartNameCache.put(cacheKey, finalPlayerText)
            setFormattedText(finalPlayerText)
        }

        val oldListener = textView.tag as? View.OnLayoutChangeListener
        if (oldListener != null) {
            textView.removeOnLayoutChangeListener(oldListener)
        }

        val layoutListener = View.OnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft || textView.width > 0) {
                applySmartTruncation()
            }
        }

        textView.addOnLayoutChangeListener(layoutListener)
        textView.tag = layoutListener

        if (textView.width > 0) {
            applySmartTruncation()
        }
    }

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
     * Wendet das einheitliche Styling für Selektions-Chips (Pillen) an.
     */
    fun styleSelectionChip(
        chip: Chip,
        isSelected: Boolean,
        status: RoundStatus? = null,
        @ColorRes selectedBgColorRes: Int? = null
    ) {
        val context = chip.context
        val bgRes = if (isSelected && selectedBgColorRes != null) {
            selectedBgColorRes
        } else {
            when (status) {
                RoundStatus.COMPLETED -> R.color.round_pill_completed
                RoundStatus.ACTIVE -> R.color.round_pill_active
                RoundStatus.PENDING, null -> R.color.round_pill_pending
            }
        }
        chip.chipBackgroundColor = ColorStateList.valueOf(ContextCompat.getColor(context, bgRes))

        if (isSelected) {
            chip.chipStrokeColor = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.chip_stroke_selected))
            chip.chipStrokeWidth = chip.resources.getDimension(R.dimen.chip_stroke_width_selected)
            chip.setTextColor(ContextCompat.getColor(context, R.color.white))
        } else {
            chip.chipStrokeColor = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.chip_stroke_default))
            chip.chipStrokeWidth = chip.resources.getDimension(R.dimen.chip_stroke_width_default)
            val textColorRes = if (status == RoundStatus.ACTIVE) R.color.white else R.color.text_secondary
            chip.setTextColor(ContextCompat.getColor(context, textColorRes))
        }
    }

    /**
     * Tag-Key, der markiert, dass ein vertikaler Edge-Fade bereits an einer View registriert wurde.
     * Verhindert doppelte Registrierung bei mehrfachen Traversierungen.
     */
    private val TAG_EDGE_FADE_ATTACHED = "tag_edge_fade_attached".hashCode()

    private fun getVerticalScrollOffset(view: View): Int {
        return when (view) {
            is RecyclerView -> view.computeVerticalScrollOffset()
            is NestedScrollView -> view.scrollY
            is ScrollView -> view.scrollY
            else -> 0
        }
    }

    private fun getVerticalScrollRange(view: View): Int {
        return when (view) {
            is RecyclerView -> view.computeVerticalScrollRange()
            is NestedScrollView -> {
                val child = view.getChildAt(0)
                child?.height ?: view.height
            }
            is ScrollView -> {
                val child = view.getChildAt(0)
                child?.height ?: view.height
            }
            else -> view.height
        }
    }

    private fun getVerticalScrollExtent(view: View): Int {
        return when (view) {
            is RecyclerView -> view.computeVerticalScrollExtent()
            is NestedScrollView -> view.height - view.paddingTop - view.paddingBottom
            is ScrollView -> view.height - view.paddingTop - view.paddingBottom
            else -> view.height
        }
    }

    /**
     * Hängt einen einheitlichen weichen vertikalen Edge-Fade (3-Stopp-LinearGradient) an eine
     * scrollbare View an – **immer** über `view.overlay`, auch für [RecyclerView].
     *
     * Gradient-Kurve (oben, Positionen 0 → 0.45 → 1.0):
     *   colorSolid → midColor (~35 % Deckkraft) → transparent
     * Unten spiegelbildlich.
     *
     * Dynamische Ein-/Ausblendung:
     * - Oben: proportional über die ersten `fadePx` Scroll-Offset.
     * - Unten: proportional über die letzten `fadePx` vor dem Scroll-Ende.
     *
     * Idempotent: Mehrfache Aufrufe für dieselbe View haben keine Auswirkung.
     */
    fun attachVerticalEdgeFade(scrollableView: View, @ColorRes fadeColorRes: Int = R.color.screen_bg) {
        // Idempotenz-Check
        if (scrollableView.getTag(TAG_EDGE_FADE_ATTACHED) == true) return
        scrollableView.setTag(TAG_EDGE_FADE_ATTACHED, true)

        // Natives Fading deaktivieren
        scrollableView.isVerticalFadingEdgeEnabled = false
        scrollableView.setWillNotDraw(false)

        val fadePaint = Paint(Paint.ANTI_ALIAS_FLAG)

        when (scrollableView) {
            is RecyclerView -> {
                scrollableView.addItemDecoration(object : RecyclerView.ItemDecoration() {
                    override fun onDrawOver(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
                        super.onDrawOver(c, parent, state)
                        drawVerticalEdgeFade(c, parent, fadePaint, fadeColorRes)
                    }
                })
            }
            is ScrollView, is NestedScrollView -> {
                /**
                 * Erstellt den Fade-Drawable, der über `scrollableView.overlay` gezeichnet wird.
                 * Bounds werden beim ersten Layout und bei jedem Layout-Change aktuell gehalten.
                 */
                val fadeDrawable = object : Drawable() {

                    override fun draw(canvas: Canvas) {
                        if (scrollableView.width <= 0 || scrollableView.height <= 0) return

                        // Bounds direkt vor dem Zeichnen explizit aktualisieren
                        setBounds(0, 0, scrollableView.width, scrollableView.height)
                        drawVerticalEdgeFade(canvas, scrollableView, fadePaint, fadeColorRes)
                    }

                    override fun setAlpha(alpha: Int) { /* nicht benötigt */ }
                    override fun setColorFilter(cf: ColorFilter?) { /* nicht benötigt */ }
                    @Deprecated("Deprecated in Java")
                    override fun getOpacity() = PixelFormat.TRANSLUCENT
                }

                // Vor dem Hinzufügen des Overlays explizit die Bounds auf (0, 0, width, height) setzen
                fadeDrawable.setBounds(0, 0, scrollableView.width, scrollableView.height)
                scrollableView.overlay.add(fadeDrawable)

                // Bounds bei jedem OnLayoutChangeListener aktualisieren und invalidieren
                scrollableView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    fadeDrawable.setBounds(0, 0, scrollableView.width, scrollableView.height)
                    fadeDrawable.invalidateSelf()
                    scrollableView.invalidate()
                }

                scrollableView.setOnScrollChangeListener { _, _, _, _, _ ->
                    fadeDrawable.invalidateSelf()
                    scrollableView.invalidate()
                }
            }
        }
    }

    private fun drawVerticalEdgeFade(canvas: Canvas, scrollableView: View, fadePaint: Paint, @ColorRes fadeColorRes: Int) {
        if (scrollableView.width <= 0 || scrollableView.height <= 0) return

        val fadePx = scrollableView.resources
            .getDimensionPixelSize(R.dimen.fading_edge_length).toFloat()
        val w = scrollableView.width.toFloat()
        val h = scrollableView.height.toFloat()

        val colorSolid = ContextCompat.getColor(scrollableView.context, fadeColorRes)
        val midColor   = ColorUtils.setAlphaComponent(colorSolid, 150)   // ~35 % Deckkraft
        val colorTransp = ColorUtils.setAlphaComponent(colorSolid, 0)

        val translateY = if (scrollableView is ScrollView || scrollableView is NestedScrollView) scrollableView.scrollY.toFloat() else 0f

        canvas.withTranslation(y = translateY) {
            // ── Oberer Verlauf ──────────────────────────────────────────────────────────
            if (scrollableView.canScrollVertically(-1)) {
                val scrollOffset = getVerticalScrollOffset(scrollableView).toFloat()
                val alphaFraction = (scrollOffset / fadePx).coerceIn(0f, 1f)

                fadePaint.shader = LinearGradient(
                    0f, 0f, 0f, fadePx,
                    intArrayOf(colorSolid, midColor, colorTransp),
                    floatArrayOf(0f, 0.35f, 1f),
                    Shader.TileMode.CLAMP
                )
                fadePaint.alpha = (255 * alphaFraction).toInt()
                canvas.drawRect(0f, 0f, w, fadePx, fadePaint)
            }

            // ── Unterer Verlauf ─────────────────────────────────────────────────────────
            if (scrollableView.canScrollVertically(1)) {
                val scrollRange  = getVerticalScrollRange(scrollableView).toFloat()
                val scrollExtent = getVerticalScrollExtent(scrollableView).toFloat()
                val scrollOffset = getVerticalScrollOffset(scrollableView).toFloat()
                val remaining = (scrollRange - scrollExtent - scrollOffset).coerceAtLeast(0f)
                val alphaFraction = (remaining / fadePx).coerceIn(0f, 1f)

                fadePaint.shader = LinearGradient(
                    0f, h - fadePx, 0f, h,
                    intArrayOf(colorTransp, midColor, colorSolid),
                    floatArrayOf(0f, 0.35f, 1f),
                    Shader.TileMode.CLAMP
                )
                fadePaint.alpha = (255 * alphaFraction).toInt()
                canvas.drawRect(0f, h - fadePx, w, h, fadePaint)
            }
        }

        // Alpha zurücksetzen, damit nachfolgende draw-Aufrufe nicht beeinflusst werden
        fadePaint.alpha = 255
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
            ?: (fillColor == ContextCompat.getColor(card.context, R.color.dialog_card_bg))

        val baseBevelColor = baseBevelColorOverride
            ?: bevelDrawable?.baseBevelColor
            ?: if (isInset) ContextCompat.getColor(card.context, R.color.dialog_bg) else fillColor

        card.strokeWidth = 0
        card.cardElevation = 0f
        card.setCardBackgroundColor(Color.TRANSPARENT)

        if (bevelDrawable != null) {
            bevelDrawable.fillColor = fillColor
            bevelDrawable.strokeWidthPx = strokeWidthPx
            bevelDrawable.cornerRadiusPx = cornerRadiusPx
            bevelDrawable.isInset = isInset
            bevelDrawable.baseBevelColor = baseBevelColor
            card.invalidate()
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

    /**
     * Durchläuft [rootView] rekursiv und wendet [attachVerticalEdgeFade] automatisch
     * auf alle vertikalen [RecyclerView]s, [ScrollView]s und [NestedScrollView]s an.
     */
    fun applyVerticalEdgeFadeToHierarchy(
        rootView: View,
        @ColorRes fadeColorRes: Int = R.color.screen_bg
    ) {
        when (rootView) {
            is RecyclerView -> {
                // Nur vertikale RecyclerViews erfassen
                val lm = rootView.layoutManager
                val isVertical = lm == null ||
                    (lm is androidx.recyclerview.widget.LinearLayoutManager && lm.orientation == androidx.recyclerview.widget.LinearLayoutManager.VERTICAL) ||
                    lm is androidx.recyclerview.widget.GridLayoutManager
                if (isVertical) attachVerticalEdgeFade(rootView, fadeColorRes)
            }
            is ScrollView, is NestedScrollView -> attachVerticalEdgeFade(rootView, fadeColorRes)
            is ViewGroup -> {
                for (i in 0 until rootView.childCount) {
                    applyVerticalEdgeFadeToHierarchy(rootView.getChildAt(i), fadeColorRes)
                }
            }
        }
    }

    /**
     * Scrollt eine View innerhalb eines HorizontalScrollView mittig in den sichtbaren Bereich.
     */
    /**
     * Zentrale Bindung fuer das inkludierte Lade-Overlay aus `include_loading_overlay.xml`.
     */
    fun bindLoadingOverlay(
        overlayView: View,
        isVisible: Boolean,
        message: String? = null,
        tickerData: MatchTickerUi? = null
    ) {
        overlayView.visibility = if (isVisible) View.VISIBLE else View.GONE

        if (message != null) {
            overlayView.findViewById<TextView>(R.id.tvOverlayMessage)?.text = message
        }

        val layoutTicker = overlayView.findViewById<View>(R.id.layoutOverlayTicker)
        if (tickerData != null) {
            val tvPlayer1 = overlayView.findViewById<TextView>(R.id.tvOverlayTickerPlayer1)
            val tvScore1 = overlayView.findViewById<TextView>(R.id.tvOverlayTickerScore1)
            val tvScore2 = overlayView.findViewById<TextView>(R.id.tvOverlayTickerScore2)
            val tvPlayer2 = overlayView.findViewById<TextView>(R.id.tvOverlayTickerPlayer2)

            if (tvPlayer1 != null && tvScore1 != null && tvScore2 != null && tvPlayer2 != null) {
                formatFlagAndText(tvPlayer1, tickerData.player1CountryCode, tickerData.player1Name, isLeft = true)
                tvScore1.text = tickerData.score1
                tvScore2.text = tickerData.score2
                formatFlagAndText(tvPlayer2, tickerData.player2CountryCode, tickerData.player2Name, isLeft = false)
            }
            layoutTicker?.visibility = View.VISIBLE
        } else {
            layoutTicker?.visibility = View.GONE
        }

        val pulseIcon = overlayView.findViewById<View>(R.id.ivOverlayPulseIcon) ?: return
        if (isVisible) {
            if (pulseIcon.tag !is AnimatorSet) {
                val scaleXAnimator = ObjectAnimator.ofFloat(pulseIcon, View.SCALE_X, 0.92f, 1.08f).apply {
                    duration = 650L
                    repeatMode = ValueAnimator.REVERSE
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = AccelerateDecelerateInterpolator()
                }
                val scaleYAnimator = ObjectAnimator.ofFloat(pulseIcon, View.SCALE_Y, 0.92f, 1.08f).apply {
                    duration = 650L
                    repeatMode = ValueAnimator.REVERSE
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = AccelerateDecelerateInterpolator()
                }
                val pulseAnimator = AnimatorSet().apply {
                    playTogether(scaleXAnimator, scaleYAnimator)
                }
                pulseIcon.tag = pulseAnimator
                pulseAnimator.start()
            }
        } else {
            (pulseIcon.tag as? AnimatorSet)?.cancel()
            pulseIcon.tag = null
            pulseIcon.scaleX = 1.0f
            pulseIcon.scaleY = 1.0f
        }
    }

    /**
     * Zentrale Bindung des Simulierungs-Overlays: leitet Sichtbarkeit, Nachricht und
     * Live-Ticker aus dem [SimulationOverlayState] ab und delegiert an [bindLoadingOverlay].
     */
    fun bindSimulationOverlay(
        overlayView: View,
        overlayState: SimulationOverlayState?
    ) {
        if (overlayState == null) {
            bindLoadingOverlay(overlayView, isVisible = false)
            return
        }
        val context = overlayView.context
        if (overlayState.isDebugFastSim) {
            val message = if (overlayState.tournamentName.isNotBlank()) {
                context.getString(
                    R.string.simulating_season_progress_format,
                    overlayState.current,
                    overlayState.total,
                    overlayState.tournamentName
                )
            } else {
                context.getString(R.string.simulating_tournament)
            }
            bindLoadingOverlay(overlayView, isVisible = true, message = message)
        } else {
            bindLoadingOverlay(
                overlayView,
                isVisible = true,
                message = context.getString(R.string.simulating_cpu_matches),
                tickerData = overlayState.latestMatchTicker
            )
        }
    }

    fun centerViewInHorizontalScroll(scrollView: HorizontalScrollView, targetView: View) {
        targetView.post {
            val scrollX = targetView.left - (scrollView.width - targetView.width) / 2
            scrollView.smoothScrollTo(scrollX.coerceAtLeast(0), 0)
        }
    }

    /**
     * Richtet ein AutoCompleteTextView so ein, dass sowohl bei Klick als auch bei Fokus-Erhalt das Dropdown-Menü angezeigt wird.
     */
    fun setupDropdownAutoComplete(autoCompleteTextView: AutoCompleteTextView) {
        val imm = autoCompleteTextView.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        autoCompleteTextView.setOnClickListener {
            imm?.hideSoftInputFromWindow(autoCompleteTextView.windowToken, 0)
            autoCompleteTextView.showDropDown()
        }
        autoCompleteTextView.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                imm?.hideSoftInputFromWindow(autoCompleteTextView.windowToken, 0)
                autoCompleteTextView.showDropDown()
            }
        }
    }

    /**
     * Erstellt einen ArrayAdapter für Dialog-Auswahloptionen mit dem skalierten Custom-Layout item_dialog_option.xml.
     */
    fun createDialogOptionsAdapter(context: Context, items: Array<String>): ArrayAdapter<CharSequence> {
        return ArrayAdapter(context, R.layout.item_dialog_option, android.R.id.text1, items as Array<CharSequence>)
    }

    fun createDialogOptionsAdapter(context: Context, items: List<String>): ArrayAdapter<CharSequence> {
        return ArrayAdapter(context, R.layout.item_dialog_option, android.R.id.text1, items)
    }
}

private fun computeBevelColors(baseFillColor: Int): Pair<Int, Int> {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(baseFillColor, hsl)
    val shadowHsl = hsl.copyOf().apply { this[2] = (this[2] - 0.08f).coerceIn(0.02f, 1f) }
    val shadowColor = ColorUtils.HSLToColor(shadowHsl)
    val highlightHsl = hsl.copyOf().apply { this[2] = (this[2] + 0.14f).coerceIn(0f, 0.96f) }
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

