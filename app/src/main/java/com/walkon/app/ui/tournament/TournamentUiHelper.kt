package com.walkon.app.ui.tournament

import android.content.Context
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DimenRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.walkon.app.R
import com.walkon.app.appContainer
import com.walkon.app.data.db.Tournament
import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.domain.model.TournamentAdvanceAction
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.enums.TournamentStatus
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.ui.model.TournamentUiModel
import kotlinx.coroutines.launch

object TournamentUiHelper {

    @StringRes
    fun getAdvanceActionLabelResId(action: TournamentAdvanceAction): Int {
        return when (action) {
            TournamentAdvanceAction.START_TOURNAMENT -> R.string.tournament_start
            TournamentAdvanceAction.START_USER_MATCH -> R.string.btn_start_user_match
            TournamentAdvanceAction.RESUME_USER_MATCH -> R.string.btn_resume_user_match
            TournamentAdvanceAction.SIMULATE_CPU -> R.string.btn_simulate_cpu
            TournamentAdvanceAction.ADVANCE_ROUND -> R.string.btn_advance_round
            TournamentAdvanceAction.FINISH_TOURNAMENT -> R.string.btn_finish_tournament
        }
    }

    /**
     * Wandelt die Runden-Kennung [roundKey] in ein kurzes Präfix um.
     *
     * @param roundKey Die Runden-Kennung aus [TournamentRound].
     * @return Das entsprechende Runden-Präfix.
     */
    fun getRoundPrefix(roundKey: String): String {
        val qualNumber = TournamentRound.parseQualifierRoundNumber(roundKey)
        if (qualNumber != null) return "R$qualNumber"
        return when (roundKey) {
            TournamentRound.QUAL_R1.name, TournamentRound.R1_160.name -> "R1"
            TournamentRound.QUAL_R2.name, TournamentRound.R2_128.name -> "R2"
            TournamentRound.QUAL_R3.name, TournamentRound.R3_96.name -> "R3"
            TournamentRound.QUAL_FINAL.name -> "FIN"
            TournamentRound.L128.name -> "L128"
            TournamentRound.L64.name -> "L64"
            TournamentRound.L48.name -> "L48"
            TournamentRound.L32.name -> "L32"
            TournamentRound.L16.name -> "L16"
            TournamentRound.QF.name -> "QF"
            TournamentRound.SF.name -> "SF"
            TournamentRound.F.name -> "F"
            TournamentRound.GROUP.name -> "GRP"
            else -> roundKey
        }
    }

    /**
     * Formatiert den Badge-Text für ein Turnier-Match mit Runden-Präfix und Match-Nummer.
     *
     * @param context Der Context für String-Ressourcen.
     * @param match Das [TournamentMatch], dessen Badge-Text formatiert werden soll.
     * @return Der formatierte Badge-Text.
     */
    fun formatMatchBadgeText(context: Context, match: TournamentMatch): String {
        val prefix = getRoundPrefix(match.round)
        val number = match.matchIndex + 1
        return if (!match.groupName.isNullOrBlank()) {
            context.getString(R.string.tournament_match_group_index_format, match.groupName, prefix, number)
        } else {
            context.getString(R.string.tournament_match_index_format, prefix, number)
        }
    }

    fun getDisplayRoundName(roundKey: String, context: Context): String {
        return TournamentRound.fromKey(roundKey)?.displayNameResId?.let { context.getString(it) }
            ?: TournamentRound.parseQualifierRoundNumber(roundKey)?.let { context.getString(R.string.round_qualifier_numbered, it) }
            ?: roundKey
    }

    fun getTournamentCity(hostCity: String): String {
        return hostCity
    }

    data class TypeBadgeInfo(val text: String, val colorResId: Int)

