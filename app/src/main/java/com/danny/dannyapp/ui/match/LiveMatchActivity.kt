package com.danny.dannyapp.ui.match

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
import com.danny.dannyapp.domain.enums.TournamentEvent
import com.danny.dannyapp.ui.BaseActivity
import com.danny.dannyapp.ui.UIHelper
import com.danny.dannyapp.ui.navigation.AppScreen
import kotlinx.coroutines.launch

class LiveMatchActivity : BaseActivity() {

    companion object {
        const val EXTRA_MATCH_ID = "extra_match_id"
        const val EXTRA_CAREER_ID = "extra_career_id"
        private const val TOOLBAR_AUTO_HIDE_DELAY_MS = 4000L
    }

    private val handler = Handler(Looper.getMainLooper())
    private var hideToolbarRunnable: Runnable? = null
    private var startY = 0f
    private var startX = 0f
    private var isTrackingSwipe = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_live_match)

        val matchId = intent.getLongExtra(EXTRA_MATCH_ID, -1L)
        val careerId = intent.getLongExtra(EXTRA_CAREER_ID, -1L)
        require(matchId > 0L) { "Fail-Fast: Ungültige matchId $matchId" }
        require(careerId > 0L) { "Fail-Fast: Ungültige careerId $careerId" }

        setupNavigationToolbar(
            screen = AppScreen.LIVE_MATCH,
            titleOverride = getString(R.string.live_match_title)
        )

        setupDummyData()
        loadMatchData(matchId, careerId)
    }

    private fun setupDummyData() {
        // Dummy Scores
        findViewById<TextView>(R.id.tvPlayer1Score).text = "24"
        findViewById<TextView>(R.id.tvPlayer2Score).text = "66"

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
        findViewById<TextView>(R.id.tvCheckoutRight).text = "19%"

        // Dummy 3 Darts
        findViewById<TextView>(R.id.tvDart1Score).text = "60"
        findViewById<TextView>(R.id.tvDart1Sector).text = "T20"
        findViewById<TextView>(R.id.tvDart2Score).text = "60"
        findViewById<TextView>(R.id.tvDart2Sector).text = "T20"
        findViewById<TextView>(R.id.tvDart3Score).text = "57"
        findViewById<TextView>(R.id.tvDart3Sector).text = "T19"

        // Dummy Throw History
        val dummyHistoryLeft = listOf(
            LegHistoryItem(1, "140"),
            LegHistoryItem(2, "100"),
            LegHistoryItem(3, "180"),
            LegHistoryItem(4, "57")
        )
        val dummyHistoryRight = listOf(
            LegHistoryItem(1, "100"),
            LegHistoryItem(2, "140"),
            LegHistoryItem(3, "60"),
            LegHistoryItem(4, "100"),
            LegHistoryItem(5, "35")
        )

        val rvLeft = findViewById<RecyclerView>(R.id.rvHistoryLeft)
        rvLeft.layoutManager = LinearLayoutManager(this)
        rvLeft.adapter = LegHistoryAdapter(dummyHistoryLeft)

        val rvRight = findViewById<RecyclerView>(R.id.rvHistoryRight)
        rvRight.layoutManager = LinearLayoutManager(this)
        rvRight.adapter = LegHistoryAdapter(dummyHistoryRight)
    }

    private fun loadMatchData(matchId: Long, careerId: Long) {
        lifecycleScope.launch {
            try {
                val match = appContainer.tournamentRepository.getMatchById(matchId)
                val tournament = appContainer.tournamentRepository.getTournamentById(match.tournamentId)
                val careerWithProfile = appContainer.careerRepository.getCareerById(careerId)

                val event = TournamentEvent.valueOf(tournament.type)
                val matchDistance = event.getMatchDistanceByRoundKey(match.round)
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
                    UIHelper.formatFlagAndText(tvP1Name, p1Ui.countryCode ?: "", p1Ui.name)
                }
                if (p2Ui != null) {
                    UIHelper.formatFlagAndText(tvP2Name, p2Ui.countryCode ?: "", p2Ui.name)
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

    override fun onDestroy() {
        hideToolbarRunnable?.let { handler.removeCallbacks(it) }
        super.onDestroy()
    }
}
