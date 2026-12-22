package com.walkon.app.ui.tournament

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.walkon.app.R
import com.walkon.app.appContainer
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.MatchDistancePreset
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.domain.usecase.QualificationHelper
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.match.LiveMatchActivity
import com.walkon.app.ui.match.MatchStatsDialog
import com.walkon.app.ui.model.EntrantGroupInfo
import com.walkon.app.ui.model.MatchUiModel
import com.walkon.app.ui.model.PrizeMoneyItem
import com.walkon.app.ui.oom.OomPlayerDetailDialog
import com.walkon.app.util.DialogHelper
import kotlinx.coroutines.launch

/**
 * Helper object providing dialogs for tournament detail views, including prize money overview,
 * user match option selection, and set winner options.
 */
object TournamentDialogs {

    private var isLoadingTournamentInfo = false
    private var isLoadingHeadToHead = false

    /**
     * Lädt die Head-to-Head-Statistiken für ein anstehendes Match mit zwei feststehenden Spielern
     * und öffnet den Head-to-Head-Dialog.
     */
    fun showHeadToHeadForMatch(activity: AppCompatActivity, matchId: Long, careerId: Long) {
        if (isLoadingHeadToHead) return
        isLoadingHeadToHead = true
        activity.lifecycleScope.launch {
            try {
                val appContainer = activity.appContainer
                val match = appContainer.tournamentRepository.getMatchById(matchId)
                val hasTwoFixedPlayers = !match.isCompleted &&
                    (match.player1Id == USER_ID || match.player1Id > 0L) &&
                    (match.player2Id == USER_ID || match.player2Id > 0L)
                if (!hasTwoFixedPlayers) return@launch

                val tournament = appContainer.tournamentRepository.getTournamentById(match.tournamentId)
                val event = TournamentEvent.valueOf(tournament.type)
                val careerWithProfile = appContainer.careerRepository.getCareerById(careerId)
                val allPlayersMap = appContainer.playerRepository.getAllPlayersList().associateBy { it.id }
                val seededPlayerMap = appContainer.tournamentQualificationUseCase.getSeededPlayerMap(
                    event,
                    tournament.seasonId,
                    tournament.id
                )
                val stats = appContainer.getHeadToHeadStatsUseCase(careerId, match.player1Id, match.player2Id)
                val player1Ui = UIHelper.resolvePlayerUiInfo(
                    playerId = match.player1Id,
                    player = allPlayersMap[match.player1Id],
                    careerWithProfile = careerWithProfile,
                    seed = seededPlayerMap[match.player1Id]
                )
                val player2Ui = UIHelper.resolvePlayerUiInfo(
                    playerId = match.player2Id,
                    player = allPlayersMap[match.player2Id],
                    careerWithProfile = careerWithProfile,
                    seed = seededPlayerMap[match.player2Id]
                )
                val roundDisplayName = TournamentUiHelper.getDisplayRoundName(match.round, activity)

                if (!activity.isFinishing && !activity.isDestroyed) {
                    MatchStatsDialog.showHeadToHead(
                        context = activity,
                        stats = stats,
                        player1Ui = player1Ui,
                        player2Ui = player2Ui,
                        tournamentName = tournament.name,
                        roundDisplayName = roundDisplayName
                    )
                }
            } catch (exception: Exception) {
                activity.appContainer.reportError("Head-to-Head laden", exception)
            } finally {
                isLoadingHeadToHead = false
            }
        }
    }