    fun getTournamentTypeBadgeInfo(context: Context, tournament: Tournament): TypeBadgeInfo {
        val event = TournamentEvent.valueOf(tournament.type)
        val isMajor = event.isMajor
        val isQualifier = event.isQualifier
        val isEtQualifier = event == TournamentEvent.QUALIFIER_ET
        val isMajorQualifier = isQualifier && !isEtQualifier
        val isEuropeanTour = event == TournamentEvent.EUROPEAN_TOUR

        val baseText = when {
            isMajor -> context.getString(R.string.tournament_type_major)
            isMajorQualifier -> context.getString(R.string.tournament_type_major_qualifier)
            isEtQualifier -> context.getString(R.string.tournament_type_et_qualifier)
            isEuropeanTour -> context.getString(R.string.tournament_type_european_tour)
            else -> context.getString(R.string.tournament_type_players_championship)
        }

        val text = if (event == TournamentEvent.PLAYERS_CHAMPIONSHIP || event == TournamentEvent.EUROPEAN_TOUR || event == TournamentEvent.QUALIFIER_ET) {
            val seriesNumber = tournament.slotKey.substringAfterLast('_').toIntOrNull()
            if (seriesNumber != null) {
                context.getString(R.string.tournament_type_numbered_format, baseText, seriesNumber)
            } else {
                baseText
            }
        } else {
            baseText
        }

        val colorRes = when {
            isMajor -> R.color.badge_major
            isMajorQualifier -> R.color.badge_major_qualifier
            isEtQualifier -> R.color.badge_et_qualifier
            isEuropeanTour -> R.color.badge_european_tour
            else -> R.color.badge_players_championship
        }

        return TypeBadgeInfo(text, colorRes)
    }

    data class StatusBadgeInfo(val text: String, val colorResId: Int)

    fun getStatusBadgeInfo(context: Context, model: TournamentUiModel): StatusBadgeInfo {
        val event = TournamentEvent.valueOf(model.tournament.type)
        val isMultiWinnerQualifier = event.isQualifier
        val text = when (model.status) {
            TournamentStatus.COMPLETED -> {
                if (!isMultiWinnerQualifier && model.winnerName != null) {
                    context.getString(R.string.tournament_status_winner_format, UIHelper.abbreviateName(model.winnerName))
                } else {
                    context.getString(R.string.tournament_status_completed)
                }
            }
            TournamentStatus.ACTIVE -> {
                if (!model.activeRoundName.isNullOrBlank()) {
                    model.activeRoundName
                } else {
                    context.getString(R.string.tournament_status_active)
                }
            }
            TournamentStatus.PLANNED -> context.getString(R.string.tournament_status_planned)
        }

        val colorRes = when (model.status) {
            TournamentStatus.COMPLETED -> R.color.tournament_badge_completed
            TournamentStatus.ACTIVE -> R.color.tournament_badge_active
            TournamentStatus.PLANNED -> R.color.tournament_badge_planned
        }

        return StatusBadgeInfo(text, colorRes)
    }

    fun bindQualifierWinnersList(
        context: Context,
        headerTextView: TextView,
        containerLayout: LinearLayout,
        winners: List<PlayerUiInfo>?,
        @DimenRes textSizeResId: Int? = null,
        textColorResId: Int? = null,
        onPlayerClick: ((Long) -> Unit)? = null
    ) {
        containerLayout.removeAllViews()
        if (winners.isNullOrEmpty()) {
            headerTextView.visibility = View.GONE
            containerLayout.visibility = View.GONE
        } else {
            headerTextView.visibility = View.VISIBLE
            containerLayout.visibility = View.VISIBLE
            winners.chunked(2).forEach { rowWinners ->
                val rowView = LayoutInflater.from(context).inflate(R.layout.item_entrant_row, containerLayout, false)
                val tvPlayerLeft = rowView.findViewById<TextView>(R.id.tvEntrantPlayerLeft)
                val tvPlayerRight = rowView.findViewById<TextView>(R.id.tvEntrantPlayerRight)

                if (rowWinners.isNotEmpty()) {
                    val leftWinner = rowWinners[0]
                    UIHelper.bindSmartPlayerName(tvPlayerLeft, leftWinner)
                    if (onPlayerClick != null && (leftWinner.id > 0L || leftWinner.id == USER_ID)) {
                        tvPlayerLeft.setOnClickListener { onPlayerClick(leftWinner.id) }
                    } else {
                        tvPlayerLeft.setOnClickListener(null)
                    }
                } else {
                    tvPlayerLeft.setOnClickListener(null)
                }
                if (rowWinners.size > 1) {
                    val rightWinner = rowWinners[1]
                    UIHelper.bindSmartPlayerName(tvPlayerRight, rightWinner)
                    tvPlayerRight.visibility = View.VISIBLE
                    if (onPlayerClick != null && (rightWinner.id > 0L || rightWinner.id == USER_ID)) {
                        tvPlayerRight.setOnClickListener { onPlayerClick(rightWinner.id) }
                    } else {
                        tvPlayerRight.setOnClickListener(null)
                    }
                } else {
                    tvPlayerRight.visibility = View.INVISIBLE
                    tvPlayerRight.setOnClickListener(null)
                }

                if (textColorResId != null) {
                    val color = ContextCompat.getColor(context, textColorResId)
                    tvPlayerLeft.setTextColor(color)
                    tvPlayerRight.setTextColor(color)
                }
                if (textSizeResId != null) {
                    val px = context.resources.getDimension(textSizeResId)
                    tvPlayerLeft.setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
                    tvPlayerRight.setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
                }

                containerLayout.addView(rowView)
            }
        }
    }

