package com.walkon.app.ui.career

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.walkon.app.R
import com.walkon.app.domain.enums.OrderOfMeritType
import com.walkon.app.domain.model.OrderOfMeritEntry
import com.walkon.app.domain.model.TournamentAdvanceAction
import com.walkon.app.ui.BaseActivity
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.enums.TournamentStatus
import com.walkon.app.ui.model.EntrantGroupInfo
import com.walkon.app.ui.model.TournamentUiModel
import com.walkon.app.ui.navigation.AppScreen
import com.walkon.app.data.db.USER_ID
import com.walkon.app.ui.oom.OrderOfMeritActivity
import com.walkon.app.ui.oom.OrderOfMeritViewModel
import com.walkon.app.ui.oom.PlayerDetailDialog
import com.walkon.app.ui.stats.CareerStatsActivity
import com.walkon.app.ui.tournament.SeasonCalendarActivity
import com.walkon.app.ui.tournament.TournamentCalendarState
import com.walkon.app.ui.tournament.TournamentCalendarViewModel
import com.walkon.app.ui.tournament.TournamentDetailActivity
import com.walkon.app.ui.tournament.TournamentDetailUiHelper
import com.walkon.app.ui.tournament.TournamentDialogs
import com.walkon.app.ui.tournament.TournamentUiHelper
import com.walkon.app.util.DialogHelper
import kotlinx.coroutines.launch

class CareerDetailActivity : BaseActivity() {

    private val careerViewModel: CareerDetailViewModel by viewModels()
    private val calendarViewModel: TournamentCalendarViewModel by viewModels()
    private val oomViewModel: OrderOfMeritViewModel by viewModels()

    private lateinit var layoutCareerSimulatingOverlay: View
    private lateinit var tvCareerSimulationProgress: TextView

    private lateinit var tvCareerOverviewPlayer: TextView
    private lateinit var tvCareerOverviewMeta: TextView
    private lateinit var layoutOverviewRankOom: LinearLayout
    private lateinit var layoutOverviewRankPt: LinearLayout
    private lateinit var layoutOverviewRankPc: LinearLayout
    private lateinit var layoutOverviewRankEt: LinearLayout
    private lateinit var containerActiveTournament: FrameLayout
    private lateinit var tvNoActiveTournament: TextView
    private lateinit var btnEndSeason: Button
    private lateinit var cardShortcutCalendar: MaterialCardView
    private lateinit var cardShortcutStats: MaterialCardView
    private lateinit var cardPlayerOverview: MaterialCardView