    /**
     * Lädt alle benötigten Turnierdaten asynchron und öffnet den Info-/Preisgelddialog.
     */
    fun showTournamentInfoDialog(activity: AppCompatActivity, tournamentId: Long, careerId: Long) {
        if (isLoadingTournamentInfo) return
        isLoadingTournamentInfo = true
        activity.lifecycleScope.launch {
            try {
                val appContainer = activity.appContainer
                val tournamentRepository = appContainer.tournamentRepository
                val seasonRepository = appContainer.seasonRepository
                val playerRepository = appContainer.playerRepository
                val careerRepository = appContainer.careerRepository
                val tournamentQualificationUseCase = appContainer.tournamentQualificationUseCase
                val getTournamentSummaryUseCase = appContainer.getTournamentSummaryUseCase

                val tournament = tournamentRepository.getTournamentById(tournamentId)
                val event = TournamentEvent.valueOf(tournament.type)
                val careerWithProfile = careerRepository.getCareerById(careerId)
                val eventRules = seasonRepository.getEventRulesForSeason(tournament.seasonId)
                val totalPrize = event.getEffectiveTotalPrizeFund(eventRules)
                val totalPrizeFundText = if (totalPrize > 0) {
                    activity.getString(R.string.tournament_total_prize_fund_format, totalPrize.toLong())
                } else {
                    activity.getString(R.string.tournament_qualifying_no_prize)
                }

                val preset = MatchDistancePreset.fromName(careerWithProfile.career.matchDistancePreset)
                val rounds = QualificationHelper.getRoundSequenceKeys(event).mapNotNull { TournamentRound.fromKey(it) }
                val prizeMoneyItems = TournamentDetailMapper.buildPrizeMoneyItems(activity, event, rounds, preset, eventRulesOverride = eventRules)

                val allTournaments = tournamentRepository.getTournamentsListForSeason(tournament.seasonId)
                val matchesByTournament = tournamentRepository.getMatchesListForSeason(tournament.seasonId).groupBy { it.tournamentId }
                val summaries = getTournamentSummaryUseCase.buildSeasonSummaries(
                    tournaments = allTournaments,
                    matchesByTournament = matchesByTournament,
                    placementsByTournament = emptyMap(),
                    activeRoundsByTournament = emptyMap()
                )
                val isNextPlanned = summaries.find { it.tournament.id == tournament.id }?.isNextPlanned ?: false
                val allPlayersMap = playerRepository.getAllPlayersList().associateBy { it.id }
                val previewResult = tournamentQualificationUseCase.getPreviewParticipants(
                    tournament = tournament,
                    seasonId = tournament.seasonId,
                    careerId = careerId
                )
                val participantData = TournamentDetailMapper.buildParticipantPreviewUiData(
                    context = activity,
                    event = event,
                    previewResult = previewResult,
                    allPlayersMap = allPlayersMap,
                    careerWithProfile = careerWithProfile
                )
                val isParticipantsFrozen = participantData.isParticipantsFrozen || (isNextPlanned && event.qualifierEventForMain == null)

                showPrizeMoneyDialog(
                    context = activity,
                    prizeMoneyItems = prizeMoneyItems,
                    event = event,
                    careerId = careerId,
                    participantGroups = participantData.participantGroups,
                    isParticipantsFrozen = isParticipantsFrozen,
                    openQualifierSlotsText = participantData.openQualifierSlotsText,
                    matchDistancePreset = preset,
                    totalPrizeFundText = totalPrizeFundText
                )
            } catch (e: Exception) {
                activity.appContainer.reportError("Turnier-Info laden", e)
            } finally {
                isLoadingTournamentInfo = false
            }
        }
    }

    /**
     * Shows a dialog displaying the total prize fund and round-by-round prize money breakdown.
     *
     * @param context Host context for building dialog.
     * @param prizeMoneyItems List of prize money items per round.
     * @param event Current tournament event metadata.
     * @param participantGroups List of entrant groups grouped by qualification type.
     * @param isParticipantsFrozen Indicates whether participant list is frozen.
     * @param openQualifierSlotsText Text describing open qualifier slots if applicable.
     */
    fun showPrizeMoneyDialog(
        context: Context,
        prizeMoneyItems: List<PrizeMoneyItem>,
        event: TournamentEvent?,
        careerId: Long,
        participantGroups: List<EntrantGroupInfo> = emptyList(),
        isParticipantsFrozen: Boolean = false,
        openQualifierSlotsText: String? = null,
        matchDistancePreset: MatchDistancePreset = MatchDistancePreset.DEFAULT,
        totalPrizeFundText: String? = null
    ) {
        if (prizeMoneyItems.isEmpty()) return

        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_tournament_info, null)
        val chipGroup = dialogView.findViewById<ChipGroup>(R.id.chipGroupTournamentInfo)
        val chipPrizes = dialogView.findViewById<Chip>(R.id.chipInfoTabPrizes)
        val chipParticipants = dialogView.findViewById<Chip>(R.id.chipInfoTabParticipants)
        val layoutTabPrizes = dialogView.findViewById<LinearLayout>(R.id.layoutInfoTabPrizes)
        val tvHeader = dialogView.findViewById<TextView>(R.id.tvInfoPrizeHeader)
        val tvMatchDistance = dialogView.findViewById<TextView>(R.id.tvInfoMatchDistance)
        val tvException = dialogView.findViewById<TextView>(R.id.tvInfoException)
        val rvPrizeMoney = dialogView.findViewById<RecyclerView>(R.id.rvInfoPrizeMoney)

        val scrollTabParticipants = dialogView.findViewById<ScrollView>(R.id.scrollInfoTabParticipants)
        val tvRules = dialogView.findViewById<TextView>(R.id.tvInfoRules)
        val tvPreliminaryHint = dialogView.findViewById<TextView>(R.id.tvInfoPreliminaryHint)
        val layoutParticipantsContainer = dialogView.findViewById<LinearLayout>(R.id.layoutInfoParticipantsContainer)
        val dividerOpenSlots = dialogView.findViewById<View>(R.id.dividerInfoOpenSlots)
        val tvOpenSlots = dialogView.findViewById<TextView>(R.id.tvInfoOpenSlots)

