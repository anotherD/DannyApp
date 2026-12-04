package com.danny.dannyapp.ui.match

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.danny.dannyapp.R
import com.danny.dannyapp.data.db.USER_ID
import com.danny.dannyapp.domain.enums.MatchFormatType
import com.danny.dannyapp.domain.enums.MatchDistancePreset
import com.danny.dannyapp.domain.enums.TournamentEvent
import com.danny.dannyapp.ui.BaseActivity
import com.danny.dannyapp.ui.UIHelper
import com.danny.dannyapp.ui.model.PlayerUiInfo
import com.danny.dannyapp.ui.navigation.AppScreen
import com.danny.dannyapp.ui.tournament.TournamentDetailActivity
import kotlinx.coroutines.launch

class LiveMatchActivity : BaseActivity() {

    companion object {
        const val EXTRA_MATCH_ID = "extra_match_id"
        const val EXTRA_CAREER_ID = "extra_career_id"
        const val EXTRA_TOURNAMENT_ID = "extra_tournament_id"
        const val EXTRA_CAREER_NAME = "extra_career_name"
        private const val TOOLBAR_AUTO_HIDE_DELAY_MS = 4000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private var hideToolbarRunnable: Runnable? = null
    private var startY = 0f
    private var startX = 0f
    private var isTrackingSwipe = false

    private var matchId: Long = -1L
    private var careerId: Long = -1L
    private var tournamentId: Long = -1L
    private var careerName: String = ""

    override fun buildUpNavigationExtras(parentScreen: AppScreen, intent: Intent) {
        if (parentScreen == AppScreen.TOURNAMENT_DETAIL) {
            intent.putExtra(TournamentDetailActivity.EXTRA_TOURNAMENT_ID, tournamentId)
            intent.putExtra(TournamentDetailActivity.EXTRA_CAREER_ID, careerId)
            intent.putExtra(TournamentDetailActivity.EXTRA_CAREER_NAME, careerName)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_live_match)

        matchId = intent.getLongExtra(EXTRA_MATCH_ID, -1L)
        careerId = intent.getLongExtra(EXTRA_CAREER_ID, -1L)
        tournamentId = intent.getLongExtra(EXTRA_TOURNAMENT_ID, -1L)
        careerName = intent.getStringExtra(EXTRA_CAREER_NAME) ?: ""

        require(matchId > 0L) { "Fail-Fast: Ungültige matchId $matchId" }
        require(careerId > 0L) { "Fail-Fast: Ungültige careerId $careerId" }

        setupNavigationToolbar(
            screen = AppScreen.LIVE_MATCH,
            titleOverride = getString(R.string.live_match_title)
        )

        toolbar?.post {
            toolbar?.translationY = -toolbar!!.height.toFloat()
        }

        setupDummyData()
        loadMatchData(matchId, careerId)
    }

    private fun setupDummyData() {
        // Dummy Scores
        findViewById<TextView>(R.id.tvPlayer1Score).text = "24"
        findViewById<TextView>(R.id.tvPlayer2Score).text = "66"

        // Dummy Header Names with UIHelper
        val tvP1Name = findViewById<TextView>(R.id.tvPlayer1Name)
        val tvP2Name = findViewById<TextView>(R.id.tvPlayer2Name)
        val dummyP1 = PlayerUiInfo(name = "Luke Littler", countryCode = "ENG", seed = 1)
        val dummyP2 = PlayerUiInfo(name = "Luke Humphries", countryCode = "ENG", seed = 2)
        UIHelper.bindSmartPlayerName(tvP1Name, dummyP1, isLeft = true)
        UIHelper.bindSmartPlayerName(tvP2Name, dummyP2, isLeft = false)

        // Dummy Legs & Sets
        findViewById<TextView>(R.id.tvLegsLeft).text = "2"
        findViewById<TextView>(R.id.tvLegsRight).text = "2"
        findViewById<TextView>(R.id.tvSetsLeft).text = "1"
        findViewById<TextView>(R.id.tvSetsRight).text = "1"

        // Dummy Stats
        findViewById<TextView>(R.id.tvAverageLeft).text = "51.70"
        findViewById<TextView>(R.id.tvAverageRight).text = "51.70"
        findViewById<TextView>(R.id.tvFirst9Left).text = "65.07"
        findViewById<TextView>(R.id.tvFirst9Right).text = "65.07"
        findViewById<TextView>(R.id.tvCheckoutLeft).text = "3/16"
        findViewById<TextView>(R.id.tvCheckoutPercentLeft).text = "19%"
        findViewById<TextView>(R.id.tvCheckoutRight).text = "1/12"
        findViewById<TextView>(R.id.tvCheckoutPercentRight).text = "8%"

        // Dummy 3 Darts Cards
        findViewById<TextView>(R.id.tvDart1Score).text = "60"
        findViewById<TextView>(R.id.tvDart1Sector).text = "T20"
        findViewById<TextView>(R.id.tvDart2Score).text = "60"
        findViewById<TextView>(R.id.tvDart2Sector).text = "T20"
        findViewById<TextView>(R.id.tvDart3Score).text = "57"
        findViewById<TextView>(R.id.tvDart3Sector).text = "T19"

        // Dummy Dartboard Hits (T20, T20, T19)
        val hits = listOf(
            DartHitPoint(0.01f, -0.60f),  // T20
            DartHitPoint(-0.02f, -0.59f), // T20
            DartHitPoint(-0.18f, 0.57f)   // T19
        )
        val dartboardView = findViewById<DartboardView>(R.id.dartboardView)
        dartboardView?.setDarts(hits)

        findViewById<DartZoomView>(R.id.zoomDart1)?.setDartHit(hits.getOrNull(0))
        findViewById<DartZoomView>(R.id.zoomDart2)?.setDartHit(hits.getOrNull(1))
        findViewById<DartZoomView>(R.id.zoomDart3)?.setDartHit(hits.getOrNull(2))

        // Dummy Throw History
        val dummyHistoryLeft = listOf(
            LegHistoryItem(3, "140"),
            LegHistoryItem(6, "100"),
            LegHistoryItem(9, "180"),
            LegHistoryItem(12, "57")
        )
        val dummyHistoryRight = listOf(
            LegHistoryItem(3, "100"),
            LegHistoryItem(6, "140"),
            LegHistoryItem(9, "60"),
            LegHistoryItem(12, "100"),
            LegHistoryItem(15, "35")
        )

        val rvLeft = findViewById<RecyclerView>(R.id.rvHistoryLeft)
        rvLeft.layoutManager = LinearLayoutManager(this)
        rvLeft.adapter = LegHistoryAdapter(dummyHistoryLeft, isRightSide = false)

        val rvRight = findViewById<RecyclerView>(R.id.rvHistoryRight)
        rvRight.layoutManager = LinearLayoutManager(this)
        rvRight.adapter = LegHistoryAdapter(dummyHistoryRight, isRightSide = true)
    }

    private fun loadMatchData(matchId: Long, careerId: Long) {
        lifecycleScope.launch {
            try {
                val match = appContainer.tournamentRepository.getMatchById(matchId)
                tournamentId = match.tournamentId
                val tournament = appContainer.tournamentRepository.getTournamentById(tournamentId)
                val careerWithProfile = appContainer.careerRepository.getCareerById(careerId)

                val event = TournamentEvent.valueOf(tournament.type)
                val preset = MatchDistancePreset.fromName(careerWithProfile.career.matchDistancePreset)
                val matchDistance = event.getMatchDistanceByRoundKey(match.round, preset)
                val isLegOnly = (matchDistance.format == MatchFormatType.LEGS)

                val layoutSetsLeft = findViewById<View>(R.id.layoutSetsLeft)
                val layoutSetsRight = findViewById<View>(R.id.layoutSetsRight)
                val visibility = if (isLegOnly) View.GONE else View.VISIBLE
                layoutSetsLeft.visibility = visibility
                layoutSetsRight.visibility = visibility

                // Players info
                val p1Ui = if (match.player1Id == USER_ID) {
                    UIHelper.createUserPlayerUiInfo(careerWithProfile)
                } else if (match.player1Id > 0L) {
                    val p = appContainer.playerRepository.getPlayerById(match.player1Id)
                    UIHelper.createCpuPlayerUiInfo(match.player1Id, p)
                } else null

                val p2Ui = if (match.player2Id == USER_ID) {
                    UIHelper.createUserPlayerUiInfo(careerWithProfile)
                } else if (match.player2Id > 0L) {
                    val p = appContainer.playerRepository.getPlayerById(match.player2Id)
                    UIHelper.createCpuPlayerUiInfo(match.player2Id, p)
                } else null

                val tvP1Name = findViewById<TextView>(R.id.tvPlayer1Name)
                val tvP2Name = findViewById<TextView>(R.id.tvPlayer2Name)

                if (p1Ui != null) {
                    UIHelper.bindSmartPlayerName(tvP1Name, p1Ui, isLeft = true)
                }
                if (p2Ui != null) {
                    UIHelper.bindSmartPlayerName(tvP2Name, p2Ui, isLeft = false)
                }
            } catch (e: Exception) {
                appContainer.reportError("Laden der Live-Match-Daten", e)
            }
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val tb = toolbar
        val topSwipeThresholdPx = 200f * resources.displayMetrics.density
        val minSwipeDistancePx = 30f * resources.displayMetrics.density

        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                startY = ev.y
                startX = ev.x
                if (tb != null && tb.visibility == View.VISIBLE) {
                    resetHideToolbarTimer()
                    val location = IntArray(2)
                    tb.getLocationOnScreen(location)
                    val toolbarBottomOnScreen = location[1] + tb.height
                    if (ev.rawY > toolbarBottomOnScreen) {
                        hideToolbarAnimated()
                    }
                } else if (ev.y <= topSwipeThresholdPx) {
                    isTrackingSwipe = true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val deltaY = ev.y - startY
                val deltaX = Math.abs(ev.x - startX)
                if (isTrackingSwipe && deltaY > minSwipeDistancePx && deltaY > deltaX) {
                    isTrackingSwipe = false
                    showToolbarAnimated()
                } else if (tb != null && tb.visibility == View.VISIBLE && deltaY < -minSwipeDistancePx && Math.abs(deltaY) > deltaX) {
                    hideToolbarAnimated()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isTrackingSwipe = false
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun showToolbarAnimated() {
        val tb = toolbar ?: return
        handler.removeCallbacks(hideToolbarRunnable ?: Runnable {})
        if (tb.visibility != View.VISIBLE) {
            tb.visibility = View.VISIBLE
            tb.translationY = -tb.height.toFloat().coerceAtLeast(100f)
            tb.animate()
                .translationY(0f)
                .setDuration(250)
                .withEndAction {
                    resetHideToolbarTimer()
                }
                .start()
        } else {
            resetHideToolbarTimer()
        }
    }

    private fun hideToolbarAnimated() {
        val tb = toolbar ?: return
        handler.removeCallbacks(hideToolbarRunnable ?: Runnable {})
        if (tb.visibility == View.VISIBLE) {
            tb.animate()
                .translationY(-tb.height.toFloat().coerceAtLeast(100f))
                .setDuration(250)
                .withEndAction {
                    tb.visibility = View.GONE
                }
                .start()
        }
    }

    private fun resetHideToolbarTimer() {
        handler.removeCallbacks(hideToolbarRunnable ?: Runnable {})
        hideToolbarRunnable = Runnable { hideToolbarAnimated() }
        handler.postDelayed(hideToolbarRunnable!!, TOOLBAR_AUTO_HIDE_DELAY_MS)
    }

    override fun onResume() {
        super.onResume()
        findViewById<DartboardView>(R.id.dartboardView)?.invalidate()
        findViewById<DartZoomView>(R.id.zoomDart1)?.invalidate()
        findViewById<DartZoomView>(R.id.zoomDart2)?.invalidate()
        findViewById<DartZoomView>(R.id.zoomDart3)?.invalidate()
    }

    override fun onDestroy() {
        hideToolbarRunnable?.let { handler.removeCallbacks(it) }
        super.onDestroy()
    }
}
