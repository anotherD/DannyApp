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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.walkon.app.R
import com.walkon.app.data.db.Career
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.model.UserTourCardOutcome
import com.walkon.app.ui.BaseActivity
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.model.EntrantGroupInfo
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.ui.navigation.AppScreen
import com.walkon.app.ui.oom.PlayerDetailDialog
import com.walkon.app.ui.tournament.TournamentDetailUiHelper
import com.walkon.app.ui.tournament.TournamentUiHelper
import kotlinx.coroutines.launch

class SeasonSummaryActivity : BaseActivity() {

    private val viewModel: SeasonSummaryViewModel by viewModels()

    private var careerId: Long = -1L
    private var careerName: String = ""

    private lateinit var tvDefaultHeroTitle: TextView
    private lateinit var tvDefaultHeroSubtitle: TextView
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

        tvDefaultHeroTitle = findViewById(R.id.tvDefaultHeroTitle)
        tvDefaultHeroSubtitle = findViewById(R.id.tvDefaultHeroSubtitle)
        tvDefaultHeroTitle.setText(R.string.season_summary_title)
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
                            UIHelper.bindLoadingOverlay(layoutSeasonSummaryLoadingOverlay, isVisible = true, message = getString(R.string.loading))
                            btnStartNextSeason.isEnabled = false
                            summaryBackPressedCallback.isEnabled = false
                        }
                        is SeasonSummaryUiState.Advancing -> {
                            UIHelper.bindLoadingOverlay(layoutSeasonSummaryLoadingOverlay, isVisible = true, message = getString(R.string.season_summary_advancing_text))
                            btnStartNextSeason.isEnabled = false
                            summaryBackPressedCallback.isEnabled = true
                        }
                        is SeasonSummaryUiState.Ready -> {
                            UIHelper.bindLoadingOverlay(layoutSeasonSummaryLoadingOverlay, isVisible = false)
                            btnStartNextSeason.isEnabled = true
                            summaryBackPressedCallback.isEnabled = false
                            val summary = state.summary
                            if (careerName.isBlank()) {
                                careerName = summary.careerName
                            }
                            setupCareerNavigationToolbar(
                                screen = AppScreen.SEASON_SUMMARY,
                                careerName = careerName,
                                rootViewId = R.id.seasonSummaryMain
                            )

                            tvDefaultHeroSubtitle.text = getString(R.string.season_format, summary.completedSeasonNumber)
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
                                val wc = summary.worldChampion
                                UIHelper.bindSmartPlayerName(
                                    tvSummaryWorldChampion,
                                    PlayerUiInfo(
                                        id = wc.winnerId,
                                        name = wc.winnerName,
                                        countryCode = wc.winnerCountryCode
                                    )
                                )
                                if (wc.winnerId > 0L || wc.winnerId == USER_ID) {
                                    tvSummaryWorldChampion.setOnClickListener {
                                        PlayerDetailDialog.showForCareerPlayer(this@SeasonSummaryActivity, careerId, wc.winnerId)
                                    }
                                } else {
                                    tvSummaryWorldChampion.setOnClickListener(null)
                                }
                            } else {
                                layoutSummaryWorldChampionContainer.visibility = View.GONE
                                tvSummaryWorldChampion.setOnClickListener(null)
                            }

                            if (summary.oomLeader != null) {
                                layoutSummaryOomLeaderContainer.visibility = View.VISIBLE
                                val ol = summary.oomLeader
                                UIHelper.bindSmartPlayerName(
                                    tvSummaryOomLeader,
                                    PlayerUiInfo(
                                        id = ol.winnerId,
                                        name = ol.winnerName,
                                        countryCode = ol.winnerCountryCode
                                    )
                                )
                                if (ol.winnerId > 0L || ol.winnerId == USER_ID) {
                                    tvSummaryOomLeader.setOnClickListener {
                                        PlayerDetailDialog.showForCareerPlayer(this@SeasonSummaryActivity, careerId, ol.winnerId)
                                    }
                                } else {
                                    tvSummaryOomLeader.setOnClickListener(null)
                                }
                                val leaderPrize = getString(R.string.prize_money_format, ol.prizeMoney)
                                val leadFormatted = getString(R.string.prize_money_format, summary.oomLeadOverSecond)
                                tvSummaryOomLeaderSub.text = getString(
                                    R.string.season_summary_oom_leader_sub_format,
                                    leaderPrize,
                                    leadFormatted
                                )
                            } else {
                                layoutSummaryOomLeaderContainer.visibility = View.GONE
                                tvSummaryOomLeader.setOnClickListener(null)
                            }

                            if (summary.topClimber != null) {
                                layoutSummaryTopClimberContainer.visibility = View.VISIBLE
                                val tc = summary.topClimber
                                UIHelper.bindSmartPlayerName(
                                    tvSummaryTopClimber,
                                    PlayerUiInfo(
                                        id = tc.playerId,
                                        name = tc.playerName,
                                        countryCode = tc.countryCode
                                    )
                                )
                                if (tc.playerId > 0L || tc.playerId == USER_ID) {
                                    tvSummaryTopClimber.setOnClickListener {
                                        PlayerDetailDialog.showForCareerPlayer(this@SeasonSummaryActivity, careerId, tc.playerId)
                                    }
                                } else {
                                    tvSummaryTopClimber.setOnClickListener(null)
                                }
                                val climberPrize = getString(R.string.prize_money_format, tc.prizeMoneyDelta)
                                tvSummaryTopClimberSub.text = getString(
                                    R.string.season_summary_top_climber_sub_format,
                                    tc.newRank,
                                    tc.rankDelta,
                                    climberPrize
                                )
                            } else {
                                layoutSummaryTopClimberContainer.visibility = View.GONE
                                tvSummaryTopClimber.setOnClickListener(null)
                            }

                            layoutMajorWinnersList.removeAllViews()
                            if (summary.majorWinners.isEmpty()) {
                                val tvNone = TextView(this@SeasonSummaryActivity).apply {
                                    text = "-"
                                    setTextSize(TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.summary_body_size))
                                    setTextColor(ContextCompat.getColor(this@SeasonSummaryActivity, R.color.text_secondary))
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
                                    if (winnerId > 0L || winnerId == USER_ID) {
                                        tvWinner.setOnClickListener {
                                            PlayerDetailDialog.showForCareerPlayer(this@SeasonSummaryActivity, careerId, winnerId)
                                        }
                                    } else {
                                        tvWinner.setOnClickListener(null)
                                    }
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
                                    context = this@SeasonSummaryActivity,
                                    container = layoutRelegatedPlayersList,
                                    groups = listOf(EntrantGroupInfo("", playerInfos)),
                                    onPlayerClick = { playerId ->
                                        PlayerDetailDialog.showForCareerPlayer(this@SeasonSummaryActivity, careerId, playerId)
                                    }
                                )
                                layoutRelegatedPlayersList.getChildAt(0)?.visibility = View.GONE
                            }
                        }
                        is SeasonSummaryUiState.Completed -> {
                            val intent = Intent(this@SeasonSummaryActivity, QSchoolWinnersActivity::class.java).apply {
                                putExtra(QSchoolWinnersActivity.EXTRA_CAREER_ID, careerId)
                                putExtra(QSchoolWinnersActivity.EXTRA_CAREER_NAME, careerName)
                                putExtra(QSchoolWinnersActivity.EXTRA_QSCHOOL_SEASON_ID, state.newSeasonId)
                            }
                            startActivity(intent)
                            finish()
                        }
                        is SeasonSummaryUiState.Error -> {
                            UIHelper.bindLoadingOverlay(layoutSeasonSummaryLoadingOverlay, isVisible = false)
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
