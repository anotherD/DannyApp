package com.walkon.app.ui.career

import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.walkon.app.R
import com.walkon.app.data.db.Career
import com.walkon.app.domain.model.UserTourCardOutcome
import com.walkon.app.ui.BaseActivity
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.model.EntrantGroupInfo
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.ui.navigation.AppScreen
import com.walkon.app.ui.tournament.TournamentDetailUiHelper
import com.walkon.app.ui.tournament.TournamentUiHelper
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class SeasonSummaryActivity : BaseActivity() {

    private val viewModel: SeasonSummaryViewModel by viewModels()

    private var careerId: Long = -1L
    private var careerName: String = ""

    private lateinit var tvSeasonSummaryHeader: TextView
    private lateinit var tvSummaryUserPlayer: TextView
    private lateinit var tvSummaryOom: TextView
    private lateinit var tvSummaryPtOom: TextView
    private lateinit var tvSummaryPcOom: TextView
    private lateinit var tvSummaryEtOom: TextView
    private lateinit var tvSummaryMatches: TextView
    private lateinit var tvSummaryBestResult: TextView
    private lateinit var tvSummaryHighestPrize: TextView
    private lateinit var tvSummaryTourCard: TextView

    private lateinit var layoutSummaryWorldChampionContainer: View
    private lateinit var tvSummaryWorldChampion: TextView
    private lateinit var layoutSummaryOomLeaderContainer: View
    private lateinit var tvSummaryOomLeader: TextView
    private lateinit var tvSummaryOomLeaderSub: TextView
    private lateinit var layoutSummaryTopClimberContainer: View
    private lateinit var tvSummaryTopClimber: TextView
    private lateinit var tvSummaryTopClimberSub: TextView
    private lateinit var layoutMajorWinnersList: LinearLayout
    private lateinit var tvSummaryRelegatedNone: TextView
    private lateinit var layoutRelegatedPlayersList: LinearLayout

    private lateinit var btnStartNextSeason: Button
    private lateinit var layoutSeasonSummaryLoadingOverlay: View
    private lateinit var tvSeasonSummaryLoadingText: TextView

    override fun buildUpNavigationExtras(parentScreen: AppScreen, intent: Intent) {
        if (parentScreen == AppScreen.CAREER_OVERVIEW) {
            intent.putExtra(EXTRA_CAREER_ID, careerId)
            intent.putExtra(EXTRA_CAREER_NAME, careerName)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_season_summary)

        careerId = intent.getLongExtra(EXTRA_CAREER_ID, -1L)
        careerName = intent.getStringExtra(EXTRA_CAREER_NAME) ?: ""

        setupCareerNavigationToolbar(
            screen = AppScreen.SEASON_SUMMARY,
            careerName = careerName,
            rootViewId = R.id.seasonSummaryMain
        )

        tvSeasonSummaryHeader = findViewById(R.id.tvSeasonSummaryHeader)
        tvSummaryUserPlayer = findViewById(R.id.tvSummaryUserPlayer)
        val viewSummaryOom = findViewById<View>(R.id.layoutSummaryOom)
        tvSummaryOom = bindRankingCell(viewSummaryOom, getString(R.string.oom_tab_oom))

        val viewSummaryPtOom = findViewById<View>(R.id.layoutSummaryPtOom)
        tvSummaryPtOom = bindRankingCell(viewSummaryPtOom, getString(R.string.oom_tab_pt))

        val viewSummaryPcOom = findViewById<View>(R.id.layoutSummaryPcOom)
        tvSummaryPcOom = bindRankingCell(viewSummaryPcOom, getString(R.string.oom_tab_pc))

        val viewSummaryEtOom = findViewById<View>(R.id.layoutSummaryEtOom)
        tvSummaryEtOom = bindRankingCell(viewSummaryEtOom, getString(R.string.oom_tab_et))

        tvSummaryMatches = findViewById(R.id.tvSummaryMatches)
        tvSummaryBestResult = findViewById(R.id.tvSummaryBestResult)
        tvSummaryHighestPrize = findViewById(R.id.tvSummaryHighestPrize)
        tvSummaryTourCard = findViewById(R.id.tvSummaryTourCard)

        layoutSummaryWorldChampionContainer = findViewById(R.id.layoutSummaryWorldChampionContainer)
        tvSummaryWorldChampion = findViewById(R.id.tvSummaryWorldChampion)
        layoutSummaryOomLeaderContainer = findViewById(R.id.layoutSummaryOomLeaderContainer)
        tvSummaryOomLeader = findViewById(R.id.tvSummaryOomLeader)
        tvSummaryOomLeaderSub = findViewById(R.id.tvSummaryOomLeaderSub)
        layoutSummaryTopClimberContainer = findViewById(R.id.layoutSummaryTopClimberContainer)
        tvSummaryTopClimber = findViewById(R.id.tvSummaryTopClimber)
        tvSummaryTopClimberSub = findViewById(R.id.tvSummaryTopClimberSub)
        layoutMajorWinnersList = findViewById(R.id.layoutMajorWinnersList)
        tvSummaryRelegatedNone = findViewById(R.id.tvSummaryRelegatedNone)
        layoutRelegatedPlayersList = findViewById(R.id.layoutRelegatedPlayersList)

        btnStartNextSeason = findViewById(R.id.btnStartNextSeason)
        layoutSeasonSummaryLoadingOverlay = findViewById(R.id.layoutSeasonSummaryLoadingOverlay)
        tvSeasonSummaryLoadingText = findViewById(R.id.tvOverlayMessage)

        val summaryBackPressedCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                // Block back navigation during season advance
            }
        }
        onBackPressedDispatcher.addCallback(this, summaryBackPressedCallback)

        btnStartNextSeason.setOnClickListener {
            val summary = (viewModel.uiState.value as? SeasonSummaryUiState.Ready)?.summary ?: return@setOnClickListener

            val dialogView = layoutInflater.inflate(R.layout.dialog_select_level, null)
            val autoCompleteLevel = dialogView.findViewById<AutoCompleteTextView>(R.id.autoCompleteSelectLevel)
            val btnCareerLevelInfo = dialogView.findViewById<android.widget.ImageView>(R.id.btnCareerLevelInfo)

            val levelValues = (Career.MIN_LEVEL..Career.MAX_LEVEL).toList()
            val levelLabels = levelValues.map { getString(R.string.career_level_format, it) }
            var selectedLevel = summary.currentCareerLevel

            val adapter = ArrayAdapter(this, R.layout.item_dropdown, levelLabels)
            autoCompleteLevel.setAdapter(adapter)
            autoCompleteLevel.setText(getString(R.string.career_level_format, summary.currentCareerLevel), false)
            UIHelper.setupDropdownAutoComplete(autoCompleteLevel)
            autoCompleteLevel.setOnItemClickListener { _, _, position, _ ->
                selectedLevel = levelValues.getOrElse(position) { summary.currentCareerLevel }
            }

            btnCareerLevelInfo.setOnClickListener {
                CareerLevelInfoDialog.show(this, selectedLevel = selectedLevel)
            }

            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.season_summary_level_dialog_title)
                .setMessage(getString(R.string.season_summary_level_dialog_message, summary.currentCareerLevel))
                .setView(dialogView)
                .setPositiveButton(R.string.season_summary_level_dialog_confirm) { _, _ ->
                    val enteredLevelText = autoCompleteLevel.text.toString().trim()
                    val matchedLevelIndex = levelLabels.indexOfFirst { it.equals(enteredLevelText, ignoreCase = true) }
                    val finalLevel = if (matchedLevelIndex >= 0) levelValues[matchedLevelIndex] else selectedLevel
                    viewModel.startNextSeason(careerId, finalLevel)
                }
                .setNegativeButton(R.string.dialog_cancel, null)
                .show()
        }

        viewModel.loadSummary(careerId)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    when (state) {
                        is SeasonSummaryUiState.Loading -> {
                            layoutSeasonSummaryLoadingOverlay.visibility = View.VISIBLE
                            tvSeasonSummaryLoadingText.text = getString(R.string.loading)
                            btnStartNextSeason.isEnabled = false
                            summaryBackPressedCallback.isEnabled = false
                        }
                        is SeasonSummaryUiState.Advancing -> {
                            layoutSeasonSummaryLoadingOverlay.visibility = View.VISIBLE
                            tvSeasonSummaryLoadingText.text = getString(R.string.season_summary_advancing_text)
                            btnStartNextSeason.isEnabled = false
                            summaryBackPressedCallback.isEnabled = true
                        }
                        is SeasonSummaryUiState.Ready -> {
                            layoutSeasonSummaryLoadingOverlay.visibility = View.GONE
                            btnStartNextSeason.isEnabled = true
                            summaryBackPressedCallback.isEnabled = false
                            val summary = state.summary
                            if (careerName.isBlank()) {
                                careerName = summary.careerName
                            }
                            setupCareerNavigationToolbar(
                                screen = AppScreen.SEASON_SUMMARY,
                                careerName = careerName,
                                seasonNumber = summary.completedSeasonNumber,
                                rootViewId = R.id.seasonSummaryMain
                            )

                            tvSeasonSummaryHeader.text = getString(R.string.season_summary_header_format, summary.completedSeasonNumber)
                            btnStartNextSeason.text = getString(R.string.season_summary_start_next_season_format, summary.nextSeasonNumber)

                            UIHelper.formatFlagAndText(tvSummaryUserPlayer, summary.userCountryCode, summary.userName)

                            tvSummaryOom.text = getString(R.string.career_overview_ranking_item_format, getString(R.string.rank_format, summary.oomRank), getString(R.string.prize_money_format, summary.oomPrizeMoney))
                            tvSummaryPtOom.text = getString(R.string.career_overview_ranking_item_format, getString(R.string.rank_format, summary.ptOomRank), getString(R.string.prize_money_format, summary.ptOomPrizeMoney))
                            tvSummaryPcOom.text = getString(R.string.career_overview_ranking_item_format, getString(R.string.rank_format, summary.pcOomRank), getString(R.string.prize_money_format, summary.pcOomPrizeMoney))
                            tvSummaryEtOom.text = getString(R.string.career_overview_ranking_item_format, getString(R.string.rank_format, summary.etOomRank), getString(R.string.prize_money_format, summary.etOomPrizeMoney))

                            tvSummaryMatches.text = getString(
                                R.string.season_summary_matches_value_format,
                                summary.matchesWon,
                                summary.matchesLost,
                                summary.tournamentsPlayed
                            )

                            if (summary.bestRoundTournamentNames.isNotEmpty() && summary.bestReachedRoundKey != null) {
                                val tournamentNames = summary.bestRoundTournamentNames.joinToString(", ")
                                val roundName = TournamentUiHelper.getDisplayRoundName(summary.bestReachedRoundKey, this@SeasonSummaryActivity)
                                tvSummaryBestResult.text = getString(R.string.season_summary_best_result_format, tournamentNames, roundName)
                            } else {
                                tvSummaryBestResult.text = getString(R.string.season_summary_best_result_none)
                            }

                            if (summary.highestPrizeMoney > 0.0) {
                                val prizeFormatted = getString(R.string.prize_money_format, summary.highestPrizeMoney)
                                val tournamentNames = summary.highestPrizeTournamentNames.joinToString(", ")
                                if (summary.highestPrizeRoundKey != null) {
                                    val roundName = TournamentUiHelper.getDisplayRoundName(summary.highestPrizeRoundKey, this@SeasonSummaryActivity)
                                    tvSummaryHighestPrize.text = getString(
                                        R.string.season_summary_highest_prize_format,
                                        prizeFormatted,
                                        tournamentNames,
                                        roundName
                                    )
                                } else {
                                    tvSummaryHighestPrize.text = getString(
                                        R.string.season_summary_highest_prize_multi_format,
                                        prizeFormatted,
                                        tournamentNames
                                    )
                                }
                            } else {
                                tvSummaryHighestPrize.text = getString(R.string.season_summary_best_result_none)
                            }

                            tvSummaryTourCard.text = when (summary.tourCardOutcome) {
                                UserTourCardOutcome.RETAINED_TOP_64 -> getString(R.string.season_summary_tour_card_top64)
                                UserTourCardOutcome.SECOND_YEAR_ACTIVE -> getString(R.string.season_summary_tour_card_second_year)
                                UserTourCardOutcome.LOST_AND_REGAINED_Q_SCHOOL -> getString(R.string.season_summary_tour_card_qschool)
                            }

                            if (summary.worldChampion != null) {
                                layoutSummaryWorldChampionContainer.visibility = View.VISIBLE
                                UIHelper.bindSmartPlayerName(
                                    tvSummaryWorldChampion,
                                    PlayerUiInfo(
                                        id = summary.worldChampion.winnerId,
                                        name = summary.worldChampion.winnerName,
                                        countryCode = summary.worldChampion.winnerCountryCode
                                    )
                                )
                            } else {
                                layoutSummaryWorldChampionContainer.visibility = View.GONE
                            }

                            if (summary.oomLeader != null) {
                                layoutSummaryOomLeaderContainer.visibility = View.VISIBLE
                                UIHelper.bindSmartPlayerName(
                                    tvSummaryOomLeader,
                                    PlayerUiInfo(
                                        id = summary.oomLeader.winnerId,
                                        name = summary.oomLeader.winnerName,
                                        countryCode = summary.oomLeader.winnerCountryCode
                                    )
                                )
                                val leaderPrize = getString(R.string.prize_money_format, summary.oomLeader.prizeMoney)
                                val leadFormatted = getString(R.string.prize_money_format, summary.oomLeadOverSecond)
                                tvSummaryOomLeaderSub.text = getString(
                                    R.string.season_summary_oom_leader_sub_format,
                                    leaderPrize,
                                    leadFormatted
                                )
                            } else {
                                layoutSummaryOomLeaderContainer.visibility = View.GONE
                            }

                            if (summary.topClimber != null) {
                                layoutSummaryTopClimberContainer.visibility = View.VISIBLE
                                UIHelper.bindSmartPlayerName(
                                    tvSummaryTopClimber,
                                    PlayerUiInfo(
                                        id = summary.topClimber.playerId,
                                        name = summary.topClimber.playerName,
                                        countryCode = summary.topClimber.countryCode
                                    )
                                )
                                val climberPrize = getString(R.string.prize_money_format, summary.topClimber.prizeMoneyDelta)
                                tvSummaryTopClimberSub.text = getString(
                                    R.string.season_summary_top_climber_sub_format,
                                    summary.topClimber.newRank,
                                    summary.topClimber.rankDelta,
                                    climberPrize
                                )
                            } else {
                                layoutSummaryTopClimberContainer.visibility = View.GONE
                            }

                            layoutMajorWinnersList.removeAllViews()
                            if (summary.majorWinners.isEmpty()) {
                                val tvNone = TextView(this@SeasonSummaryActivity).apply {
                                    text = "-"
                                    setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.summary_body_size))
                                    setTextColor(ContextCompat.getColor(this@SeasonSummaryActivity, R.color.grau_text_gedaempft))
                                }
                                layoutMajorWinnersList.addView(tvNone)
                            } else {
                                for ((tournamentName, winnerId, winnerName, winnerCountryCode) in summary.majorWinners) {
                                    val rowView = layoutInflater.inflate(R.layout.item_major_winner_row, layoutMajorWinnersList, false)
                                    val tvTour = rowView.findViewById<TextView>(R.id.tvMajorTournamentName)
                                    val tvWinner = rowView.findViewById<TextView>(R.id.tvMajorWinnerName)

                                    tvTour.text = tournamentName
                                    UIHelper.bindSmartPlayerName(
                                        tvWinner,
                                        PlayerUiInfo(
                                            id = winnerId,
                                            name = winnerName,
                                            countryCode = winnerCountryCode
                                        ),
                                        isLeft = true
                                    )
                                    layoutMajorWinnersList.addView(rowView)
                                }
                            }

                            val playerInfos = summary.relegatedPlayers.map { player ->
                                PlayerUiInfo(
                                    id = player.playerId,
                                    name = player.playerName,
                                    countryCode = player.countryCode,
                                    seed = player.oomRank
                                )
                            }
                            if (summary.relegatedPlayers.isEmpty()) {
                                tvSummaryRelegatedNone.visibility = View.VISIBLE
                                layoutRelegatedPlayersList.visibility = View.GONE
                            } else {
                                tvSummaryRelegatedNone.visibility = View.GONE
                                layoutRelegatedPlayersList.visibility = View.VISIBLE
                                TournamentDetailUiHelper.renderOpenDrawEntrants(
                                    this@SeasonSummaryActivity,
                                    layoutRelegatedPlayersList,
                                    listOf(EntrantGroupInfo("", playerInfos))
                                )
                                layoutRelegatedPlayersList.getChildAt(0)?.visibility = View.GONE
                            }
                        }
                        is SeasonSummaryUiState.Completed -> {
                            val intent = Intent(this@SeasonSummaryActivity, CareerDetailActivity::class.java).apply {
                                putExtra(EXTRA_CAREER_ID, careerId)
                                putExtra(EXTRA_CAREER_NAME, careerName)
                                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            }
                            startActivity(intent)
                            finish()
                        }
                        is SeasonSummaryUiState.Error -> {
                            layoutSeasonSummaryLoadingOverlay.visibility = View.GONE
                            btnStartNextSeason.isEnabled = true
                            showMessage(state.message, isError = true)
                        }
                    }
                }
            }
        }
    }

    private fun bindRankingCell(cellView: View, labelText: String): TextView {
        cellView.isClickable = false
        cellView.isFocusable = false
        cellView.background = null
        val padding = resources.getDimensionPixelSize(R.dimen.summary_ranking_cell_padding)
        cellView.setPadding(padding, padding, padding, padding)

        val tvLabel = cellView.findViewById<TextView>(R.id.tvRankingLabel)
        tvLabel.text = labelText
        tvLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.summary_ranking_label_size))

        val tvValue = cellView.findViewById<TextView>(R.id.tvRankingValue)
        tvValue.setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.summary_ranking_value_size))
        return tvValue
    }

    companion object {
        const val EXTRA_CAREER_ID = "extra_career_id"
        const val EXTRA_CAREER_NAME = "extra_career_name"
    }
}