        val totalPrize = totalPrizeFundText ?: if (event != null && event.effectiveTotalPrizeFund > 0) {
            context.getString(R.string.tournament_total_prize_fund_format, event.effectiveTotalPrizeFund.toLong())
        } else {
            context.getString(R.string.tournament_qualifying_no_prize)
        }
        tvHeader.text = totalPrize
        tvMatchDistance.text = context.getString(R.string.tournament_info_match_distance_format, context.getString(matchDistancePreset.labelResId))

        when (event) {
            TournamentEvent.EUROPEAN_TOUR -> {
                tvException.visibility = View.VISIBLE
                tvException.text = context.getString(R.string.tournament_info_exception_et)
            }
            in listOf(TournamentEvent.PLAYERS_CHAMPIONSHIP, TournamentEvent.UK_OPEN, TournamentEvent.EUROPEAN_OPEN) -> {
                tvException.visibility = View.VISIBLE
                tvException.text = context.getString(R.string.tournament_info_exception_pc_uk)
            }
            else -> {
                tvException.visibility = View.GONE
            }
        }

        rvPrizeMoney.adapter = PrizeMoneyAdapter().apply { submitList(prizeMoneyItems) }
        UIHelper.attachVerticalEdgeFade(rvPrizeMoney, R.color.dialog_bg)

        UIHelper.attachVerticalEdgeFade(scrollTabParticipants, R.color.dialog_bg)

        if (event != null) {
            tvRules.visibility = View.VISIBLE
            tvRules.text = context.getString(getQualificationRulesResId(event))
        } else {
            tvRules.visibility = View.GONE
        }

        tvPreliminaryHint.visibility = if (!isParticipantsFrozen) View.VISIBLE else View.GONE

        TournamentDetailUiHelper.renderOpenDrawEntrants(
            context = context,
            container = layoutParticipantsContainer,
            groups = participantGroups,
            isPreliminary = !isParticipantsFrozen,
            onPlayerClick = { playerId ->
                (context as? AppCompatActivity)?.let {
                    OomPlayerDetailDialog.showForCareerPlayer(it, careerId, playerId)
                }
            }
        )

        if (!openQualifierSlotsText.isNullOrEmpty()) {
            dividerOpenSlots.visibility = View.VISIBLE
            tvOpenSlots.visibility = View.VISIBLE
            tvOpenSlots.text = openQualifierSlotsText
        } else {
            dividerOpenSlots.visibility = View.GONE
            tvOpenSlots.visibility = View.GONE
        }

        fun updateChipStyles(checkedId: Int) {
            UIHelper.styleSelectionChip(chipPrizes, checkedId == R.id.chipInfoTabPrizes)
            UIHelper.styleSelectionChip(chipParticipants, checkedId == R.id.chipInfoTabParticipants)
        }

        updateChipStyles(chipGroup.checkedChipId)

        chipGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            updateChipStyles(checkedId)
            if (checkedId == R.id.chipInfoTabParticipants) {
                layoutTabPrizes.visibility = View.GONE
                scrollTabParticipants.visibility = View.VISIBLE
            } else {
                layoutTabPrizes.visibility = View.VISIBLE
                scrollTabParticipants.visibility = View.GONE
            }
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.tournament_preview_prizes_title))
            .setView(dialogView)
            .setPositiveButton(context.getString(R.string.dialog_close), null)
            .create()

        dialog.setOnShowListener {
            DialogHelper.styleDialogButtons(dialog)
        }
        dialog.show()
        DialogHelper.configureDialogWindow(dialog)
    }

    private fun getQualificationRulesResId(event: TournamentEvent): Int {
        return when (event) {
            TournamentEvent.WORLD_MASTERS -> R.string.tournament_rules_world_masters
            TournamentEvent.PLAYERS_CHAMPIONSHIP -> R.string.tournament_rules_players_championship
            TournamentEvent.EUROPEAN_TOUR -> R.string.tournament_rules_european_tour
            TournamentEvent.UK_OPEN -> R.string.tournament_rules_uk_open
            TournamentEvent.EUROPEAN_OPEN -> R.string.tournament_rules_european_open
            TournamentEvent.WORLD_MATCHPLAY -> R.string.tournament_rules_world_matchplay
            TournamentEvent.WORLD_GRAND_PRIX -> R.string.tournament_rules_world_grand_prix
            TournamentEvent.EUROPEAN_CHAMPIONSHIP -> R.string.tournament_rules_european_championship
            TournamentEvent.GRAND_SLAM_OF_DARTS -> R.string.tournament_rules_grand_slam
            TournamentEvent.PLAYERS_CHAMPIONSHIP_FINALS -> R.string.tournament_rules_players_championship_finals
            TournamentEvent.WORLD_CHAMPIONSHIP -> R.string.tournament_rules_world_championship
            TournamentEvent.QUALIFIER_ET -> R.string.tournament_rules_qualifier_et
            TournamentEvent.QUALIFIER_GRAND_SLAM -> R.string.tournament_rules_qualifier_grand_slam
            TournamentEvent.QUALIFIER_WM -> R.string.tournament_rules_qualifier_wm
            TournamentEvent.QUALIFIER_WORLD_MASTERS -> R.string.tournament_rules_qualifier_world_masters
        }
    }

    fun openUserMatchFlow(
        context: Context,
        matchModel: MatchUiModel,
        careerId: Long,
        tournamentId: Long,
        careerName: String,
        debugMode: Boolean,
        onSetWinner: (matchId: Long, userWins: Boolean) -> Unit
    ) {
        if (!debugMode) {
            val intent = Intent(context, LiveMatchActivity::class.java).apply {
                putExtra(LiveMatchActivity.EXTRA_MATCH_ID, matchModel.match.id)
                putExtra(LiveMatchActivity.EXTRA_CAREER_ID, careerId)
                putExtra(LiveMatchActivity.EXTRA_TOURNAMENT_ID, tournamentId)
                putExtra(LiveMatchActivity.EXTRA_CAREER_NAME, careerName)
            }
            context.startActivity(intent)
        } else {
            showUserMatchOptionsDialog(
                context = context,
                matchModel = matchModel,
                debugMode = debugMode,
                onSetWinner = { match ->
                    showSetWinnerDialog(context, match) { matchId, userWins ->
                        onSetWinner(matchId, userWins)
                    }
                },
                onLiveGame = { match ->
                    val intent = Intent(context, LiveMatchActivity::class.java).apply {
                        putExtra(LiveMatchActivity.EXTRA_MATCH_ID, match.match.id)
                        putExtra(LiveMatchActivity.EXTRA_CAREER_ID, careerId)
                        putExtra(LiveMatchActivity.EXTRA_TOURNAMENT_ID, tournamentId)
                        putExtra(LiveMatchActivity.EXTRA_CAREER_NAME, careerName)
                    }
                    context.startActivity(intent)
                }
            )
        }
    }

    /**
     * Shows a selection dialog for user match actions (Set Winner, Live Game).
     *
     * @param context Host context.
     * @param matchModel Active match model.
     * @param debugMode Flag indicating if debug options (Set Winner) are enabled.
     * @param onSetWinner Callback when set winner option is chosen.
     * @param onLiveGame Callback when live game engine option is chosen.
     */
    fun showUserMatchOptionsDialog(
        context: Context,
        matchModel: MatchUiModel,
        debugMode: Boolean,
        onSetWinner: (MatchUiModel) -> Unit,
        onLiveGame: (MatchUiModel) -> Unit
    ) {
        val setWinnerOption = context.getString(R.string.user_match_option_set_winner)
        val liveGameOption = context.getString(R.string.user_match_option_live_game)

        val options = if (debugMode) {
            arrayOf(setWinnerOption, liveGameOption)
        } else {
            arrayOf(liveGameOption)
        }

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.user_match_control_title))
            .setAdapter(UIHelper.createDialogOptionsAdapter(context, options)) { _, which ->
                val selectedOption = options[which]
                when (selectedOption) {
                    setWinnerOption -> onSetWinner(matchModel)
                    liveGameOption -> onLiveGame(matchModel)
                }
            }
            .setNegativeButton(context.getString(R.string.dialog_cancel), null)
            .create()

        dialog.setOnShowListener {
            DialogHelper.styleDialogButtons(dialog)
        }
        dialog.show()
        DialogHelper.configureDialogWindow(dialog)
    }

    /**
     * Shows a quick-selection dialog to set win or loss for the user match.
     *
     * @param context Host context.
     * @param matchModel Selected match.
     * @param onSetWinner Callback receiving match ID and Boolean flag (true = win, false = loss).
     */
    fun showSetWinnerDialog(
        context: Context,
        matchModel: MatchUiModel,
        onSetWinner: (matchId: Long, userWins: Boolean) -> Unit
    ) {
        val choices = arrayOf(
            context.getString(R.string.user_match_choice_win),
            context.getString(R.string.user_match_choice_loss)
        )

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.user_match_set_winner_title))
            .setAdapter(UIHelper.createDialogOptionsAdapter(context, choices)) { _, which ->
                val userWins = (which == 0)
                onSetWinner(matchModel.match.id, userWins)
            }
            .setNegativeButton(context.getString(R.string.dialog_cancel), null)
            .create()

        dialog.setOnShowListener {
            DialogHelper.styleDialogButtons(dialog)
        }
        dialog.show()
        DialogHelper.configureDialogWindow(dialog)
    }
}