    fun bindTournamentTile(
        itemView: View,
        model: TournamentUiModel,
        onTournamentClick: (TournamentUiModel) -> Unit,
        onSimulateCompleteClick: (TournamentUiModel) -> Unit,
        simulatingTournamentId: Long? = null,
        onAdvanceActionClick: ((TournamentUiModel) -> Unit)? = null,
        onInfoClick: ((TournamentUiModel) -> Unit)? = null
    ) {
        val context = itemView.context
        val tournament = model.tournament

        val tvTournamentName: TextView = itemView.findViewById(R.id.tvTournamentName)
        val tvTournamentTypeBadge: TextView = itemView.findViewById(R.id.tvTournamentTypeBadge)
        val tvTournamentStatus: TextView = itemView.findViewById(R.id.tvTournamentStatusBadge)
        val tvTournamentDetails: TextView = itemView.findViewById(R.id.tvTournamentHost)
        val btnSimulateCompleteTournament: MaterialButton = itemView.findViewById(R.id.btnSimulateCompleteTournament)
        val btnTournamentInfo: ImageView = itemView.findViewById(R.id.btnTournamentInfo)

        btnTournamentInfo.setOnClickListener { onInfoClick?.invoke(model) }

        tvTournamentName.text = tournament.name

        val typeBadgeInfo = getTournamentTypeBadgeInfo(context, tournament)
        tvTournamentTypeBadge.visibility = View.VISIBLE
        tvTournamentTypeBadge.text = typeBadgeInfo.text
        tvTournamentTypeBadge.background?.mutate()?.setTint(ContextCompat.getColor(context, typeBadgeInfo.colorResId))

        val statusBadgeInfo = getStatusBadgeInfo(context, model)
        tvTournamentStatus.text = statusBadgeInfo.text
        tvTournamentStatus.background?.mutate()?.setTint(ContextCompat.getColor(context, statusBadgeInfo.colorResId))

        val city = getTournamentCity(tournament.hostCity)
        UIHelper.formatFlagAndText(tvTournamentDetails, tournament.hostCountry, city)

        val event = TournamentEvent.valueOf(tournament.type)
        val cardView = itemView as? MaterialCardView
        val innerLayout = (itemView as? ViewGroup)?.getChildAt(0)

        val isHighlighted = model.status == TournamentStatus.ACTIVE || model.isNextPlanned

        when {
            model.status == TournamentStatus.COMPLETED -> {
                innerLayout?.alpha = 0.65f
                if (cardView != null) {
                    UIHelper.applyBevelCardBorder(
                        card = cardView,
                        fillColorOverride = ContextCompat.getColor(context, R.color.tournament_card_completed),
                        strokeColorOverride = ContextCompat.getColor(context, R.color.tournament_card_stroke_completed),
                        strokeWidthPxOverride = context.resources.getDimensionPixelSize(R.dimen.tournament_item_stroke_default)
                    )
                }
            }
            isHighlighted -> {
                innerLayout?.alpha = 1.0f
                if (cardView != null) {
                    applyTournamentEventCardStyle(context, cardView, event)
                }
            }
            else -> {
                innerLayout?.alpha = 1.0f
                if (cardView != null) {
                    UIHelper.applyBevelCardBorder(
                        card = cardView,
                        fillColorOverride = ContextCompat.getColor(context, R.color.tournament_card_planned),
                        strokeColorOverride = ContextCompat.getColor(context, R.color.tournament_card_stroke_planned),
                        strokeWidthPxOverride = context.resources.getDimensionPixelSize(R.dimen.tournament_item_stroke_default)
                    )
                }
            }
        }

        if (cardView != null) {
            val horizontalMargin = context.resources.getDimensionPixelSize(
                if (isHighlighted) R.dimen.tournament_item_margin_h_active else R.dimen.tournament_item_margin_h
            )
            (cardView.layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
                if (params.marginStart != horizontalMargin || params.marginEnd != horizontalMargin) {
                    params.marginStart = horizontalMargin
                    params.marginEnd = horizontalMargin
                    cardView.layoutParams = params
                }
            }
        }

        val paddingDimen = if (isHighlighted) {
            R.dimen.tournament_item_padding_active
        } else {
            R.dimen.tournament_item_padding
        }
        val paddingPx = context.resources.getDimensionPixelSize(paddingDimen)
        innerLayout?.setPadding(paddingPx, paddingPx, paddingPx, paddingPx)

        val isSimulatingAny = simulatingTournamentId != null

        val debugMode = context.appContainer.settingsManager.debugMode
        val isEligibleForQuickSim = debugMode && model.status != TournamentStatus.COMPLETED
        if (isEligibleForQuickSim) {
            btnSimulateCompleteTournament.visibility = View.VISIBLE
            btnSimulateCompleteTournament.isEnabled = !isSimulatingAny
            btnSimulateCompleteTournament.setOnClickListener { if (!isSimulatingAny) onSimulateCompleteClick(model) }
        } else {
            btnSimulateCompleteTournament.visibility = View.GONE
        }

        val layoutNextUserMatchSection: LinearLayout = itemView.findViewById(R.id.layoutNextUserMatchSection)
        val tvNextUserMatchHeader: TextView = itemView.findViewById(R.id.tvNextUserMatchHeader)
        val includeNextUserMatch: View = itemView.findViewById(R.id.includeNextUserMatch)
        val tvUserTournamentStatus: TextView = itemView.findViewById(R.id.tvUserTournamentStatus)
        val btnStartNextUserMatch: Button = itemView.findViewById(R.id.btnStartNextUserMatch)

        val action = model.advanceAction
        val nextMatch = model.nextUserMatch
        val statusText = model.userTournamentStatusText

        val showQuickActions = action != null && context.appContainer.settingsManager.showNextMatchCard
        val showMatchCard = nextMatch != null
        val showStatusText = !showMatchCard && !statusText.isNullOrBlank()

        if (showQuickActions || showMatchCard || showStatusText) {
            layoutNextUserMatchSection.visibility = View.VISIBLE

            if (nextMatch != null) {
                tvNextUserMatchHeader.visibility = View.VISIBLE
                includeNextUserMatch.visibility = View.VISIBLE

                val layoutBoardHeader: View = itemView.findViewById(R.id.layoutBoardHeader)
                val cardMatch: MaterialCardView = itemView.findViewById(R.id.cardMatch)
                val tvMatchRoundIndex: TextView = itemView.findViewById(R.id.tvMatchRoundIndex)
                val tvPlayer1Name: TextView = itemView.findViewById(R.id.tvPlayer1Name)
                val tvPlayer1Score: TextView = itemView.findViewById(R.id.tvPlayer1Score)
                val tvScoreDivider: TextView = itemView.findViewById(R.id.tvScoreDivider)
                val tvPlayer2Name: TextView = itemView.findViewById(R.id.tvPlayer2Name)
                val tvPlayer2Score: TextView = itemView.findViewById(R.id.tvPlayer2Score)

                layoutBoardHeader.visibility = View.GONE
                tvMatchRoundIndex.text = formatMatchBadgeText(context, nextMatch.match)
                UIHelper.bindSmartPlayerName(tvPlayer1Name, nextMatch.player1)
                UIHelper.bindSmartPlayerName(tvPlayer2Name, nextMatch.player2, isLeft = false)
                UIHelper.applyMatchCardStyle(
                    card = cardMatch,
                    item = nextMatch,
                    player1Name = tvPlayer1Name,
                    player1Score = tvPlayer1Score,
                    player2Name = tvPlayer2Name,
                    player2Score = tvPlayer2Score,
                    matchIndexBadge = tvMatchRoundIndex,
                    scoreDivider = tvScoreDivider
                )

                val match = nextMatch.match
                val hasTwoFixedPlayers = !nextMatch.isCompleted &&
                    (match.player1Id == USER_ID || match.player1Id > 0L) &&
                    (match.player2Id == USER_ID || match.player2Id > 0L)
                if (hasTwoFixedPlayers) {
                    cardMatch.isClickable = true
                    cardMatch.setOnClickListener {
                        val activity = context as? AppCompatActivity ?: return@setOnClickListener
                        activity.lifecycleScope.launch {
                            try {
                                val season = context.appContainer.seasonRepository.getSeasonById(tournament.seasonId)
                                TournamentDialogs.showHeadToHeadForMatch(activity, match.id, season.careerId)
                            } catch (exception: Exception) {
                                context.appContainer.reportError("Head-to-Head laden", exception)
                            }
                        }
                    }
                } else {
                    cardMatch.setOnClickListener(null)
                    cardMatch.isClickable = false
                }
            } else {
                tvNextUserMatchHeader.visibility = View.GONE
                includeNextUserMatch.visibility = View.GONE
            }

            if (showStatusText) {
                tvUserTournamentStatus.visibility = View.VISIBLE
                tvUserTournamentStatus.text = statusText
            } else {
                tvUserTournamentStatus.visibility = View.GONE
                tvUserTournamentStatus.text = null
            }

            if (showQuickActions) {
                btnStartNextUserMatch.visibility = View.VISIBLE
                btnStartNextUserMatch.setText(getAdvanceActionLabelResId(action))
                btnStartNextUserMatch.setOnClickListener { onAdvanceActionClick?.invoke(model) }
            } else {
                btnStartNextUserMatch.visibility = View.GONE
                btnStartNextUserMatch.setOnClickListener(null)
            }
        } else {
            layoutNextUserMatchSection.visibility = View.GONE
            tvNextUserMatchHeader.visibility = View.GONE
            includeNextUserMatch.visibility = View.GONE
            tvUserTournamentStatus.visibility = View.GONE
            tvUserTournamentStatus.text = null
            btnStartNextUserMatch.visibility = View.GONE
            btnStartNextUserMatch.setOnClickListener(null)
        }

        itemView.setOnClickListener { onTournamentClick(model) }
    }

