package com.walkon.app.ui.match

import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.core.animation.doOnEnd
import androidx.core.content.ContextCompat
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.transition.TransitionManager
import com.walkon.app.R
import com.walkon.app.data.ScoliaConnectionState
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.MatchFormatType
import com.walkon.app.domain.match.MatchPhase
import com.walkon.app.domain.match.MatchState
import com.google.android.material.card.MaterialCardView
import com.walkon.app.ui.BaseActivity
import com.walkon.app.ui.CardStyleHelper
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.navigation.AppScreen
import com.walkon.app.ui.tournament.TournamentDetailActivity
import com.walkon.app.util.DialogHelper
import kotlinx.coroutines.launch
import java.util.Locale

class LiveMatchActivity : BaseActivity() {

    companion object {
        const val EXTRA_MATCH_ID = "extra_match_id"
        const val EXTRA_CAREER_ID = "extra_career_id"
        const val EXTRA_TOURNAMENT_ID = "extra_tournament_id"
        const val EXTRA_CAREER_NAME = "extra_career_name"
        private const val TOOLBAR_AUTO_HIDE_DELAY_MS = 4000L
    }

    private val viewModel: LiveMatchViewModel by viewModels()

    private val handler = Handler(Looper.getMainLooper())
    private var hideToolbarRunnable: Runnable? = null
    private var startY = 0f
    private var startX = 0f
    private var isTrackingSwipe = false

    private var matchId: Long = -1L
    private var careerId: Long = -1L
    private var tournamentId: Long = -1L
    private var careerName: String = ""
    private var overlayZoomAnimator: ValueAnimator? = null
    private var turnArrowAnimator: ValueAnimator? = null
    private var previousActivePlayerId: Long = -1L
    private lateinit var historyLeftAdapter: LegHistoryAdapter
    private lateinit var historyRightAdapter: LegHistoryAdapter
    private var isSyncingHistoryScroll = false
    private var previousHistoryRoundCount = 0

    private var activeScoliaWarningDialog: androidx.appcompat.app.AlertDialog? = null
    private var previousScoliaState: ScoliaConnectionState? = null
    private var userIgnoredScoliaWarning = false
    private lateinit var scoliaSoundPlayer: ScoliaSoundPlayer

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

        scoliaSoundPlayer = ScoliaSoundPlayer(this)
        setupStatRowLabels()
        setupHistoryRecyclerViews()
        setupInputListeners()
        observeViewModel()

