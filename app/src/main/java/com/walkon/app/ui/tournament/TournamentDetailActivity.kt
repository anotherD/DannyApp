package com.walkon.app.ui.tournament

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.snackbar.Snackbar
import com.walkon.app.R
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.MatchDistancePreset
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.model.TournamentAdvanceAction
import com.walkon.app.ui.BaseActivity
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.enums.RoundStatus
import com.walkon.app.ui.match.MatchStatsDialog
import com.walkon.app.ui.model.EntrantGroupInfo
import com.walkon.app.ui.model.GrandSlamGroupItem
import com.walkon.app.ui.model.MatchUiModel
import com.walkon.app.ui.model.PrizeMoneyItem
import com.walkon.app.ui.navigation.AppScreen
import com.walkon.app.ui.oom.PlayerDetailDialog
import kotlinx.coroutines.launch

class TournamentDetailActivity : BaseActivity() {

    private val viewModel: TournamentDetailViewModel by viewModels()

    // Floating Action Buttons (FABs)
    private lateinit var layoutFabContainer: View
    private lateinit var fabLocateUser: FloatingActionButton
    private lateinit var fabToggleView: FloatingActionButton

    // Common Header Card
    private lateinit var cardTournamentHeader: MaterialCardView
    private lateinit var layoutHeroActionRow: View
    private lateinit var btnHeroAdvanceAction: Button
    private lateinit var btnSimulateComplete: MaterialButton
    private lateinit var tvPreviewPrizeFund: TextView
    private var currentEvent: TournamentEvent? = null

    // Common Content
    private lateinit var layoutTournamentContent: View
    private lateinit var scrollRoundPills: HorizontalScrollView
    private lateinit var chipGroupRounds: ChipGroup
    private lateinit var scrollBoardPills: HorizontalScrollView
    private lateinit var chipGroupBoards: ChipGroup
    private lateinit var viewPagerRounds: ViewPager2
    private lateinit var roundPagerAdapter: TournamentRoundPagerAdapter
    private lateinit var bracketView: TournamentBracketView

    // Review / Active internal views in cardTournamentHeader
    private lateinit var tvReviewWinnerLabel: TextView
    private lateinit var tvReviewWinner: TextView
    private lateinit var tvReviewQualifierHeader: TextView
    private lateinit var layoutReviewQualifierWinnersList: LinearLayout
    private lateinit var tvReviewUserRound: TextView
    private lateinit var tvReviewUserPrize: TextView

    private lateinit var layoutSimulatingOverlay: View

    private var tournamentId: Long = -1L
    private var careerId: Long = -1L
    private var careerName: String = ""
    private var currentPrizeMoneyItems: List<PrizeMoneyItem> = emptyList()
    private var selectedBoardFilterIndex: Int = -2
    private var isInitialRoundSelection = true