    private fun applyTournamentEventCardStyle(
        context: Context,
        card: MaterialCardView,
        event: TournamentEvent,
        @DimenRes strokeWidthResId: Int? = R.dimen.tournament_item_stroke_active
    ) {
        val isMajor = event.isMajor
        val isQualifier = event.isQualifier
        val isEuropeanTour = event == TournamentEvent.EUROPEAN_TOUR
        val isEtQualifier = event == TournamentEvent.QUALIFIER_ET
        val isMajorQualifier = isQualifier && !isEtQualifier

        val (strokeColorRes, bgColorRes) = when {
            isMajor -> R.color.tournament_card_stroke_major to R.color.tournament_card_major
            isMajorQualifier -> R.color.tournament_card_stroke_major_qualifier to R.color.tournament_card_major
            isEuropeanTour -> R.color.tournament_card_stroke_european_tour to R.color.tournament_card_european_tour
            isEtQualifier -> R.color.tournament_card_stroke_et_qualifier to R.color.tournament_card_european_tour
            else -> R.color.tournament_card_stroke_players_championship to R.color.tournament_card_players_championship
        }
        val strokeWidthPx = strokeWidthResId?.let { context.resources.getDimensionPixelSize(it) }
        UIHelper.applyBevelCardBorder(
            card = card,
            fillColorOverride = ContextCompat.getColor(context, bgColorRes),
            strokeColorOverride = ContextCompat.getColor(context, strokeColorRes),
            strokeWidthPxOverride = strokeWidthPx
        )
    }