    private var careerId: Long = -1L
    private var careerName: String = ""
    private var boundTournamentModel: TournamentUiModel? = null
    private var boundSimulatingTournamentId: Long? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_career_detail)

        careerId = intent.getLongExtra(EXTRA_CAREER_ID, -1L)
        careerName = intent.getStringExtra(EXTRA_CAREER_NAME) ?: ""

        setupNavigationToolbar(
            screen = AppScreen.CAREER_OVERVIEW,
            titleOverride = getString(R.string.loading),
            rootViewId = R.id.careerDetailMain
        )

        layoutCareerSimulatingOverlay = findViewById(R.id.layoutCareerSimulatingOverlay)
        tvCareerSimulationProgress = findViewById(R.id.tvOverlayMessage)

        tvCareerOverviewPlayer = findViewById(R.id.tvCareerOverviewPlayer)
        tvCareerOverviewMeta = findViewById(R.id.tvCareerOverviewMeta)
        layoutOverviewRankOom = findViewById(R.id.layoutOverviewRankOom)
        layoutOverviewRankPt = findViewById(R.id.layoutOverviewRankPt)
        layoutOverviewRankPc = findViewById(R.id.layoutOverviewRankPc)
        layoutOverviewRankEt = findViewById(R.id.layoutOverviewRankEt)

        layoutOverviewRankOom.findViewById<TextView>(R.id.tvRankingLabel).text = getString(R.string.oom_tab_oom)
        layoutOverviewRankPt.findViewById<TextView>(R.id.tvRankingLabel).text = getString(R.string.oom_tab_pt)
        layoutOverviewRankPc.findViewById<TextView>(R.id.tvRankingLabel).text = getString(R.string.oom_tab_pc)
        layoutOverviewRankEt.findViewById<TextView>(R.id.tvRankingLabel).text = getString(R.string.oom_tab_et)

        containerActiveTournament = findViewById(R.id.containerActiveTournament)
        tvNoActiveTournament = findViewById(R.id.tvNoActiveTournament)
        btnEndSeason = findViewById(R.id.btnEndSeason)
        cardShortcutCalendar = findViewById(R.id.cardShortcutCalendar)
        cardShortcutStats = findViewById(R.id.cardShortcutStats)
        cardPlayerOverview = findViewById(R.id.cardPlayerOverview)

        val simulationBackPressedCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                // Block back navigation during active simulation
            }
        }
        onBackPressedDispatcher.addCallback(this, simulationBackPressedCallback)

        layoutOverviewRankOom.setOnClickListener { careerViewModel.requestOpenRanking(OrderOfMeritType.OOM) }
        layoutOverviewRankPt.setOnClickListener { careerViewModel.requestOpenRanking(OrderOfMeritType.PT_OOM) }
        layoutOverviewRankPc.setOnClickListener { careerViewModel.requestOpenRanking(OrderOfMeritType.PC_OOM) }
        layoutOverviewRankEt.setOnClickListener { careerViewModel.requestOpenRanking(OrderOfMeritType.ET_OOM) }
        cardShortcutCalendar.setOnClickListener { careerViewModel.requestOpenCalendar() }
        cardShortcutStats.setOnClickListener { careerViewModel.requestOpenStats() }
        cardPlayerOverview.setOnClickListener {
            if (careerId > 0L) {
                PlayerDetailDialog.showForCareerPlayer(this, careerId, USER_ID)
            }
        }
        btnEndSeason.setOnClickListener {
            val intent = Intent(this, SeasonSummaryActivity::class.java).apply {
                putExtra(SeasonSummaryActivity.EXTRA_CAREER_ID, careerId)
                putExtra(SeasonSummaryActivity.EXTRA_CAREER_NAME, careerName)
            }
            startActivity(intent)
        }

        careerViewModel.loadCareer(careerId)
        calendarViewModel.loadTournaments(careerId)
        oomViewModel.loadOrderOfMerit(careerId)
        if (savedInstanceState == null) {
            checkAndShowQSchoolWinners(intent)
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    careerViewModel.openRankingEvent.collect { type ->
                        val intent = Intent(this@CareerDetailActivity, OrderOfMeritActivity::class.java).apply {
                            putExtra(OrderOfMeritActivity.EXTRA_CAREER_ID, careerId)
                            putExtra(OrderOfMeritActivity.EXTRA_CAREER_NAME, careerName)
                            putExtra(OrderOfMeritActivity.EXTRA_OOM_TYPE, type.name)
                        }
                        startActivity(intent)
                    }
                }
                launch {
                    careerViewModel.openCalendarEvent.collect {
                        val intent = Intent(this@CareerDetailActivity, SeasonCalendarActivity::class.java).apply {
                            putExtra(SeasonCalendarActivity.EXTRA_CAREER_ID, careerId)
                            putExtra(SeasonCalendarActivity.EXTRA_CAREER_NAME, careerName)
                        }
                        startActivity(intent)
                    }
                }
                launch {
                    careerViewModel.openStatsEvent.collect {
                        val intent = Intent(this@CareerDetailActivity, CareerStatsActivity::class.java).apply {
                            putExtra(CareerStatsActivity.EXTRA_CAREER_ID, careerId)
                            putExtra(CareerStatsActivity.EXTRA_CAREER_NAME, careerName)
                        }
                        startActivity(intent)
                    }
                }
                launch {
                    careerViewModel.careerState.collect { state ->
                        when (state) {
                            is CareerDetailState.Success -> {
                                val careerWithProfile = state.careerWithProfile
                                val career = careerWithProfile.career
                                careerName = career.name
                                setupNavigationToolbar(
                                    screen = AppScreen.CAREER_OVERVIEW,
                                    titleOverride = career.name,
                                    rootViewId = R.id.careerDetailMain
                                )

                                val profileText = getString(R.string.career_profile_format, careerWithProfile.profileName)
                                val seasonText = getString(R.string.season_format, career.season)
                                val levelText = getString(R.string.career_level_format, career.level)
                                tvCareerOverviewMeta.text = getString(
                                    R.string.career_overview_meta_full_format,
                                    profileText,
                                    seasonText,
                                    levelText
                                )

                                UIHelper.formatFlagAndText(tvCareerOverviewPlayer, careerWithProfile.countryCode, careerWithProfile.playerName)
                            }
                            is CareerDetailState.Error -> {
                                showMessage(state.message, isError = true)
                            }
                            is CareerDetailState.InvalidId -> {
                                showMessage(getString(R.string.error_invalid_career_id), isError = true)
                            }
                            else -> {}
                        }
                    }
                }
                launch {
                    calendarViewModel.simulationOverlayState.collect { overlayState ->
                        val simulating = overlayState != null
                        simulationBackPressedCallback.isEnabled = simulating
                        UIHelper.bindSimulationOverlay(layoutCareerSimulatingOverlay, overlayState)
                        boundSimulatingTournamentId = if (simulating && boundTournamentModel != null) boundTournamentModel?.tournament?.id else null
                        if (boundTournamentModel != null) {
                            bindActiveTournament(containerActiveTournament, boundTournamentModel!!, boundSimulatingTournamentId)
                        }
                        updateTournamentSectionVisibility()
                    }
                }
                launch {
                    calendarViewModel.uiState.collect { state ->
                        if (state is TournamentCalendarState.Success) {
                            val targetModel = state.tournaments.find { it.status == TournamentStatus.ACTIVE }
                                ?: state.tournaments.find { it.isNextPlanned }
                                ?: state.tournaments.firstOrNull { !it.tournament.isCompleted }

                            if (targetModel != null) {
                                boundTournamentModel = targetModel
                                boundSimulatingTournamentId = if (calendarViewModel.simulationOverlayState.value != null) targetModel.tournament.id else null
                                bindActiveTournament(containerActiveTournament, targetModel, boundSimulatingTournamentId)
                            } else {
                                boundTournamentModel = null
                                boundSimulatingTournamentId = null
                                containerActiveTournament.removeAllViews()
                            }
                        } else {
                            boundTournamentModel = null
                            boundSimulatingTournamentId = null
                            containerActiveTournament.removeAllViews()
                        }
                        updateTournamentSectionVisibility()
                    }
                }
                launch {
                    oomViewModel.oomEntries.collect { entries ->
                        bindRankingEntry(layoutOverviewRankOom, entries)
                    }
                }
                launch {
                    oomViewModel.ptOomEntries.collect { entries ->
                        bindRankingEntry(layoutOverviewRankPt, entries)
                    }
                }
                launch {
                    oomViewModel.pcOomEntries.collect { entries ->
                        bindRankingEntry(layoutOverviewRankPc, entries)
                    }
                }
                launch {
                    oomViewModel.etOomEntries.collect { entries ->
                        bindRankingEntry(layoutOverviewRankEt, entries)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        calendarViewModel.refreshSettings()
        if (careerId > 0L) {
            careerViewModel.loadCareer(careerId)
            oomViewModel.loadOrderOfMerit(careerId)
        }
        val model = boundTournamentModel
        if (model != null) {
            bindActiveTournament(containerActiveTournament, model, boundSimulatingTournamentId)
        }
        updateTournamentSectionVisibility()
    }

    private fun updateTournamentSectionVisibility() {
        val isSimulating = calendarViewModel.simulationOverlayState.value != null
        val calendarState = calendarViewModel.uiState.value

        when {
            calendarState !is TournamentCalendarState.Success -> {
                containerActiveTournament.visibility = View.GONE
                tvNoActiveTournament.visibility = View.GONE
                btnEndSeason.visibility = View.GONE
            }
            boundTournamentModel != null -> {
                containerActiveTournament.visibility = View.VISIBLE
                tvNoActiveTournament.visibility = View.GONE
                btnEndSeason.visibility = View.GONE
            }
            else -> {
                containerActiveTournament.visibility = View.GONE
                tvNoActiveTournament.visibility = View.VISIBLE
                btnEndSeason.visibility = if (isSimulating) View.GONE else View.VISIBLE
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        careerId = intent.getLongExtra(EXTRA_CAREER_ID, careerId)
        careerName = intent.getStringExtra(EXTRA_CAREER_NAME) ?: careerName
        careerViewModel.loadCareer(careerId)
        calendarViewModel.loadTournaments(careerId)
        oomViewModel.loadOrderOfMerit(careerId)
        checkAndShowQSchoolWinners(intent)
    }

    private fun checkAndShowQSchoolWinners(intent: Intent) {
        val qSchoolSeasonId = intent.getLongExtra(EXTRA_QSCHOOL_SEASON_ID, -1L)
        if (qSchoolSeasonId > 0L) {
            intent.removeExtra(EXTRA_QSCHOOL_SEASON_ID)
            lifecycleScope.launch {
                val result = careerViewModel.loadQSchoolWinners(qSchoolSeasonId) ?: return@launch
                val (seasonNumber, winners) = result

                val dialogView = layoutInflater.inflate(R.layout.dialog_qschool_winners, null)
                val tvQSchoolWinnersMessage = dialogView.findViewById<TextView>(R.id.tvQSchoolWinnersMessage)
                val scrollView = dialogView.findViewById<ScrollView>(R.id.scrollQSchoolWinners)
                val container = dialogView.findViewById<LinearLayout>(R.id.layoutQSchoolWinnersContainer)

                UIHelper.attachVerticalEdgeFade(scrollView, R.color.dialog_bg)
                tvQSchoolWinnersMessage.text = getString(R.string.qschool_winners_dialog_message, seasonNumber)

                TournamentDetailUiHelper.renderOpenDrawEntrants(
                    this@CareerDetailActivity,
                    container,
                    listOf(EntrantGroupInfo("", winners))
                )
                container.getChildAt(0)?.visibility = View.GONE

                val dialog = MaterialAlertDialogBuilder(this@CareerDetailActivity)
                    .setTitle(R.string.qschool_winners_dialog_title)
                    .setView(dialogView)
                    .setPositiveButton(R.string.qschool_winners_dialog_continue, null)
                    .setCancelable(false)
                    .create()

                dialog.setOnShowListener {
                    DialogHelper.styleDialogButtons(dialog)
                }
                dialog.show()
                DialogHelper.configureDialogWindow(dialog)
            }
        }
    }

    private fun handleTournamentAdvanceAction(model: TournamentUiModel) {
        val tournamentId = model.tournament.id
        when (model.advanceAction) {
            TournamentAdvanceAction.START_TOURNAMENT -> calendarViewModel.startTournamentAndProgress(tournamentId)
            TournamentAdvanceAction.SIMULATE_CPU -> calendarViewModel.simulateCpuMatches(tournamentId)
            TournamentAdvanceAction.ADVANCE_ROUND,
            TournamentAdvanceAction.FINISH_TOURNAMENT -> calendarViewModel.advanceRound(tournamentId)
            TournamentAdvanceAction.START_USER_MATCH,
            TournamentAdvanceAction.RESUME_USER_MATCH -> {
                val matchModel = model.nextUserMatch ?: return
                TournamentDialogs.openUserMatchFlow(
                    context = this,
                    matchModel = matchModel,
                    careerId = careerId,
                    tournamentId = tournamentId,
                    careerName = careerName,
                    debugMode = debugMode,
                    onSetWinner = { matchId, userWins ->
                        calendarViewModel.setUserMatchWinner(tournamentId, matchId, userWins)
                    }
                )
            }
            null -> Unit
        }
    }

    private fun bindRankingEntry(targetCellView: View, entries: List<OrderOfMeritEntry>) {
        val tvRankingValue = targetCellView.findViewById<TextView>(R.id.tvRankingValue)
        val userEntry = entries.find { entry -> entry.isUser }
        if (userEntry != null) {
            val rankText = getString(R.string.rank_format, userEntry.rank)
            val prizeText = getString(R.string.prize_money_format, userEntry.prizeMoney)
            tvRankingValue.text = getString(R.string.career_overview_ranking_item_format, rankText, prizeText)
        } else {
            tvRankingValue.text = getString(R.string.career_overview_rank_unranked)
        }
    }

    private fun bindActiveTournament(container: FrameLayout, model: TournamentUiModel, simulatingTournamentId: Long?) {
        container.removeAllViews()
        val inflater = LayoutInflater.from(this)
        val itemView = inflater.inflate(R.layout.item_tournament, container, false)

        TournamentUiHelper.bindTournamentTile(
            itemView = itemView,
            model = model,
            onTournamentClick = { uiModel ->
                val intent = Intent(this, TournamentDetailActivity::class.java).apply {
                    putExtra(TournamentDetailActivity.EXTRA_TOURNAMENT_ID, uiModel.tournament.id)
                    putExtra(TournamentDetailActivity.EXTRA_CAREER_ID, careerId)
                    putExtra(TournamentDetailActivity.EXTRA_CAREER_NAME, careerName)
                }
                startActivity(intent)
            },
            onSimulateCompleteClick = { uiModel ->
                lifecycleScope.launch {
                    calendarViewModel.simulateUpToTournament(uiModel.tournament.id)
                }
            },
            simulatingTournamentId = simulatingTournamentId,
            onAdvanceActionClick = { tournamentModel ->
                handleTournamentAdvanceAction(tournamentModel)
            },
            onInfoClick = { tournamentModel ->
                TournamentDialogs.showTournamentInfoDialog(this, tournamentModel.tournament.id, careerId)
            }
        )

        container.addView(itemView)
    }

    companion object {
        const val EXTRA_CAREER_ID = "extra_career_id"
        const val EXTRA_CAREER_NAME = "extra_career_name"
        const val EXTRA_QSCHOOL_SEASON_ID = "extra_qschool_season_id"
    }
}
