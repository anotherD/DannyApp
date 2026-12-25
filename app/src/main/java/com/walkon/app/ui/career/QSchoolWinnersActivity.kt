package com.walkon.app.ui.career

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.walkon.app.R
import com.walkon.app.ui.BaseActivity
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.model.EntrantGroupInfo
import com.walkon.app.ui.navigation.AppScreen
import com.walkon.app.ui.oom.PlayerDetailDialog
import com.walkon.app.ui.tournament.TournamentDetailUiHelper
import kotlinx.coroutines.launch

class QSchoolWinnersActivity : BaseActivity() {

    private val careerViewModel: CareerDetailViewModel by viewModels()

    private var careerId: Long = -1L
    private var careerName: String = ""
    private var seasonId: Long = -1L

    private lateinit var tvDefaultHeroTitle: TextView
    private lateinit var tvDefaultHeroSubtitle: TextView
    private lateinit var tvQSchoolWinnersMessage: TextView
    private lateinit var layoutQSchoolWinnersContainer: LinearLayout
    private lateinit var btnContinueToCareer: Button
    private lateinit var layoutQSchoolWinnersLoadingOverlay: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_qschool_winners)

        careerId = intent.getLongExtra(EXTRA_CAREER_ID, -1L)
        careerName = intent.getStringExtra(EXTRA_CAREER_NAME) ?: ""
        seasonId = intent.getLongExtra(EXTRA_QSCHOOL_SEASON_ID, -1L)

        require(careerId > 0L) { "Ungültige Karriere-ID: $careerId" }
        require(seasonId > 0L) { "Ungültige Saison-ID: $seasonId" }

        setupCareerNavigationToolbar(
            screen = AppScreen.Q_SCHOOL_WINNERS,
            careerName = careerName,
            rootViewId = R.id.qSchoolWinnersMain,
        )

        tvDefaultHeroTitle = findViewById(R.id.tvDefaultHeroTitle)
        tvDefaultHeroSubtitle = findViewById(R.id.tvDefaultHeroSubtitle)
        tvDefaultHeroTitle.setText(R.string.nav_qschool_title)

        tvQSchoolWinnersMessage = findViewById(R.id.tvQSchoolWinnersMessage)
        layoutQSchoolWinnersContainer = findViewById(R.id.layoutQSchoolWinnersContainer)
        btnContinueToCareer = findViewById(R.id.btnContinueToCareer)
        layoutQSchoolWinnersLoadingOverlay = findViewById(R.id.layoutQSchoolWinnersLoadingOverlay)

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(enabled = true) {
                override fun handleOnBackPressed() {
                    navigateToCareerOverview()
                }
            },
        )

        btnContinueToCareer.setOnClickListener {
            navigateToCareerOverview()
        }

        careerViewModel.loadCareer(careerId)
        loadWinners()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                careerViewModel.careerState.collect { state ->
                    if (state is CareerDetailState.Success) {
                        val career = state.careerWithProfile.career
                        if (careerName.isBlank()) {
                            careerName = career.name
                        }
                        setupCareerNavigationToolbar(
                            screen = AppScreen.Q_SCHOOL_WINNERS,
                            careerName = careerName,
                            rootViewId = R.id.qSchoolWinnersMain
                        )
                    }
                }
            }
        }
    }

    private fun loadWinners() {
        UIHelper.bindLoadingOverlay(
            overlayView = layoutQSchoolWinnersLoadingOverlay,
            isVisible = true,
            message = getString(R.string.loading),
        )
        btnContinueToCareer.isEnabled = false

        lifecycleScope.launch {
            val result = careerViewModel.loadQSchoolWinners(seasonId)
            UIHelper.bindLoadingOverlay(
                overlayView = layoutQSchoolWinnersLoadingOverlay,
                isVisible = false,
            )
            btnContinueToCareer.isEnabled = true

            if (result != null) {
                val (seasonNumber, winners) = result
                tvDefaultHeroSubtitle.text = getString(R.string.season_format, seasonNumber)
                tvQSchoolWinnersMessage.text = getString(R.string.qschool_winners_message, seasonNumber, seasonNumber+1)
                TournamentDetailUiHelper.renderOpenDrawEntrants(
                    context = this@QSchoolWinnersActivity,
                    container = layoutQSchoolWinnersContainer,
                    groups = listOf(EntrantGroupInfo("", winners)),
                ) { playerId ->
                    PlayerDetailDialog.showForCareerPlayer(this@QSchoolWinnersActivity, careerId, playerId)
                }
                layoutQSchoolWinnersContainer.getChildAt(0)?.visibility = View.GONE
            }
        }
    }

    private fun navigateToCareerOverview() {
        val intent = Intent(this, CareerDetailActivity::class.java).apply {
            putExtra(CareerDetailActivity.EXTRA_CAREER_ID, careerId)
            putExtra(CareerDetailActivity.EXTRA_CAREER_NAME, careerName)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
        finish()
    }

    companion object {
        const val EXTRA_CAREER_ID = "extra_career_id"
        const val EXTRA_CAREER_NAME = "extra_career_name"
        const val EXTRA_QSCHOOL_SEASON_ID = "extra_qschool_season_id"
    }
}