    fun bindTournamentHeader(
        context: Context,
        headerCard: MaterialCardView,
        tournament: Tournament,
        statusText: String,
        statusColorResId: Int
    ) {
        val tvTitle: TextView = headerCard.findViewById(R.id.tvTournamentNameHero)
        val tvStatusBadge: TextView = headerCard.findViewById(R.id.tvTournamentStatusBadgeHero)
        val tvTypeBadge: TextView = headerCard.findViewById(R.id.tvTournamentTypeBadgeHero)
        val tvHost: TextView = headerCard.findViewById(R.id.tvTournamentHostHero)

        tvTitle.text = tournament.name

        tvStatusBadge.text = statusText
        tvStatusBadge.backgroundTintList = ContextCompat.getColorStateList(context, statusColorResId)

        val typeBadgeInfo = getTournamentTypeBadgeInfo(context, tournament)
        tvTypeBadge.visibility = View.VISIBLE
        tvTypeBadge.text = typeBadgeInfo.text
        tvTypeBadge.backgroundTintList = ContextCompat.getColorStateList(context, typeBadgeInfo.colorResId)

        val city = getTournamentCity(tournament.hostCity)
        UIHelper.formatFlagAndText(tvHost, tournament.hostCountry, city)

        val event = TournamentEvent.valueOf(tournament.type)
        applyTournamentEventCardStyle(context, headerCard, event, strokeWidthResId = null)
    }
}