        viewModel.initializeMatch(matchId, careerId)
    }

    private fun setupStatRowLabels() {
        bindStatRowLabel(R.id.statRowAverageLeft, R.string.live_match_average_label)
        bindStatRowLabel(R.id.statRowAverageRight, R.string.live_match_average_label)

        bindStatRowLabel(R.id.statRowScoringLeft, R.string.live_match_scoring_label)
        bindStatRowLabel(R.id.statRowScoringRight, R.string.live_match_scoring_label)

        bindStatRowLabel(R.id.statRowCheckoutLeft, R.string.live_match_checkout_label)
        bindStatRowLabel(R.id.statRowCheckoutRight, R.string.live_match_checkout_label)

        bindStatRowLabel(R.id.statRowCheckoutPercentLeft, R.string.live_match_checkout_percent_label)
        bindStatRowLabel(R.id.statRowCheckoutPercentRight, R.string.live_match_checkout_percent_label)
    }

    private fun bindStatRowLabel(rowId: Int, labelRes: Int) {
        findViewById<View>(rowId).findViewById<TextView>(R.id.tvLiveMatchStatLabel).setText(labelRes)
    }

    private fun updateStatRowValue(rowId: Int, value: String) {
        findViewById<View>(rowId).findViewById<TextView>(R.id.tvLiveMatchStatValue).text = value
    }

    private fun setupHistoryRecyclerViews() {
        val rvHistoryLeft = findViewById<RecyclerView>(R.id.rvHistoryLeft)
        val rvHistoryRight = findViewById<RecyclerView>(R.id.rvHistoryRight)

        rvHistoryLeft.layoutManager = LinearLayoutManager(this)
        rvHistoryRight.layoutManager = LinearLayoutManager(this)

        historyLeftAdapter = LegHistoryAdapter(emptyList(), isRightSide = false)
        historyRightAdapter = LegHistoryAdapter(emptyList(), isRightSide = true)

        rvHistoryLeft.adapter = historyLeftAdapter
        rvHistoryRight.adapter = historyRightAdapter

        rvHistoryLeft.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy != 0 && !isSyncingHistoryScroll) {
                    isSyncingHistoryScroll = true
                    rvHistoryRight.scrollBy(0, dy)
                    isSyncingHistoryScroll = false
                }
            }
        })

        rvHistoryRight.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy != 0 && !isSyncingHistoryScroll) {
                    isSyncingHistoryScroll = true
                    rvHistoryLeft.scrollBy(0, dy)
                    isSyncingHistoryScroll = false
                }
            }
        })
    }

    private fun setupInputListeners() {
        findViewById<MaterialCardView>(R.id.cardDart1).setOnClickListener { viewModel.onDartCardClicked(0) }
        findViewById<MaterialCardView>(R.id.cardDart2).setOnClickListener { viewModel.onDartCardClicked(1) }
        findViewById<MaterialCardView>(R.id.cardDart3).setOnClickListener { viewModel.onDartCardClicked(2) }
        findViewById<View>(R.id.dartboardView).setOnClickListener {
            viewModel.openDartInputFromBoard()
        }

        findViewById<View>(R.id.btnCloseDartInput).setOnClickListener { viewModel.closeDartInput() }
        findViewById<View>(R.id.layoutDartInputOverlay).setOnClickListener { viewModel.closeDartInput() }
        findViewById<View>(R.id.inputDartboardView).setOnClickListener { /* no-op */ }

        findViewById<InputDartboardView>(R.id.inputDartboardView).onDartSelected = { result ->
            viewModel.onDartSelected(result)
        }

        findViewById<View>(R.id.btnTurnDone).setOnClickListener {
            viewModel.requestCompleteTurn()
        }
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.player1Ui.collect { _ ->
                        updatePlayerNames()
                    }
                }
                launch {
                    viewModel.player2Ui.collect { _ ->
                        updatePlayerNames()
                    }
                }
                launch {
                    viewModel.matchEngine.state.collect { matchState ->
                        renderMatchState(matchState)
                    }
                }
                launch {
                    viewModel.currentTurnDarts.collect { darts ->
                        updateDartCardsUi(darts, viewModel.activeDartInputIndex.value)
                        updateTurnDoneButton(darts, viewModel.matchEngine.state.value)
                        updateHeaderScores()
                    }
                }
                launch {
                    viewModel.checkoutSuggestions.collect { _ ->
                        updateDartCardsUi(viewModel.currentTurnDarts.value, viewModel.activeDartInputIndex.value)
                    }
                }
                launch {
                    viewModel.checkoutAltSuggestions.collect { _ ->
                        updateDartCardsUi(viewModel.currentTurnDarts.value, viewModel.activeDartInputIndex.value)
                    }
                }
                launch {
                    viewModel.debugCheckoutCircles.collect { circles ->
                        findViewById<DartboardView>(R.id.dartboardView)?.setDebugCheckoutCircles(circles)
                        findViewById<InputDartboardView>(R.id.inputDartboardView)?.setDebugCheckoutCircles(circles)
                    }
                }
                launch {
                    viewModel.isBullOffOverlayVisible.collect { isBullOffVisible ->
                        val inputDartboardView = findViewById<InputDartboardView>(R.id.inputDartboardView)
                        inputDartboardView.isBullOffMode = isBullOffVisible

                        val btnCloseInput = findViewById<View>(R.id.btnCloseDartInput)
                        if (isBullOffVisible) {
                            btnCloseInput.visibility = View.GONE
                        } else {
                            btnCloseInput.visibility = View.VISIBLE
                        }

                        val shouldShow = isBullOffVisible || viewModel.activeDartInputIndex.value != null
                        updateInputOverlayVisibility(shouldShow)
                    }
                }
                launch {
                    viewModel.activeDartInputIndex.collect { activeIndex ->
                        updateDartCardsUi(viewModel.currentTurnDarts.value, activeIndex)
                        val shouldShow = viewModel.isBullOffOverlayVisible.value || activeIndex != null
                        updateInputOverlayVisibility(shouldShow)
                    }
                }
                launch {
                    viewModel.bullOffRounds.collect { rounds ->
                        renderBullOffRounds(rounds)
                    }
                }
                launch {
                    viewModel.isBotTurnActive.collect { isBotActive ->
                        findViewById<MaterialCardView>(R.id.cardDart1).isEnabled = !isBotActive
                        findViewById<MaterialCardView>(R.id.cardDart2).isEnabled = !isBotActive
                        findViewById<MaterialCardView>(R.id.cardDart3).isEnabled = !isBotActive

                        if (isBotActive) {
                            findViewById<View>(R.id.btnTurnDone).visibility = View.GONE
                        } else {
                            updateTurnDoneButton(viewModel.currentTurnDarts.value, viewModel.matchEngine.state.value)
                        }
                    }
                }
                launch {
                    viewModel.matchBannerInfo.collect { info ->
                        val banner = findViewById<View>(R.id.layoutMatchInfoBanner)
                        val tvTournament = findViewById<TextView>(R.id.tvMatchInfoTournament)
                        val tvMeta = findViewById<TextView>(R.id.tvMatchInfoMeta)
                        if (info != null) {
                            banner?.visibility = View.VISIBLE
                            tvTournament?.text = info.tournamentName
                            tvMeta?.text = info.metaText
                        } else {
                            banner?.visibility = View.GONE
                        }
                    }
                }
                launch {
                    viewModel.uiEvent.collect { event ->
                        when (event) {
                            is LiveMatchUiEvent.ShowMatchFinishedDialog -> showMatchFinishedDialog(event)
                            is LiveMatchUiEvent.ShowMessage -> showMessage(event.text)
                        }
                    }
                }
                launch {
                    appContainer.scoliaRepository.lowScoreWarnings.collect { _ ->
                        if (viewModel.matchEngine.state.value.phase == MatchPhase.MATCH_FINISHED || userIgnoredScoliaWarning) {
                            return@collect
                        }
                        showScoliaWarningDialog(R.string.scolia_warning_low_score)
                    }
                }
                launch {
                    appContainer.scoliaRepository.connectionState.collect { state ->
                        if (viewModel.matchEngine.state.value.phase == MatchPhase.MATCH_FINISHED) {
                            return@collect
                        }

                        if (previousScoliaState == null) {
                            when (state) {
                                ScoliaConnectionState.DISCONNECTED -> {
                                    if (!userIgnoredScoliaWarning) {
                                        showScoliaWarningDialog(R.string.scolia_warning_not_connected)
                                    }
                                }
                                ScoliaConnectionState.CONNECTED -> {
                                    if (!userIgnoredScoliaWarning) {
                                        showScoliaWarningDialog(R.string.scolia_warning_no_game)
                                    }
                                }
                                ScoliaConnectionState.IN_GAME -> {
                                    userIgnoredScoliaWarning = false
                                    scoliaSoundPlayer.playReady()
                                }
                            }
                        } else if (previousScoliaState != state) {
                            if (state == ScoliaConnectionState.IN_GAME) {
                                userIgnoredScoliaWarning = false
                                activeScoliaWarningDialog?.dismiss()
                                activeScoliaWarningDialog = null
                                scoliaSoundPlayer.playReady()
                            } else if (previousScoliaState == ScoliaConnectionState.IN_GAME && state == ScoliaConnectionState.CONNECTED) {
                                showScoliaWarningDialog(R.string.scolia_warning_game_ended)
                            } else if (state == ScoliaConnectionState.DISCONNECTED) {
                                showScoliaWarningDialog(R.string.scolia_warning_connection_lost)
                            }
                        } else if (state == ScoliaConnectionState.IN_GAME) {
                            userIgnoredScoliaWarning = false
                        }
                        previousScoliaState = state
                    }
                }
            }
        }
    }

    private fun showScoliaWarningDialog(@StringRes messageResId: Int): androidx.appcompat.app.AlertDialog {
        scoliaSoundPlayer.playWarning()
        activeScoliaWarningDialog?.dismiss()
        val dialog = showScoliaStatusDialog(
            warningTitleResId = R.string.scolia_warning_title,
            warningMessageResId = messageResId,
            negativeButtonResId = R.string.scolia_warning_ignore,
            cancelable = false,
            onOpenBrowserClicked = {
                activeScoliaWarningDialog = null
                userIgnoredScoliaWarning = false
                openScoliaBrowser()
            },
            onAutoStartClicked = {
                activeScoliaWarningDialog = null
                userIgnoredScoliaWarning = false
            },
            onNegativeClicked = {
                userIgnoredScoliaWarning = true
                activeScoliaWarningDialog = null
            },
            onDialogDismissed = {
                activeScoliaWarningDialog = null
            }
        )
        activeScoliaWarningDialog = dialog
        return dialog
    }

    private data class AnimationParams(
        val scale: Float,
        val translationX: Float,
        val translationY: Float
    )

    private fun calculateOverlayAnimationParams(
        dartboardView: View,
        inputDartboardView: InputDartboardView
    ): AnimationParams {
        val isBullOff = inputDartboardView.isBullOffMode
        val displayW = dartboardView.width.toFloat()
        val inputW = inputDartboardView.width.toFloat()

        val scale = if (inputW <= 0f || displayW <= 0f) {
            1.0f
        } else if (isBullOff) {
            (displayW * (0.58f / 1.32f)) / (inputW * (0.50f / 1.22f))
        } else {
            displayW / inputW
        }

        val displayLoc = IntArray(2)
        val inputLoc = IntArray(2)
        dartboardView.getLocationOnScreen(displayLoc)
        inputDartboardView.getLocationOnScreen(inputLoc)

        val displayCenterX = displayLoc[0] + displayW / 2f
        val displayCenterY = displayLoc[1] + dartboardView.height.toFloat() / 2f

        val inputCenterX = inputLoc[0] + inputW / 2f
        val inputCenterY = inputLoc[1] + inputDartboardView.height.toFloat() / 2f

        val transX = displayCenterX - inputCenterX
        val transY = displayCenterY - inputCenterY

        return AnimationParams(scale, transX, transY)
    }

    private fun updateInputOverlayVisibility(shouldShow: Boolean) {
        val overlay = findViewById<View>(R.id.layoutDartInputOverlay)
        val isVisible = (overlay.visibility == View.VISIBLE && overlay.alpha > 0f)

        if (shouldShow) {
            if (!isVisible) {
                showInputOverlayAnimated()
            }
        } else {
            if (overlay.visibility == View.VISIBLE) {
                hideInputOverlayAnimated()
            }
        }
    }

    private fun showInputOverlayAnimated() {
        overlayZoomAnimator?.cancel()
        val overlay = findViewById<View>(R.id.layoutDartInputOverlay)
        val inputDartboardView = findViewById<InputDartboardView>(R.id.inputDartboardView)
        val dartboardView = findViewById<View>(R.id.dartboardView)

        val startAnim = {
            val params = calculateOverlayAnimationParams(dartboardView, inputDartboardView)
            overlay.visibility = View.VISIBLE
            overlay.alpha = 0f
            inputDartboardView.scaleX = params.scale
            inputDartboardView.scaleY = params.scale
            inputDartboardView.translationX = params.translationX
            inputDartboardView.translationY = params.translationY

            overlayZoomAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 260
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    val fraction = anim.animatedValue as Float
                    overlay.alpha = fraction
                    val currentScale = params.scale + (1f - params.scale) * fraction
                    inputDartboardView.scaleX = currentScale
                    inputDartboardView.scaleY = currentScale
                    inputDartboardView.translationX = params.translationX * (1f - fraction)
                    inputDartboardView.translationY = params.translationY * (1f - fraction)
                }
                start()
            }
        }

        if (inputDartboardView.width > 0 && dartboardView.width > 0) {
            startAnim()
        } else {
            overlay.visibility = View.INVISIBLE
            inputDartboardView.doOnPreDraw {
                startAnim()
            }
        }
    }

    private fun hideInputOverlayAnimated() {
        overlayZoomAnimator?.cancel()
        val overlay = findViewById<View>(R.id.layoutDartInputOverlay)
        val inputDartboardView = findViewById<InputDartboardView>(R.id.inputDartboardView)
        val dartboardView = findViewById<View>(R.id.dartboardView)

        val params = calculateOverlayAnimationParams(dartboardView, inputDartboardView)
        val startAlpha = overlay.alpha

        overlayZoomAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { anim ->
                val fraction = anim.animatedValue as Float
                overlay.alpha = startAlpha * (1f - fraction)
                val currentScale = 1f + (params.scale - 1f) * fraction
                inputDartboardView.scaleX = currentScale
                inputDartboardView.scaleY = currentScale
                inputDartboardView.translationX = params.translationX * fraction
                inputDartboardView.translationY = params.translationY * fraction
            }
            doOnEnd {
                overlay.visibility = View.GONE
                inputDartboardView.scaleX = 1f
                inputDartboardView.scaleY = 1f
                inputDartboardView.translationX = 0f
                inputDartboardView.translationY = 0f
            }
            start()
        }
    }

    private fun updateHeaderScores() {
        val (p1DisplayScore, p2DisplayScore) = viewModel.getDisplayRemainingScores()
        findViewById<TextView>(R.id.tvPlayer1Score).text = p1DisplayScore.toString()
        findViewById<TextView>(R.id.tvPlayer2Score).text = p2DisplayScore.toString()
    }

    private fun updatePlayerNames() {
        val p1Ui = viewModel.player1Ui.value
        val p2Ui = viewModel.player2Ui.value

        val tvP1Name = findViewById<TextView>(R.id.tvPlayer1Name)
        val tvP2Name = findViewById<TextView>(R.id.tvPlayer2Name)

        if (p1Ui != null) {
            UIHelper.bindSmartPlayerName(tvP1Name, p1Ui, isLeft = true)
        }
        if (p2Ui != null) {
            UIHelper.bindSmartPlayerName(tvP2Name, p2Ui, isLeft = false)
        }
    }

    private fun renderMatchState(matchState: MatchState) {
        updatePlayerNames()
        val isBullOff = (matchState.phase == MatchPhase.BULL_OFF)
        findViewById<View>(R.id.containerBullOffPlayer1).visibility = if (isBullOff) View.VISIBLE else View.GONE
        findViewById<View>(R.id.containerBullOffPlayer2).visibility = if (isBullOff) View.VISIBLE else View.GONE
        findViewById<View>(R.id.rvHistoryLeft).visibility = if (isBullOff) View.GONE else View.VISIBLE
        findViewById<View>(R.id.rvHistoryRight).visibility = if (isBullOff) View.GONE else View.VISIBLE

        findViewById<View>(R.id.cardDart2).visibility = if (isBullOff) View.GONE else View.VISIBLE
        findViewById<View>(R.id.cardDart3).visibility = if (isBullOff) View.GONE else View.VISIBLE
        findViewById<View>(R.id.tvBullOffLabel).visibility = if (isBullOff) View.VISIBLE else View.GONE
        val p1Stats = matchState.player1Stats
        val p2Stats = matchState.player2Stats
        val activeId = matchState.activePlayerId
        val isActiveP1 = (activeId == p1Stats.playerId)

        // Header Scores
        updateHeaderScores()

        // Active Player Highlighting & Kachel Styling
        val containerP1 = findViewById<MaterialCardView>(R.id.containerPlayer1)
        val containerP2 = findViewById<MaterialCardView>(R.id.containerPlayer2)
        val tvP1Name = findViewById<TextView>(R.id.tvPlayer1Name)
        val tvP2Name = findViewById<TextView>(R.id.tvPlayer2Name)
        val tvP1Score = findViewById<TextView>(R.id.tvPlayer1Score)
        val tvP2Score = findViewById<TextView>(R.id.tvPlayer2Score)
        val ivTurnArrowLeft = findViewById<ImageView>(R.id.ivTurnArrowLeft)
        val ivTurnArrowRight = findViewById<ImageView>(R.id.ivTurnArrowRight)
        val ivStarterDartLeft = findViewById<ImageView>(R.id.ivStarterDartLeft)
        val ivStarterDartRight = findViewById<ImageView>(R.id.ivStarterDartRight)

        val activeContainer = if (isActiveP1) containerP1 else containerP2
        val inactiveContainer = if (isActiveP1) containerP2 else containerP1

        CardStyleHelper.applyBevelCardBorder(
            card = activeContainer,
            fillColorOverride = ContextCompat.getColor(this, R.color.live_match_player_active_bg),
            strokeWidthPxOverride = resources.getDimensionPixelSize(R.dimen.live_match_header_stroke_active)
        )
        CardStyleHelper.applyBevelCardBorder(
            card = inactiveContainer,
            fillColorOverride = ContextCompat.getColor(this, R.color.live_match_player_inactive_bg),
            strokeWidthPxOverride = resources.getDimensionPixelSize(R.dimen.live_match_header_stroke_inactive)
        )

        val colorTextActive = ContextCompat.getColor(this, R.color.text_primary)
        val colorTextInactive = ContextCompat.getColor(this, R.color.text_secondary)

        if (isActiveP1) {
            tvP1Name.setTextColor(colorTextActive)
            tvP1Score.setTextColor(colorTextActive)
            tvP2Name.setTextColor(colorTextInactive)
            tvP2Score.setTextColor(colorTextInactive)
        } else {
            tvP1Name.setTextColor(colorTextInactive)
            tvP1Score.setTextColor(colorTextInactive)
            tvP2Name.setTextColor(colorTextActive)
            tvP2Score.setTextColor(colorTextActive)
        }

        val isInProgress = (matchState.phase == MatchPhase.IN_PROGRESS)
        ivStarterDartLeft.visibility = if (isInProgress && matchState.legStarterId == p1Stats.playerId) View.VISIBLE else View.GONE
        ivStarterDartRight.visibility = if (isInProgress && matchState.legStarterId == p2Stats.playerId) View.VISIBLE else View.GONE

        val playerChanged = (previousActivePlayerId != activeId)
        val offsetPx = 3f * resources.displayMetrics.density

        if (playerChanged) {
            previousActivePlayerId = activeId
        }

        if (playerChanged || turnArrowAnimator?.isRunning != true) {
            turnArrowAnimator?.cancel()

            if (isActiveP1) {
                ivTurnArrowRight.visibility = View.GONE
                ivTurnArrowRight.translationX = 0f

                ivTurnArrowLeft.visibility = View.VISIBLE
                if (playerChanged) {
                    ivTurnArrowLeft.alpha = 0f
                    ivTurnArrowLeft.animate().alpha(1f).setDuration(220).start()
                } else {
                    ivTurnArrowLeft.alpha = 1f
                }

                turnArrowAnimator = ValueAnimator.ofFloat(-offsetPx, 0f).apply {
                    duration = 750
                    repeatMode = ValueAnimator.REVERSE
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = AccelerateDecelerateInterpolator()
                    addUpdateListener { anim ->
                        ivTurnArrowLeft.translationX = anim.animatedValue as Float
                    }
                    start()
                }
            } else {
                ivTurnArrowLeft.visibility = View.GONE
                ivTurnArrowLeft.translationX = 0f

                ivTurnArrowRight.visibility = View.VISIBLE
                if (playerChanged) {
                    ivTurnArrowRight.alpha = 0f
                    ivTurnArrowRight.animate().alpha(1f).setDuration(220).start()
                } else {
                    ivTurnArrowRight.alpha = 1f
                }

                turnArrowAnimator = ValueAnimator.ofFloat(offsetPx, 0f).apply {
                    duration = 750
                    repeatMode = ValueAnimator.REVERSE
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = AccelerateDecelerateInterpolator()
                    addUpdateListener { anim ->
                        ivTurnArrowRight.translationX = anim.animatedValue as Float
                    }
                    start()
                }
            }
        }

        // Stats & Stand
        findViewById<TextView>(R.id.tvLegsLeft).text = p1Stats.legsWon.toString()
        findViewById<TextView>(R.id.tvLegsRight).text = p2Stats.legsWon.toString()

        val isLegOnly = (matchState.matchDistance.format == MatchFormatType.LEGS)
        val setsVisibility = if (isLegOnly) View.GONE else View.VISIBLE
        findViewById<View>(R.id.layoutSetsLeft).visibility = setsVisibility
        findViewById<View>(R.id.layoutSetsRight).visibility = setsVisibility
        findViewById<TextView>(R.id.tvSetsLeft).text = p1Stats.setsWon.toString()
        findViewById<TextView>(R.id.tvSetsRight).text = p2Stats.setsWon.toString()

        updateStatRowValue(R.id.statRowAverageLeft, String.format(Locale.US, "%.2f", p1Stats.threeDartAverage))
        updateStatRowValue(R.id.statRowAverageRight, String.format(Locale.US, "%.2f", p2Stats.threeDartAverage))

        updateStatRowValue(R.id.statRowScoringLeft, String.format(Locale.US, "%.2f", p1Stats.scoringAverage170))
        updateStatRowValue(R.id.statRowScoringRight, String.format(Locale.US, "%.2f", p2Stats.scoringAverage170))

        updateStatRowValue(R.id.statRowCheckoutLeft, "${p1Stats.checkoutsHit}/${p1Stats.checkoutAttempts}")
        updateStatRowValue(R.id.statRowCheckoutRight, "${p2Stats.checkoutsHit}/${p2Stats.checkoutAttempts}")

        updateStatRowValue(R.id.statRowCheckoutPercentLeft, "${p1Stats.checkoutPercentage} %")
        updateStatRowValue(R.id.statRowCheckoutPercentRight, "${p2Stats.checkoutPercentage} %")

        // Wurf-Historie (Current Leg)
        val bustText = getString(R.string.live_match_bust)
        val maxRounds = maxOf(p1Stats.history.size, p2Stats.history.size)

        val historyLeft = mutableListOf<LegHistoryItem>()
        for (i in 0 until maxRounds) {
            if (i < p1Stats.history.size) {
                val entry = p1Stats.history[i]
                historyLeft.add(
                    LegHistoryItem(
                        dartCount = (i + 1) * 3,
                        scoreText = if (entry.isBust) bustText else entry.scored.toString(),
                        isPlaceholder = false,
                        turnIndex = i + 1
                    )
                )
            } else {
                historyLeft.add(
                    LegHistoryItem(
                        dartCount = (i + 1) * 3,
                        scoreText = "",
                        isPlaceholder = true,
                        turnIndex = i + 1
                    )
                )
            }
        }

        val historyRight = mutableListOf<LegHistoryItem>()
        for (i in 0 until maxRounds) {
            if (i < p2Stats.history.size) {
                val entry = p2Stats.history[i]
                historyRight.add(
                    LegHistoryItem(
                        dartCount = (i + 1) * 3,
                        scoreText = if (entry.isBust) bustText else entry.scored.toString(),
                        isPlaceholder = false,
                        turnIndex = i + 1
                    )
                )
            } else {
                historyRight.add(
                    LegHistoryItem(
                        dartCount = (i + 1) * 3,
                        scoreText = "",
                        isPlaceholder = true,
                        turnIndex = i + 1
                    )
                )
            }
        }

        if (p1Stats.playerId == USER_ID) {
            historyRightAdapter.onTurnLongClick = null
            historyLeftAdapter.onTurnLongClick = { turnIndex ->
                if (!viewModel.isBotTurnActive.value) {
                    val dartNumber = (turnIndex - 1) * 3 + 1
                    val message = getString(R.string.live_match_rewind_message, turnIndex, dartNumber)
                    DialogHelper.showMessageDialog(
                        context = this,
                        title = getString(R.string.live_match_rewind_title),
                        message = message,
                        positiveButtonText = getString(R.string.live_match_rewind_confirm),
                        negativeButtonText = getString(R.string.dialog_cancel),
                        isDestructive = true,
                        onPositiveClick = {
                            viewModel.rewindLegToTurn(turnIndex)
                        }
                    )
                }
            }
        } else if (p2Stats.playerId == USER_ID) {
            historyLeftAdapter.onTurnLongClick = null
            historyRightAdapter.onTurnLongClick = { turnIndex ->
                if (!viewModel.isBotTurnActive.value) {
                    val dartNumber = (turnIndex - 1) * 3 + 1
                    val message = getString(R.string.live_match_rewind_message, turnIndex, dartNumber)
                    DialogHelper.showMessageDialog(
                        context = this,
                        title = getString(R.string.live_match_rewind_title),
                        message = message,
                        positiveButtonText = getString(R.string.live_match_rewind_confirm),
                        negativeButtonText = getString(R.string.dialog_cancel),
                        isDestructive = true,
                        onPositiveClick = {
                            viewModel.rewindLegToTurn(turnIndex)
                        }
                    )
                }
            }
        } else {
            historyLeftAdapter.onTurnLongClick = null
            historyRightAdapter.onTurnLongClick = null
        }

        val shouldScrollToBottom = maxRounds > 0 && maxRounds != previousHistoryRoundCount
        previousHistoryRoundCount = maxRounds

        historyLeftAdapter.submitItems(historyLeft)
        historyRightAdapter.submitItems(historyRight)

        if (shouldScrollToBottom) {
            val rvHistoryLeft = findViewById<RecyclerView>(R.id.rvHistoryLeft)
            val rvHistoryRight = findViewById<RecyclerView>(R.id.rvHistoryRight)
            rvHistoryLeft.post {
                rvHistoryLeft.scrollToPosition(maxRounds - 1)
                rvHistoryRight.scrollToPosition(maxRounds - 1)
            }
        }

        updateDartCardsUi(viewModel.currentTurnDarts.value, viewModel.activeDartInputIndex.value)
        updateTurnDoneButton(viewModel.currentTurnDarts.value, matchState)
    }

    private fun updateTurnDoneButton(darts: Array<DartInputResult?>, matchState: MatchState) {
        val btnTurnDone = findViewById<View>(R.id.btnTurnDone)
        if (matchState.phase != MatchPhase.IN_PROGRESS || viewModel.isBotTurnActive.value) {
            btnTurnDone.visibility = View.GONE
            return
        }

        val validResults = darts.filterNotNull()
        val allSet = darts.all { it != null }

        val isFinishedEarly = if (validResults.isNotEmpty()) {
            val dartInputs = validResults.map { it.toDartThrowInput() }
            viewModel.matchEngine.evaluateCurrentTurn(dartInputs).isFinishedEarly
        } else {
            false
        }

        btnTurnDone.visibility = if (allSet || isFinishedEarly) View.VISIBLE else View.GONE
    }

    /**
     * Aktualisiert die UI der 3 Dart-Kacheln im Live-Match.
     *
     * @param darts Array der bereits erfassten Würfe der aktuellen Aufnahme.
     * @param activeIndex Der Index des aktuell aktiven Darts (0 bis 2) oder null, falls kein Dart aktiv ist.
     */
    private fun updateDartCardsUi(darts: Array<DartInputResult?>, activeIndex: Int?) {
        // Zuordnung der UI-Elemente für die drei Dart-Kacheln der aktuellen Aufnahme
        val cards = listOf(
            Triple(findViewById<MaterialCardView>(R.id.cardDart1), findViewById<TextView>(R.id.tvDart1Score), findViewById<TextView>(R.id.tvDart1Sector)),
            Triple(findViewById<MaterialCardView>(R.id.cardDart2), findViewById<TextView>(R.id.tvDart2Score), findViewById<TextView>(R.id.tvDart2Sector)),
            Triple(findViewById<MaterialCardView>(R.id.cardDart3), findViewById<TextView>(R.id.tvDart3Score), findViewById<TextView>(R.id.tvDart3Sector))
        )

        val cardElevationActive = resources.getDimension(R.dimen.action_button_elevation)
        val matchState = viewModel.matchEngine.state.value
        val firstEmptyIndex = darts.indexOfFirst { it == null }
        val suggestion = viewModel.checkoutSuggestions.value
        val altSuggestion = viewModel.checkoutAltSuggestions.value

        // Aktualisierung jeder einzelnen Dart-Kachel: Erfasste Würfe in Rot, offene Kacheln mit optionalem Checkout-Vorschlag
        for (i in 0..2) {
            val (card, tvScore, tvSector) = cards[i]
            val dart = darts.getOrNull(i)
            val isActive = (activeIndex == i)

            if (dart == null) {
                val suggestedToken = if (firstEmptyIndex in 0..2 && i >= firstEmptyIndex) {
                    suggestion.getOrNull(i - firstEmptyIndex)
                } else {
                    null
                }
                val altSuggestedToken = if (firstEmptyIndex in 0..2 && i >= firstEmptyIndex) {
                    altSuggestion.getOrNull(i - firstEmptyIndex)
                } else {
                    null
                }

                CardStyleHelper.applyBevelCardBorder(
                    card = card,
                    fillColorOverride = ContextCompat.getColor(this, R.color.live_match_score_card_empty_bg),
                    isInsetOverride = true,
                    baseBevelColorOverride = ContextCompat.getColor(this, R.color.screen_bg)
                )
                if (suggestedToken != null || altSuggestedToken != null) {
                    tvScore.text = suggestedToken ?: getString(R.string.live_match_dart_placeholder)
                    tvScore.setTextColor(
                        ContextCompat.getColor(
                            this,
                            if (suggestedToken != null) R.color.live_match_checkout_suggestion_text else R.color.white
                        )
                    )
                    tvSector.text = altSuggestedToken ?: ""
                    tvSector.setTextColor(ContextCompat.getColor(this, R.color.live_match_checkout_suggestion_alt_text))
                } else {
                    tvScore.text = getString(R.string.live_match_dart_placeholder)
                    tvScore.setTextColor(ContextCompat.getColor(this, R.color.white))
                    tvSector.text = ""
                }
            } else {
                CardStyleHelper.applyBevelCardBorder(
                    card = card,
                    fillColorOverride = ContextCompat.getColor(this, R.color.live_match_score_card_bg),
                    isInsetOverride = false
                )
                tvScore.text = dart.score.toString()
                tvScore.setTextColor(ContextCompat.getColor(this, R.color.white))
                tvSector.setTextColor(ContextCompat.getColor(this, R.color.white))
                // Bull-Off-Sonderfall: 0 Punkte werden als "Miss" angezeigt
                if (matchState.phase == MatchPhase.BULL_OFF && dart.score == 0) {
                    tvSector.text = getString(R.string.live_match_dart_miss)
                } else {
                    tvSector.text = dart.sector
                }
            }

            // Hervorhebung der aktiven Kachel durch optische Vergrößerung und Elevation für bessere Usability
            if (isActive) {
                card.scaleX = 1.08f
                card.scaleY = 1.08f
                card.elevation = cardElevationActive
            } else {
                card.scaleX = 1.0f
                card.scaleY = 1.0f
                card.elevation = 0f
            }
        }

        // Synchronisation von Hauptboard und Zoom-Views, um Treffer visuell konsistent darzustellen
        val hits = darts.filterNotNull().map { it.hitPoint }
        findViewById<DartboardView>(R.id.dartboardView)?.setDarts(hits, isBotTurn = viewModel.isBotTurnActive.value)
        findViewById<DartZoomView>(R.id.zoomDart1)?.setDartHit(darts.getOrNull(0)?.hitPoint)
        findViewById<DartZoomView>(R.id.zoomDart2)?.setDartHit(darts.getOrNull(1)?.hitPoint)
        findViewById<DartZoomView>(R.id.zoomDart3)?.setDartHit(darts.getOrNull(2)?.hitPoint)

        val tvInputHint = findViewById<TextView>(R.id.tvInputDartHint)
        if (matchState.phase == MatchPhase.BULL_OFF) {
            tvInputHint.visibility = View.GONE
            tvInputHint.text = ""
        } else {
            tvInputHint.visibility = View.VISIBLE
            if (activeIndex != null) {
                val summary = "${darts.getOrNull(0)?.sector ?: "-"}  |  ${darts.getOrNull(1)?.sector ?: "-"}  |  ${darts.getOrNull(2)?.sector ?: "-"}"
                tvInputHint.text = getString(R.string.live_match_input_dart_hint, activeIndex + 1, summary)
            } else {
                tvInputHint.text = ""
            }
        }
    }

    private fun showMatchFinishedDialog(event: LiveMatchUiEvent.ShowMatchFinishedDialog) {
        MatchStatsDialog.show(
            context = this,
            player1Stats = event.p1Stats,
            player2Stats = event.p2Stats,
            player1Ui = event.player1Ui,
            player2Ui = event.player2Ui,
            winnerId = event.winnerId,
            isSetFormat = event.isSetFormat,
            tournamentName = event.tournamentName,
            roundDisplayName = event.roundDisplayName,
            durationMillis = event.durationMillis,
            onDismiss = { finish() }
        )
    }

    private fun renderBullOffRounds(rounds: List<BullOffRoundUi>) {
        val middleContent = findViewById<ViewGroup>(R.id.layoutMiddleContent)
        val containerP1 = findViewById<LinearLayout>(R.id.containerBullOffPlayer1)
        val containerP2 = findViewById<LinearLayout>(R.id.containerBullOffPlayer2)

        if (rounds.isEmpty()) {
            containerP1.removeAllViews()
            containerP2.removeAllViews()
            return
        }

        val isNewRoundAdded = rounds.size > containerP1.childCount

        if (isNewRoundAdded && containerP1.childCount > 0) {
            TransitionManager.beginDelayedTransition(middleContent)
        }

        // Adjust child count for Player 1 (top to bottom chronological)
        while (containerP1.childCount < rounds.size) {
            val itemView = layoutInflater.inflate(R.layout.item_bull_off_throw, containerP1, false)
            containerP1.addView(itemView)
        }
        while (containerP1.childCount > rounds.size) {
            containerP1.removeViewAt(containerP1.childCount - 1)
        }

        // Update Player 1 icons (Round 1 at top .. Round N at bottom)
        for (i in rounds.indices) {
            val view = containerP1.getChildAt(i)
            val ivIcon = view.findViewById<ImageView>(R.id.ivBullOffIcon)
            ivIcon.setImageResource(getBullOffDrawableRes(rounds[i].player1Outcome))
        }

        // Adjust child count for Player 2 (top to bottom chronological, without reversal)
        while (containerP2.childCount < rounds.size) {
            val itemView = layoutInflater.inflate(R.layout.item_bull_off_throw, containerP2, false)
            containerP2.addView(itemView)
        }
        while (containerP2.childCount > rounds.size) {
            containerP2.removeViewAt(containerP2.childCount - 1)
        }

        // Update Player 2 icons (Round 1 at top .. Round N at bottom)
        for (i in rounds.indices) {
            val view = containerP2.getChildAt(i)
            val ivIcon = view.findViewById<ImageView>(R.id.ivBullOffIcon)
            ivIcon.setImageResource(getBullOffDrawableRes(rounds[i].player2Outcome))
        }
    }

    private fun getBullOffDrawableRes(outcome: BullOffThrowOutcome): Int {
        return when (outcome) {
            BullOffThrowOutcome.PENDING -> R.drawable.ic_bull_off_pending
            BullOffThrowOutcome.BULL -> R.drawable.ic_bull_off_hit_bull
            BullOffThrowOutcome.OUTER_BULL -> R.drawable.ic_bull_off_hit_25
            BullOffThrowOutcome.MISS -> R.drawable.ic_bull_off_miss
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

    override fun onStart() {
        super.onStart()
        viewModel.resumeMatchTimer()
    }

    override fun onResume() {
        super.onResume()
        if (viewModel.matchEngine.state.value.phase != MatchPhase.MATCH_FINISHED
            && appContainer.scoliaRepository.connectionState.value != ScoliaConnectionState.IN_GAME
            && !userIgnoredScoliaWarning
            && activeScoliaWarningDialog == null
        ) {
            showScoliaWarningDialog(R.string.scolia_warning_not_in_game)
        }
        previousScoliaState = null
        viewModel.onSettingsResumed()
        updateDartCardsUi(viewModel.currentTurnDarts.value, viewModel.activeDartInputIndex.value)
        updateHeaderScores()
        findViewById<DartboardView>(R.id.dartboardView)?.invalidate()
        findViewById<DartZoomView>(R.id.zoomDart1)?.invalidate()
        findViewById<DartZoomView>(R.id.zoomDart2)?.invalidate()
        findViewById<DartZoomView>(R.id.zoomDart3)?.invalidate()
    }

    override fun onStop() {
        viewModel.pauseMatchTimer()
        super.onStop()
    }

    override fun onDestroy() {
        scoliaSoundPlayer.release()
        overlayZoomAnimator?.cancel()
        turnArrowAnimator?.cancel()
        hideToolbarRunnable?.let { handler.removeCallbacks(it) }
        super.onDestroy()
    }
}