    override fun buildUpNavigationExtras(parentScreen: AppScreen, intent: Intent) {
        if (parentScreen == AppScreen.SEASON_CALENDAR) {
            intent.putExtra(SeasonCalendarActivity.EXTRA_CAREER_ID, careerId)
            intent.putExtra(SeasonCalendarActivity.EXTRA_CAREER_NAME, careerName)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_tournament_detail)

        selectedBoardFilterIndex = savedInstanceState?.getInt(STATE_SELECTED_BOARD_FILTER_INDEX, -2) ?: -2

        tournamentId = intent.getLongExtra(EXTRA_TOURNAMENT_ID, -1L)
        val intentCareerId = intent.getLongExtra(EXTRA_CAREER_ID, -1L)
        if (intentCareerId > 0L) {
            careerId = intentCareerId
        }
        val intentCareerName = intent.getStringExtra(EXTRA_CAREER_NAME)
        if (!intentCareerName.isNullOrBlank()) {
            careerName = intentCareerName
        }

        setupCareerNavigationToolbar(AppScreen.TOURNAMENT_DETAIL, careerName, rootViewId = R.id.tournamentDetailMain)

        val onBackPressedCallback = object : androidx.activity.OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                // Block back press while simulating batch
            }
        }
        onBackPressedDispatcher.addCallback(this, onBackPressedCallback)

        initViews()
        setupAdapters()
        setupListeners()
        observeState(onBackPressedCallback)

        if (tournamentId > 0L) {
            viewModel.loadTournament(tournamentId, careerId)
        } else {
            showMessage(getString(R.string.invalid_tournament_id), isError = true, duration = Snackbar.LENGTH_LONG)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_SELECTED_BOARD_FILTER_INDEX, selectedBoardFilterIndex)
    }

    override fun onResume() {
        super.onResume()
        viewModel.onSettingsResumed()
        renderState(viewModel.uiState.value)
    }

    private fun initViews() {
        layoutSimulatingOverlay = findViewById(R.id.layoutSimulatingOverlay)

        // Common Header Card
        cardTournamentHeader = findViewById(R.id.cardTournamentHeader)
        tvPreviewPrizeFund = findViewById(R.id.tvPreviewPrizeFund)
        layoutHeroActionRow = findViewById(R.id.layoutHeroActionRow)
        btnHeroAdvanceAction = findViewById(R.id.btnHeroAdvanceAction)
        btnSimulateComplete = findViewById(R.id.btnSimulateComplete)

        tvReviewWinnerLabel = findViewById(R.id.tvReviewWinnerLabel)
        tvReviewWinner = findViewById(R.id.tvReviewWinner)
        tvReviewQualifierHeader = findViewById(R.id.tvReviewQualifierHeader)
        layoutReviewQualifierWinnersList = findViewById(R.id.layoutReviewQualifierWinnersList)
        tvReviewUserRound = findViewById(R.id.tvReviewUserRound)
        tvReviewUserPrize = findViewById(R.id.tvReviewUserPrize)

        // Common Content
        layoutTournamentContent = findViewById(R.id.layoutTournamentContent)
        scrollRoundPills = findViewById(R.id.scrollRoundPills)
        chipGroupRounds = findViewById(R.id.chipGroupRounds)
        scrollBoardPills = findViewById(R.id.scrollBoardPills)
        chipGroupBoards = findViewById(R.id.chipGroupBoards)
        viewPagerRounds = findViewById(R.id.viewPagerRounds)
        bracketView = findViewById(R.id.bracketView)

        // FABs
        layoutFabContainer = findViewById(R.id.layoutFabContainer)
        fabLocateUser = findViewById(R.id.fabLocateUser)
        fabToggleView = findViewById(R.id.fabToggleView)
    }

    private fun setupAdapters() {
        roundPagerAdapter = TournamentRoundPagerAdapter(
            onMatchClick = { matchModel -> handleMatchClick(matchModel) },
            onGroupSelected = { index -> viewModel.selectGroup(index) }
        )
        viewPagerRounds.adapter = roundPagerAdapter
        viewPagerRounds.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                if (settingsManager.isBracketViewEnabled) return
                val currentSelectedRound = when (val state = viewModel.uiState.value) {
                    is TournamentDetailState.Active -> state.selectedRoundIndex
                    is TournamentDetailState.Review -> state.selectedRoundIndex
                    else -> return
                }
                if (currentSelectedRound != position) {
                    viewModel.selectRound(position)
                }
            }
        })

        bracketView.onMatchClick = { matchModel -> handleMatchClick(matchModel) }
        bracketView.onRoundSelected = { index ->
            viewModel.selectRound(index)
        }
    }

    private var isLoadingHeadToHead = false

    private fun handleMatchClick(matchModel: MatchUiModel) {
        val state = viewModel.uiState.value
        val match = matchModel.match
        val hasTwoFixedPlayers = !matchModel.isCompleted &&
            (match.player1Id == USER_ID || match.player1Id > 0L) &&
            (match.player2Id == USER_ID || match.player2Id > 0L)

        if (matchModel.isCompleted && (state is TournamentDetailState.Active || state is TournamentDetailState.Review)) {
            viewModel.onCompletedMatchClicked(matchModel)
        } else if (hasTwoFixedPlayers && (state is TournamentDetailState.Active || state is TournamentDetailState.Review)) {
            if (isLoadingHeadToHead) return
            isLoadingHeadToHead = true
            lifecycleScope.launch {
                try {
                    val data = viewModel.loadHeadToHeadStats(match.id) ?: return@launch
                    if (!isFinishing && !isDestroyed) {
                        MatchStatsDialog.showHeadToHead(
                            context = this@TournamentDetailActivity,
                            stats = data.stats,
                            player1Ui = data.player1Ui,
                            player2Ui = data.player2Ui,
                            tournamentName = data.tournamentName,
                            roundDisplayName = data.roundDisplayName
                        )
                    }
                } catch (exception: Exception) {
                    appContainer.reportError("Head-to-Head laden", exception)
                } finally {
                    isLoadingHeadToHead = false
                }
            }
        } else if (state is TournamentDetailState.Active && matchModel.isUserMatch) {
            showMessage(getString(R.string.user_match_not_ready_yet))
        }
    }

    private fun setupListeners() {
        btnSimulateComplete.setOnClickListener {
            viewModel.simulateCompleteTournament()
        }

        cardTournamentHeader.findViewById<View>(R.id.btnTournamentInfoHero).setOnClickListener {
            showPrizeMoneyDialog()
        }

        fabLocateUser.setOnClickListener {
            onFocusUserMatchClicked()
        }

        fabToggleView.setOnClickListener {
            onToggleBracketViewClicked()
        }
    }

    private fun observeState(onBackPressedCallback: androidx.activity.OnBackPressedCallback) {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.uiState.collect { state ->
                        renderState(state)
                    }
                }
                launch {
                    viewModel.uiEvent.collect { event ->
                        when (event) {
                            is TournamentDetailUiEvent.ShowMatchStatsDialog -> {
                                MatchStatsDialog.show(
                                    context = this@TournamentDetailActivity,
                                    player1Stats = event.player1Stats,
                                    player2Stats = event.player2Stats,
                                    player1Ui = event.player1Ui,
                                    player2Ui = event.player2Ui,
                                    winnerId = event.winnerId,
                                    isSetFormat = event.isSetFormat,
                                    tournamentName = event.tournamentName,
                                    roundDisplayName = event.roundDisplayName,
                                    durationMillis = event.durationMillis,
                                    titleResId = R.string.match_stats_dialog_title
                                )
                            }
                        }
                    }
                }
                launch {
                    viewModel.simulationOverlayState.collect { overlayState ->
                        val simulating = overlayState != null
                        onBackPressedCallback.isEnabled = simulating
                        UIHelper.bindSimulationOverlay(layoutSimulatingOverlay, overlayState)
                        if (simulating) {
                            layoutFabContainer.visibility = View.GONE
                        } else {
                            updateFabState(viewModel.uiState.value)
                        }
                    }
                }
            }
        }
    }

    private fun renderState(state: TournamentDetailState) {
        updateFabState(state)
        when (state) {
            is TournamentDetailState.Loading -> {
                UIHelper.bindLoadingOverlay(
                    layoutSimulatingOverlay,
                    isVisible = true,
                    message = getString(R.string.loading)
                )
                cardTournamentHeader.visibility = View.GONE
                layoutHeroActionRow.visibility = View.GONE
                layoutTournamentContent.visibility = View.GONE
            }

            is TournamentDetailState.Preview -> {
                if (viewModel.simulationOverlayState.value == null) {
                    UIHelper.bindLoadingOverlay(layoutSimulatingOverlay, isVisible = false)
                }
                cardTournamentHeader.visibility = View.VISIBLE
                tvPreviewPrizeFund.visibility = View.VISIBLE
                tvReviewWinnerLabel.visibility = View.GONE
                tvReviewWinner.visibility = View.GONE
                tvReviewQualifierHeader.visibility = View.GONE
                layoutReviewQualifierWinnersList.visibility = View.GONE
                tvReviewUserRound.visibility = View.GONE
                tvReviewUserPrize.visibility = View.GONE
                layoutTournamentContent.visibility = View.GONE

                val activeCareerName = state.careerName.ifBlank { careerName }
                setupCareerNavigationToolbar(AppScreen.TOURNAMENT_DETAIL, activeCareerName, state.seasonNumber, titleOverride = state.tournament.name, rootViewId = R.id.tournamentDetailMain)

                TournamentUiHelper.bindTournamentHeader(
                    this, cardTournamentHeader,
                    state.tournament, getString(R.string.tournament_status_planned), R.color.tournament_badge_planned
                )

                tvPreviewPrizeFund.text = state.totalPrizeFundText
                currentEvent = state.event
                currentPrizeMoneyItems = state.prizeMoneyItems

                if (state.isNextPlanned) {
                    layoutHeroActionRow.visibility = View.VISIBLE
                    btnHeroAdvanceAction.visibility = View.VISIBLE
                    btnHeroAdvanceAction.setText(TournamentUiHelper.getAdvanceActionLabelResId(TournamentAdvanceAction.START_TOURNAMENT))
                    btnHeroAdvanceAction.setOnClickListener { viewModel.startTournament() }
                    btnSimulateComplete.visibility = View.GONE
                } else {
                    layoutHeroActionRow.visibility = View.GONE
                }
            }

            is TournamentDetailState.Active -> {
                if (viewModel.simulationOverlayState.value == null) {
                    UIHelper.bindLoadingOverlay(layoutSimulatingOverlay, isVisible = false)
                }
                cardTournamentHeader.visibility = View.VISIBLE
                tvPreviewPrizeFund.visibility = View.GONE
                tvReviewWinnerLabel.visibility = View.GONE
                tvReviewWinner.visibility = View.GONE
                tvReviewQualifierHeader.visibility = View.GONE
                layoutReviewQualifierWinnersList.visibility = View.GONE
                tvReviewUserRound.visibility = View.GONE
                tvReviewUserPrize.visibility = View.GONE
                layoutTournamentContent.visibility = View.VISIBLE

                val activeCareerName = state.careerName.ifBlank { careerName }
                setupCareerNavigationToolbar(AppScreen.TOURNAMENT_DETAIL, activeCareerName, state.seasonNumber, titleOverride = state.tournament.name, rootViewId = R.id.tournamentDetailMain)

                TournamentUiHelper.bindTournamentHeader(
                    this, cardTournamentHeader,
                    state.tournament, state.activeRoundDisplayName, R.color.tournament_badge_active
                )

                currentEvent = state.event

                btnSimulateComplete.visibility = if (debugMode) View.VISIBLE else View.GONE

                val action = when {
                    state.nextPlayableUserMatchId != null ->
                        if (state.isNextUserMatchStarted) TournamentAdvanceAction.RESUME_USER_MATCH else TournamentAdvanceAction.START_USER_MATCH
                    !autoSimulateCpu && state.hasOpenCpuMatchesInActiveRound ->
                        TournamentAdvanceAction.SIMULATE_CPU
                    !autoAdvanceRound && state.canAdvanceRound ->
                        if (state.isFinalRound) TournamentAdvanceAction.FINISH_TOURNAMENT else TournamentAdvanceAction.ADVANCE_ROUND
                    else -> null
                }

                if (action != null) {
                    btnHeroAdvanceAction.visibility = View.VISIBLE
                    btnHeroAdvanceAction.setText(TournamentUiHelper.getAdvanceActionLabelResId(action))
                    btnHeroAdvanceAction.setOnClickListener {
                        when (action) {
                            TournamentAdvanceAction.START_USER_MATCH,
                            TournamentAdvanceAction.RESUME_USER_MATCH -> {
                                val userMatch = viewModel.getNextPlayableUserMatch()
                                if (userMatch != null) {
                                    showUserMatchOptionsDialog(userMatch)
                                }
                            }
                            TournamentAdvanceAction.SIMULATE_CPU -> viewModel.simulateCpuMatches()
                            TournamentAdvanceAction.ADVANCE_ROUND,
                            TournamentAdvanceAction.FINISH_TOURNAMENT -> viewModel.advanceRound()
                            else -> Unit
                        }
                    }
                } else {
                    btnHeroAdvanceAction.visibility = View.GONE
                }

                layoutHeroActionRow.visibility = if (btnHeroAdvanceAction.visibility == View.VISIBLE || btnSimulateComplete.visibility == View.VISIBLE) {
                    View.VISIBLE
                } else {
                    View.GONE
                }

                currentPrizeMoneyItems = state.prizeMoneyItems

                renderTournamentContent(
                    event = state.event,
                    availableRounds = state.availableRounds,
                    availableRoundDisplayNames = state.availableRoundDisplayNames,
                    roundStatuses = state.roundStatuses,
                    selectedRoundIndex = state.selectedRoundIndex,
                    availableGroups = state.availableGroups,
                    selectedGroupIndex = state.selectedGroupIndex,
                    allRoundsMatches = state.allRoundsMatches,
                    grandSlamGroupStandings = state.grandSlamGroupStandings,
                    isOpenDrawInfoVisible = state.isOpenDrawInfoVisible,
                    prevRoundDisplayName = state.prevRoundDisplayName,
                    openEntrantsGroups = state.openEntrantsGroups,
                    openDrawInfoMap = state.openDrawInfoMap
                )
            }

            is TournamentDetailState.Review -> {
                if (viewModel.simulationOverlayState.value == null) {
                    UIHelper.bindLoadingOverlay(layoutSimulatingOverlay, isVisible = false)
                }
                cardTournamentHeader.visibility = View.VISIBLE
                tvPreviewPrizeFund.visibility = View.GONE
                layoutHeroActionRow.visibility = View.GONE
                tvReviewUserRound.visibility = View.VISIBLE
                tvReviewUserPrize.visibility = View.VISIBLE
                layoutTournamentContent.visibility = View.VISIBLE

                val activeCareerName = state.careerName.ifBlank { careerName }
                setupCareerNavigationToolbar(AppScreen.TOURNAMENT_DETAIL, activeCareerName, state.seasonNumber, titleOverride = state.tournament.name, rootViewId = R.id.tournamentDetailMain)

                TournamentUiHelper.bindTournamentHeader(
                    this, cardTournamentHeader,
                    state.tournament, getString(R.string.tournament_status_completed), R.color.tournament_badge_completed
                )

                currentEvent = state.event

                if (state.isQualifier) {
                    tvReviewQualifierHeader.visibility = View.VISIBLE
                    layoutReviewQualifierWinnersList.visibility = View.VISIBLE
                    TournamentUiHelper.bindQualifierWinnersList(
                        context = this,
                        headerTextView = tvReviewQualifierHeader,
                        containerLayout = layoutReviewQualifierWinnersList,
                        winners = state.qualifierWinners,
                        textSizeResId = R.dimen.tournament_hero_details_text_size,
                        onPlayerClick = { playerId ->
                            PlayerDetailDialog.showForCareerPlayer(this, careerId, playerId)
                        }
                    )
                    tvReviewWinnerLabel.visibility = View.GONE
                    tvReviewWinner.visibility = View.GONE
                    tvReviewWinner.setOnClickListener(null)
                } else {
                    tvReviewQualifierHeader.visibility = View.GONE
                    layoutReviewQualifierWinnersList.visibility = View.GONE
                    tvReviewWinnerLabel.visibility = View.VISIBLE
                    tvReviewWinner.visibility = View.VISIBLE
                    UIHelper.bindSmartPlayerName(tvReviewWinner, state.winner)
                    if (state.winner.id > 0L || state.winner.id == USER_ID) {
                        tvReviewWinner.setOnClickListener {
                            PlayerDetailDialog.showForCareerPlayer(this, careerId, state.winner.id)
                        }
                    } else {
                        tvReviewWinner.setOnClickListener(null)
                    }
                }
                tvReviewUserRound.text = getString(R.string.tournament_review_user_round, state.userReachedRoundText)
                tvReviewUserPrize.text = getString(R.string.tournament_review_user_prize, state.userEarnedPrizeMoneyText)

                currentPrizeMoneyItems = state.prizeMoneyItems

                val reviewRoundStatuses = List(state.availableRoundDisplayNames.size) { RoundStatus.COMPLETED }

                renderTournamentContent(
                    event = state.event,
                    availableRounds = state.availableRounds,
                    availableRoundDisplayNames = state.availableRoundDisplayNames,
                    roundStatuses = reviewRoundStatuses,
                    selectedRoundIndex = state.selectedRoundIndex,
                    availableGroups = state.availableGroups,
                    selectedGroupIndex = state.selectedGroupIndex,
                    allRoundsMatches = state.allRoundsMatches,
                    grandSlamGroupStandings = state.grandSlamGroupStandings
                )
            }

            is TournamentDetailState.Error -> {
                if (viewModel.simulationOverlayState.value == null) {
                    UIHelper.bindLoadingOverlay(layoutSimulatingOverlay, isVisible = false)
                }
                cardTournamentHeader.visibility = View.GONE
                layoutHeroActionRow.visibility = View.GONE
                layoutTournamentContent.visibility = View.GONE
                showMessage(state.message, isError = true, duration = Snackbar.LENGTH_LONG)
            }
        }
    }

    private fun renderTournamentContent(
        event: TournamentEvent,
        availableRounds: List<String>,
        availableRoundDisplayNames: List<String>,
        roundStatuses: List<RoundStatus>,
        selectedRoundIndex: Int,
        availableGroups: List<String>,
        selectedGroupIndex: Int,
        allRoundsMatches: List<List<MatchUiModel>>,
        grandSlamGroupStandings: Map<String, List<GrandSlamGroupItem>>,
        isOpenDrawInfoVisible: Boolean = false,
        prevRoundDisplayName: String = "",
        openEntrantsGroups: List<EntrantGroupInfo> = emptyList(),
        openDrawInfoMap: Map<Int, Pair<String, List<EntrantGroupInfo>>> = emptyMap()
    ) {
        layoutTournamentContent.visibility = View.VISIBLE

        // Round Chips setup
        TournamentDetailUiHelper.bindRoundChips(
            chipGroup = chipGroupRounds,
            scrollContainer = scrollRoundPills,
            roundDisplayNames = availableRoundDisplayNames,
            roundStatuses = roundStatuses,
            selectedIndex = selectedRoundIndex,
            onRoundSelected = { index -> viewModel.selectRound(index) }
        )

        if (settingsManager.isBracketViewEnabled) {
            scrollRoundPills.visibility = View.GONE
            viewPagerRounds.visibility = View.GONE
            scrollBoardPills.visibility = View.VISIBLE
            bracketView.visibility = View.VISIBLE
            setupQualifierBoardFilterChips(event, allRoundsMatches, scrollBoardPills, chipGroupBoards) { filteredRounds ->
                bracketView.setRoundHeaders(availableRoundDisplayNames, roundStatuses)
                bracketView.setRounds(
                    TournamentDetailMapper.orderOpenDrawRoundsForBracket(event, filteredRounds),
                    selectedRoundIndex,
                    grandSlamGroupStandings,
                    prevRoundDisplayName,
                    openEntrantsGroups,
                    isOpenDrawInfoVisible,
                    openDrawInfoMap
                )
                bracketView.selectRound(selectedRoundIndex)
            }
        } else {
            scrollBoardPills.visibility = View.GONE
            scrollRoundPills.visibility = View.VISIBLE
            bracketView.visibility = View.GONE
            viewPagerRounds.visibility = View.VISIBLE

            roundPagerAdapter.submitData(
                availableRounds = availableRounds,
                allRoundsMatches = allRoundsMatches,
                availableGroups = availableGroups,
                selectedGroupIndex = selectedGroupIndex,
                grandSlamGroupStandings = grandSlamGroupStandings,
                openDrawInfoMap = openDrawInfoMap,
                qualifierBoardCount = TournamentDetailUiHelper.getQualifierBoardCountFromRounds(event, allRoundsMatches)
            )

            if (viewPagerRounds.currentItem != selectedRoundIndex) {
                viewPagerRounds.setCurrentItem(selectedRoundIndex, !isInitialRoundSelection)
            }
            isInitialRoundSelection = false
        }
    }

    private fun showPrizeMoneyDialog() {
        val state = viewModel.uiState.value
        val participantGroups = when (state) {
            is TournamentDetailState.Preview -> state.participantGroups
            is TournamentDetailState.Active -> state.participantGroups
            is TournamentDetailState.Review -> state.participantGroups
            else -> emptyList()
        }
        val isParticipantsFrozen = when (state) {
            is TournamentDetailState.Preview -> state.isParticipantsFrozen
            is TournamentDetailState.Active -> state.isParticipantsFrozen
            is TournamentDetailState.Review -> state.isParticipantsFrozen
            else -> false
        }
        val openQualifierSlotsText = when (state) {
            is TournamentDetailState.Preview -> state.openQualifierSlotsText
            is TournamentDetailState.Active -> state.openQualifierSlotsText
            is TournamentDetailState.Review -> state.openQualifierSlotsText
            else -> null
        }
        val matchDistancePreset = when (state) {
            is TournamentDetailState.Preview -> state.matchDistancePreset
            is TournamentDetailState.Active -> state.matchDistancePreset
            is TournamentDetailState.Review -> state.matchDistancePreset
            else -> MatchDistancePreset.DEFAULT
        }
        val totalPrizeFundText = when (state) {
            is TournamentDetailState.Preview -> state.totalPrizeFundText
            is TournamentDetailState.Active -> state.totalPrizeFundText
            is TournamentDetailState.Review -> state.totalPrizeFundText
            else -> null
        }
        TournamentDialogs.showPrizeMoneyDialog(
            context = this,
            prizeMoneyItems = currentPrizeMoneyItems,
            event = currentEvent,
            careerId = careerId,
            participantGroups = participantGroups,
            isParticipantsFrozen = isParticipantsFrozen,
            openQualifierSlotsText = openQualifierSlotsText,
            matchDistancePreset = matchDistancePreset,
            totalPrizeFundText = totalPrizeFundText
        )
    }

    private fun showUserMatchOptionsDialog(matchModel: MatchUiModel) {
        TournamentDialogs.openUserMatchFlow(
            context = this,
            matchModel = matchModel,
            careerId = careerId,
            tournamentId = tournamentId,
            careerName = careerName,
            debugMode = debugMode,
            onSetWinner = { matchId, userWins ->
                viewModel.setUserMatchWinner(matchId, userWins)
            }
        )
    }

    private fun setupQualifierBoardFilterChips(
        event: TournamentEvent,
        allRoundsMatches: List<List<MatchUiModel>>,
        scrollView: HorizontalScrollView,
        chipGroup: ChipGroup,
        onFilterChanged: (filteredRounds: List<List<MatchUiModel>>) -> Unit
    ) {
        val isQualifier = event.isQualifier

        if (!isQualifier || !settingsManager.isBracketViewEnabled) {
            scrollView.visibility = View.GONE
            onFilterChanged(allRoundsMatches)
            return
        }

        scrollView.visibility = View.VISIBLE
        val boardCount = TournamentDetailUiHelper.getQualifierBoardCountFromRounds(event, allRoundsMatches)

        if (selectedBoardFilterIndex == -2) {
            selectedBoardFilterIndex = TournamentDetailUiHelper.findDefaultBoardIndex(allRoundsMatches, boardCount)
        }

        chipGroup.removeAllViews()

        var selectedBoardChip: Chip? = null

        val isAllSelected = (selectedBoardFilterIndex == -1)
        val chipAll = (layoutInflater.inflate(R.layout.item_control_chip, chipGroup, false) as Chip).apply {
            text = getString(R.string.bracket_board_all)
            isCheckable = true
            isChecked = isAllSelected
            UIHelper.styleSelectionChip(this, isAllSelected)
            setOnClickListener {
                selectedBoardFilterIndex = -1
                setupQualifierBoardFilterChips(event, allRoundsMatches, scrollView, chipGroup, onFilterChanged)
            }
        }
        chipGroup.addView(chipAll)
        if (isAllSelected) {
            selectedBoardChip = chipAll
        }

        for (boardIdx in 0 until boardCount) {
            val isBoardSelected = (selectedBoardFilterIndex == boardIdx)
            val chipBoard = (layoutInflater.inflate(R.layout.item_control_chip, chipGroup, false) as Chip).apply {
                text = getString(R.string.bracket_board_format, boardIdx + 1)
                isCheckable = true
                isChecked = isBoardSelected
                UIHelper.styleSelectionChip(this, isBoardSelected)
                setOnClickListener {
                    selectedBoardFilterIndex = boardIdx
                    setupQualifierBoardFilterChips(event, allRoundsMatches, scrollView, chipGroup, onFilterChanged)
                }
            }
            chipGroup.addView(chipBoard)
            if (isBoardSelected) {
                selectedBoardChip = chipBoard
            }
        }

        selectedBoardChip?.let {
            UIHelper.centerViewInHorizontalScroll(scrollView, it)
        }

        val filtered = TournamentDetailUiHelper.filterMatchesForBoard(
            allRoundsMatches = allRoundsMatches,
            boardIndex = selectedBoardFilterIndex,
            boardCount = boardCount
        )
        onFilterChanged(filtered)
    }

    private fun onFocusUserMatchClicked() {
        val state = viewModel.uiState.value
        val availableRounds = when (state) {
            is TournamentDetailState.Active -> state.availableRounds
            is TournamentDetailState.Review -> state.availableRounds
            else -> return
        }
        val allRoundsMatches = when (state) {
            is TournamentDetailState.Active -> state.allRoundsMatches
            is TournamentDetailState.Review -> state.allRoundsMatches
            else -> return
        }
        val availableGroups = when (state) {
            is TournamentDetailState.Active -> state.availableGroups
            is TournamentDetailState.Review -> state.availableGroups
            else -> emptyList()
        }
        val selectedRoundIndex = when (state) {
            is TournamentDetailState.Active -> state.selectedRoundIndex
            is TournamentDetailState.Review -> state.selectedRoundIndex
            else -> return
        }
        val selectedGroupIndex = when (state) {
            is TournamentDetailState.Active -> state.selectedGroupIndex
            is TournamentDetailState.Review -> state.selectedGroupIndex
            else -> 0
        }
        val matches = when (state) {
            is TournamentDetailState.Active -> state.matches
            is TournamentDetailState.Review -> state.matches
            else -> emptyList()
        }

        val currentUserMatchIndex = matches.indexOfFirst { it.isUserMatch }
        if (currentUserMatchIndex != -1) {
            if (settingsManager.isBracketViewEnabled) {
                bracketView.scrollToUserMatch(selectedRoundIndex)
            } else {
                roundPagerAdapter.scrollToMatchInRound(selectedRoundIndex, currentUserMatchIndex)
            }
        } else {
            val targetLocation = TournamentDetailUiHelper.findLastUserMatchLocation(availableRounds, allRoundsMatches, availableGroups) ?: return
            if (settingsManager.isBracketViewEnabled) {
                val event = currentEvent
                if (event != null && event.isQualifier && selectedBoardFilterIndex >= 0) {
                    val boardCount = TournamentDetailUiHelper.getQualifierBoardCountFromRounds(event, allRoundsMatches)
                    val defaultBoard = TournamentDetailUiHelper.findDefaultBoardIndex(allRoundsMatches, boardCount)
                    if (defaultBoard >= 0 && selectedBoardFilterIndex != defaultBoard) {
                        selectedBoardFilterIndex = defaultBoard
                        val availableRoundDisplayNames = when (state) {
                            is TournamentDetailState.Active -> state.availableRoundDisplayNames
                            is TournamentDetailState.Review -> state.availableRoundDisplayNames
                            else -> emptyList()
                        }
                        val roundStatuses = when (state) {
                            is TournamentDetailState.Active -> state.roundStatuses
                            is TournamentDetailState.Review -> List(availableRoundDisplayNames.size) { RoundStatus.COMPLETED }
                            else -> emptyList()
                        }
                        setupQualifierBoardFilterChips(event, allRoundsMatches, scrollBoardPills, chipGroupBoards) { filteredRounds ->
                            bracketView.setRoundHeaders(availableRoundDisplayNames, roundStatuses)
                            bracketView.setRounds(
                                TournamentDetailMapper.orderOpenDrawRoundsForBracket(event, filteredRounds),
                                targetLocation.roundIndex,
                                when (state) {
                                    is TournamentDetailState.Active -> state.grandSlamGroupStandings
                                    is TournamentDetailState.Review -> state.grandSlamGroupStandings
                                    else -> emptyMap()
                                },
                                when (state) {
                                    is TournamentDetailState.Active -> state.prevRoundDisplayName
                                    else -> ""
                                },
                                when (state) {
                                    is TournamentDetailState.Active -> state.openEntrantsGroups
                                    else -> emptyList()
                                },
                                when (state) {
                                    is TournamentDetailState.Active -> state.isOpenDrawInfoVisible
                                    else -> false
                                },
                                when (state) {
                                    is TournamentDetailState.Active -> state.openDrawInfoMap
                                    else -> emptyMap()
                                }
                            )
                        }
                    }
                }
                viewModel.selectRound(targetLocation.roundIndex)
                bracketView.scrollToUserMatch(targetLocation.roundIndex)
            } else {
                if (targetLocation.groupIndex != null && targetLocation.groupIndex != selectedGroupIndex) {
                    viewModel.selectGroup(targetLocation.groupIndex)
                }
                viewModel.selectRound(targetLocation.roundIndex)
                roundPagerAdapter.scrollToMatchInRound(targetLocation.roundIndex, targetLocation.matchIndexInList)
                viewPagerRounds.setCurrentItem(targetLocation.roundIndex, true)
            }
        }
    }

    private fun onToggleBracketViewClicked() {
        selectedBoardFilterIndex = -2
        settingsManager.isBracketViewEnabled = !settingsManager.isBracketViewEnabled
        updateBracketFabIcon()
        renderState(viewModel.uiState.value)
    }

    private fun updateBracketFabIcon() {
        if (settingsManager.isBracketViewEnabled) {
            fabToggleView.setImageResource(R.drawable.ic_view_list)
            fabToggleView.contentDescription = getString(R.string.cd_show_list_view)
        } else {
            fabToggleView.setImageResource(R.drawable.ic_bracket_tree)
            fabToggleView.contentDescription = getString(R.string.cd_show_bracket_view)
        }
    }

    private fun updateFabState(state: TournamentDetailState) {
        when (state) {
            is TournamentDetailState.Active -> {
                layoutFabContainer.visibility = View.VISIBLE
                updateUserMatchFocusFab(state.allRoundsMatches)
            }
            is TournamentDetailState.Review -> {
                layoutFabContainer.visibility = View.VISIBLE
                updateUserMatchFocusFab(state.allRoundsMatches)
            }
            else -> {
                layoutFabContainer.visibility = View.GONE
            }
        }
        updateBracketFabIcon()
    }

    private fun updateUserMatchFocusFab(allRoundsMatches: List<List<MatchUiModel>>) {
        val hasAnyUserMatch = allRoundsMatches.flatten().any { it.isUserMatch || it.match.player1Id == USER_ID || it.match.player2Id == USER_ID }
        fabLocateUser.isEnabled = hasAnyUserMatch
        fabLocateUser.alpha = if (hasAnyUserMatch) 1.0f else 0.38f
    }

    companion object {
        const val EXTRA_TOURNAMENT_ID = "extra_tournament_id"
        const val EXTRA_CAREER_ID = "extra_career_id"
        const val EXTRA_CAREER_NAME = "extra_career_name"
        private const val STATE_SELECTED_BOARD_FILTER_INDEX = "state_selected_board_filter_index"
    }
}
