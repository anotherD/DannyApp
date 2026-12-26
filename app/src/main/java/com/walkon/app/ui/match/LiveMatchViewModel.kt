package com.walkon.app.ui.match

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.walkon.app.R
import com.walkon.app.appContainer
import com.walkon.app.data.ScoliaConnectionState
import com.walkon.app.data.ScoliaEvent
import com.walkon.app.data.db.MatchPlayerStatsEntity
import com.walkon.app.data.db.MatchThrowEntity
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.MatchDistancePreset
import com.walkon.app.domain.enums.MatchFormatType
import com.walkon.app.domain.enums.OrderOfMeritType
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.match.BotThrowGenerator
import com.walkon.app.domain.match.CheckoutTableLoader
import com.walkon.app.domain.match.CommittedDartRecord
import com.walkon.app.domain.match.DartThrowInput
import com.walkon.app.domain.match.MatchEngine
import com.walkon.app.domain.match.MatchPhase
import com.walkon.app.domain.match.ScoliaDomainMapper
import com.walkon.app.domain.usecase.QualificationHelper
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.ui.tournament.TournamentUiHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

enum class BullOffThrowOutcome { PENDING, BULL, OUTER_BULL, MISS }

data class BullOffRoundUi(
    val roundNumber: Int,
    val player1Outcome: BullOffThrowOutcome,
    val player2Outcome: BullOffThrowOutcome
)

data class MatchBannerInfo(
    val tournamentName: String,
    val metaText: String
)

sealed interface LiveMatchUiEvent {
    data class ShowMatchFinishedDialog(
        val p1Stats: MatchPlayerStatsEntity,
        val p2Stats: MatchPlayerStatsEntity,
        val player1Ui: PlayerUiInfo,
        val player2Ui: PlayerUiInfo,
        val winnerId: Long?,
        val isSetFormat: Boolean,
        val tournamentName: String,
        val roundDisplayName: String,
        val durationMillis: Long = 0L
    ) : LiveMatchUiEvent
    data class ShowMessage(val text: String) : LiveMatchUiEvent
}

class LiveMatchViewModel(application: Application) : AndroidViewModel(application) {

    private val tournamentRepository = application.appContainer.tournamentRepository
    private val playerRepository = application.appContainer.playerRepository
    private val careerRepository = application.appContainer.careerRepository
    private val seasonRepository = application.appContainer.seasonRepository
    private val getOrderOfMeritUseCase = application.appContainer.getOrderOfMeritUseCase
    private val completeMatchUseCase = application.appContainer.completeMatchUseCase
    private val scoliaRepository = application.appContainer.scoliaRepository
    private val callerVoiceEngine = application.appContainer.callerVoiceEngine

    val matchEngine = MatchEngine()
    private var hasAnnouncedCurrentUserTurn: Boolean = false

    /**
     * Ermittelt die Spielernummer (1 oder 2) anhand der Spieler-ID.
     *
     * @param playerId Die ID des zu prüfenden Spielers.
     * @return 1 wenn der Spieler Player 1 ist, sonst 2.
     */
    private fun getPlayerNumber(playerId: Long): Int {
        return if (playerId == matchEngine.state.value.player1Stats.playerId) 1 else 2
    }

    /**
     * Prüft den aktuellen Zustand der User-Aufnahme und löst bei feststehendem Score die Caller-Ansage aus.
     *
     * @param darts Das aktuelle Array der geworfenen Darts in der Aufnahme.
     * @param isTakeoutFinished True, wenn die Aufnahme über Scolia TakeoutFinished beendet wurde.
     */
    private fun checkAndAnnounceUserScore(darts: Array<DartInputResult?>, isTakeoutFinished: Boolean = false) {
        val state = matchEngine.state.value
        if (state.phase != MatchPhase.IN_PROGRESS || state.activePlayerId != USER_ID) return

        val validResults = darts.filterNotNull()
        if (validResults.isEmpty()) return

        val validDarts = validResults.map { it.toDartThrowInput() }
        val evaluation = matchEngine.evaluateCurrentTurn(validDarts)

        if (evaluation.isCheckout) return

        val allThreeDartsSet = darts.all { it != null }
        val isEarlyBust = evaluation.isBust
        val isScoliaEarlyTakeout = isTakeoutFinished && validResults.size in 1..2

        val isScoreFinalized = allThreeDartsSet || isEarlyBust || isScoliaEarlyTakeout

        if (isScoreFinalized) {
            if (!hasAnnouncedCurrentUserTurn) {
                hasAnnouncedCurrentUserTurn = true
                val startScore = state.activePlayerStats.remainingScore
                val turnScore = if (evaluation.isBust) 0 else (startScore - evaluation.previewRemaining)
                callerVoiceEngine.announceScore(turnScore)
            } else if (!isTakeoutFinished) {
                val startScore = state.activePlayerStats.remainingScore
                val turnScore = if (evaluation.isBust) 0 else (startScore - evaluation.previewRemaining)
                callerVoiceEngine.clearQueue()
                callerVoiceEngine.announceScore(turnScore)
            }
        }
    }

    private val _player1Ui = MutableStateFlow<PlayerUiInfo?>(null)
    val player1Ui: StateFlow<PlayerUiInfo?> = _player1Ui.asStateFlow()

    private val _player2Ui = MutableStateFlow<PlayerUiInfo?>(null)
    val player2Ui: StateFlow<PlayerUiInfo?> = _player2Ui.asStateFlow()

    private val _currentTurnDarts = MutableStateFlow<Array<DartInputResult?>>(arrayOfNulls(3))
    val currentTurnDarts: StateFlow<Array<DartInputResult?>> = _currentTurnDarts.asStateFlow()

    private val _checkoutSuggestions = MutableStateFlow<List<String>>(emptyList())
    val checkoutSuggestions: StateFlow<List<String>> = _checkoutSuggestions.asStateFlow()

    private val _checkoutAltSuggestions = MutableStateFlow<List<String>>(emptyList())
    val checkoutAltSuggestions: StateFlow<List<String>> = _checkoutAltSuggestions.asStateFlow()

    private val _debugCheckoutCircles = MutableStateFlow<List<CheckoutDebugCircle>>(emptyList())
    val debugCheckoutCircles: StateFlow<List<CheckoutDebugCircle>> = _debugCheckoutCircles.asStateFlow()

    private val _isBotTurnActive = MutableStateFlow(false)
    val isBotTurnActive: StateFlow<Boolean> = _isBotTurnActive.asStateFlow()

    private val _activeDartInputIndex = MutableStateFlow<Int?>(null)
    val activeDartInputIndex: StateFlow<Int?> = _activeDartInputIndex.asStateFlow()

    init {
        viewModelScope.launch {
            combine(_currentTurnDarts, matchEngine.state, _isBotTurnActive, _activeDartInputIndex) { _, _, _, _ ->
                updateCheckoutSuggestions()
            }.collect {}
        }

        viewModelScope.launch {
            scoliaRepository.scoliaEvents.collect { event ->
                handleScoliaEvent(event)
            }
        }

        viewModelScope.launch {
            scoliaRepository.connectionState.collect { state ->
                val matchState = matchEngine.state.value
                if (matchState.phase == MatchPhase.BULL_OFF &&
                    matchState.bullOffState?.currentThrowerId == USER_ID &&
                    _currentTurnDarts.value[0] == null
                ) {
                    val shouldShowOverlay = state != ScoliaConnectionState.IN_GAME
                    _isBullOffOverlayVisible.value = shouldShowOverlay
                    _activeDartInputIndex.value = if (shouldShowOverlay) 0 else null
                }
            }
        }
    }

    private fun handleScoliaEvent(event: ScoliaEvent) {
        if (_isBotTurnActive.value || matchEngine.state.value.phase == MatchPhase.MATCH_FINISHED) {
            return
        }

        val matchState = matchEngine.state.value
        when (matchState.phase) {
            MatchPhase.BULL_OFF -> {
                if (matchState.bullOffState?.currentThrowerId != USER_ID) return

                when (event) {
                    is ScoliaEvent.ThrowDetected -> {
                        val mapped = ScoliaDomainMapper.mapToDartThrowInput(event.dartThrow)
                        val result = DartInputResult(
                            sector = mapped.sector,
                            score = mapped.score,
                            hitPoint = DartHitPoint(
                                x = mapped.hitX ?: 0f,
                                y = mapped.hitY ?: 0f,
                                isMiss = mapped.score == 0
                            )
                        )
                        _currentTurnDarts.value = arrayOf(result, null, null)
                        _isBullOffOverlayVisible.value = false
                        _activeDartInputIndex.value = null
                        updateBullOffOutcome(USER_ID, rawScoreToOutcome(result.score))
                    }
                    is ScoliaEvent.TakeoutFinished -> {
                        val pendingResult = _currentTurnDarts.value[0]
                        if (pendingResult != null) {
                            val pendingScore = pendingResult.score
                            _currentTurnDarts.value = arrayOfNulls(3)

                            val bullOff = checkNotNull(matchState.bullOffState) { "BullOffState fehlt" }
                            val isFirstThrowOfRound = (bullOff.firstThrowScore == null)
                            matchEngine.submitBullOffThrow(pendingScore)

                            val newState = matchEngine.state.value
                            if (newState.phase == MatchPhase.BULL_OFF) {
                                if (!isFirstThrowOfRound) {
                                    val bullOffState = checkNotNull(newState.bullOffState) { "BullOffState fehlt bei Gleichstand" }
                                    appendNextBullOffRound(bullOffState.roundNumber)
                                }
                                handleBullOffPhase()
                            } else if (newState.phase == MatchPhase.IN_PROGRESS) {
                                val starterId = matchEngine.state.value.legStarterId
                                viewModelScope.launch {
                                    onBullOffDecided(starterId)
                                }
                            }
                        }
                    }
                    else -> { /* Sonstige Events beim Ausbullen ignorieren */ }
                }
            }
            MatchPhase.IN_PROGRESS -> {
                if (matchState.activePlayerId != USER_ID) return

                when (event) {
                    is ScoliaEvent.ThrowDetected -> {
                        recordMatchActivity(keepRunning = true)
                        val mapped = ScoliaDomainMapper.mapToDartThrowInput(event.dartThrow)
                        val hitX = mapped.hitX ?: 0f
                        val hitY = mapped.hitY ?: 0f
                        val result = DartInputResult(
                            sector = mapped.sector,
                            score = mapped.score,
                            hitPoint = DartHitPoint(
                                x = hitX,
                                y = hitY,
                                isMiss = mapped.score == 0
                            )
                        )

                        val darts = _currentTurnDarts.value.copyOf()
                        val freeIndex = darts.indexOfFirst { it == null }
                        if (freeIndex in 0..2) {
                            darts[freeIndex] = result
                            _currentTurnDarts.value = darts
                            _activeDartInputIndex.value = null
                            checkAndAnnounceUserScore(darts, isTakeoutFinished = false)
                        }
                    }
                    is ScoliaEvent.TakeoutFinished -> {
                        if (_currentTurnDarts.value.any { it != null } && _activeDartInputIndex.value == null) {
                            recordMatchActivity(keepRunning = true)
                            checkAndAnnounceUserScore(_currentTurnDarts.value, isTakeoutFinished = true)
                            requestCompleteTurn()
                        }
                    }
                    else -> { /* Sonstige Events ignorieren */ }
                }
            }
            else -> { /* Keine Aktion in anderen Phasen */ }
        }
    }

    private fun updateCheckoutSuggestions() {
        val matchState = matchEngine.state.value
        val settingsManager = getApplication<Application>().appContainer.settingsManager
        val isUserTurn = matchState.phase == MatchPhase.IN_PROGRESS && matchState.activePlayerId == USER_ID

        if (!isUserTurn || !settingsManager.showCheckoutSuggestions) {
            _checkoutSuggestions.value = emptyList()
            _checkoutAltSuggestions.value = emptyList()
        } else {
            val darts = _currentTurnDarts.value
            val firstEmptyIndex = darts.indexOfFirst { it == null }
            val activeIndex = _activeDartInputIndex.value
            val suggestionIndex = when {
                activeIndex != null && activeIndex in 0..2 -> activeIndex
                firstEmptyIndex in 0..2 -> firstEmptyIndex
                else -> -1
            }

            if (suggestionIndex !in 0..2) {
                _checkoutSuggestions.value = emptyList()
                _checkoutAltSuggestions.value = emptyList()
            } else {
                val dartsBeforeTarget = darts.take(suggestionIndex).filterNotNull().map { it.toDartThrowInput() }
                val (primarySuggestions, altSuggestions) = matchEngine.getCheckoutSuggestionsPair(dartsBeforeTarget)
                _checkoutSuggestions.value = primarySuggestions
                _checkoutAltSuggestions.value = altSuggestions
            }
        }

        if (!settingsManager.debugMode || matchState.phase != MatchPhase.IN_PROGRESS || matchState.activePlayerId != USER_ID || _isBotTurnActive.value) {
            _debugCheckoutCircles.value = emptyList()
            return
        }

        val darts = _currentTurnDarts.value
        val firstEmptyIndex = darts.indexOfFirst { it == null }
        val activeIndex = _activeDartInputIndex.value
        val targetDartIndex = when {
            activeIndex != null && activeIndex in 0..2 -> activeIndex
            firstEmptyIndex in 0..2 -> firstEmptyIndex
            else -> 2
        }

        val dartsBeforeTarget = darts.take(targetDartIndex).filterNotNull().map { it.toDartThrowInput() }

        var remaining = matchState.activePlayerStats.remainingScore
        var needsDoubleIn = matchState.activePlayerStats.needsDoubleIn

        for (dartInput in dartsBeforeTarget) {
            val points = if (needsDoubleIn) {
                if (dartInput.isValidDoubleIn()) {
                    needsDoubleIn = false
                    dartInput.score
                } else {
                    0
                }
            } else {
                dartInput.score
            }
            remaining -= points
            val isBust = remaining < 0 || remaining == 1 || (remaining == 0 && !dartInput.isValidDoubleOut())
            if (isBust) {
                _debugCheckoutCircles.value = emptyList()
                return
            }
        }

        if (!needsDoubleIn && MatchEngine.isOneDartCheckoutPossible(remaining)) {
            val targetNormRadius = (MatchEngine.TARGET_CHECKOUT_CIRCLE_RADIUS_MM / BotThrowGenerator.RADIUS_DOUBLE_OUTER_MM).toFloat()
            val setupNormRadius = (MatchEngine.SETUP_CIRCLE_RADIUS_MM / BotThrowGenerator.RADIUS_DOUBLE_OUTER_MM).toFloat()
            val circles = mutableListOf<CheckoutDebugCircle>()

            val targetCenter = if (remaining == 50) {
                Pair(0.0, 0.0)
            } else {
                MatchEngine.DOUBLE_CENTERS_MM.getValue(remaining / 2)
            }
            circles.add(
                CheckoutDebugCircle(
                    normX = (targetCenter.first / BotThrowGenerator.RADIUS_DOUBLE_OUTER_MM).toFloat(),
                    normY = (targetCenter.second / BotThrowGenerator.RADIUS_DOUBLE_OUTER_MM).toFloat(),
                    normRadius = targetNormRadius,
                    isTargetCheckout = true
                )
            )

            for (sectorNumber in 1..20) {
                val after = remaining - sectorNumber
                if (after in 2..40 && after % 2 == 0) {
                    val center = MatchEngine.OUTER_SINGLE_CENTERS_MM.getValue(sectorNumber)
                    circles.add(
                        CheckoutDebugCircle(
                            normX = (center.first / BotThrowGenerator.RADIUS_DOUBLE_OUTER_MM).toFloat(),
                            normY = (center.second / BotThrowGenerator.RADIUS_DOUBLE_OUTER_MM).toFloat(),
                            normRadius = setupNormRadius,
                            isTargetCheckout = false
                        )
                    )
                }
            }

            _debugCheckoutCircles.value = circles
        } else {
            _debugCheckoutCircles.value = emptyList()
        }
    }

    fun onSettingsResumed() {
        updateCheckoutSuggestions()
    }

    private val _bullOffRounds = MutableStateFlow<List<BullOffRoundUi>>(emptyList())
    val bullOffRounds: StateFlow<List<BullOffRoundUi>> = _bullOffRounds.asStateFlow()

    private val _matchBannerInfo = MutableStateFlow<MatchBannerInfo?>(null)
    val matchBannerInfo: StateFlow<MatchBannerInfo?> = _matchBannerInfo.asStateFlow()

    private val _isBullOffOverlayVisible = MutableStateFlow(false)
    val isBullOffOverlayVisible: StateFlow<Boolean> = _isBullOffOverlayVisible.asStateFlow()

    private val _uiEvent = MutableSharedFlow<LiveMatchUiEvent>(extraBufferCapacity = 1)
    val uiEvent: SharedFlow<LiveMatchUiEvent> = _uiEvent.asSharedFlow()

    private var currentMatchId: Long = -1L
    private var currentCareerId: Long = -1L
    private var currentTournamentName: String = ""
    private var currentRoundDisplayName: String = ""

    private var careerLevel: Int = 1
    private var opponentSkill: Int = 5
    private var opponentFormFactor: Double = 1.0
    private var botTurnJob: Job? = null

    private var accumulatedDurationMillis: Long = 0L
    private var lastActivityElapsedRealtime: Long? = null

    private companion object {
        private const val INACTIVITY_THRESHOLD_MILLIS = 5 * 60_000L
        private const val INACTIVITY_CAPPED_DURATION_MILLIS = 60_000L
    }

    private fun recordMatchActivity(keepRunning: Boolean = true) {
        val now = SystemClock.elapsedRealtime()
        val last = lastActivityElapsedRealtime
        if (last != null) {
            val delta = maxOf(0L, now - last)
            accumulatedDurationMillis += if (delta > INACTIVITY_THRESHOLD_MILLIS) {
                INACTIVITY_CAPPED_DURATION_MILLIS
            } else {
                delta
            }
        }
        lastActivityElapsedRealtime = if (keepRunning) now else null
    }

    fun initializeMatch(matchId: Long, careerId: Long) {
        require(matchId > 0L) { "Fail-Fast: Ungültige matchId $matchId" }
        require(careerId > 0L) { "Fail-Fast: Ungültige careerId $careerId" }

        if (currentMatchId == matchId) return

        currentMatchId = matchId
        currentCareerId = careerId
        opponentFormFactor = BotThrowGenerator.rollDailyFormFactor()

        CheckoutTableLoader.ensureLoaded(getApplication())

        viewModelScope.launch {
            try {
                val match = tournamentRepository.getMatchById(matchId)
                check(!match.isCompleted) { "Match $matchId ist bereits abgeschlossen" }

                accumulatedDurationMillis = match.durationMillis
                recordMatchActivity(keepRunning = true)

                val resolvedCaller = callerVoiceEngine.initCallerForMatch(match.callerName)
                if (match.callerName != resolvedCaller && resolvedCaller != null) {
                    tournamentRepository.updateMatch(match.copy(callerName = resolvedCaller))
                }

                val tournament = tournamentRepository.getTournamentById(match.tournamentId)
                val careerWithProfile = careerRepository.getCareerById(careerId)

                careerLevel = careerWithProfile.career.level
                val opponentId = if (match.player1Id == USER_ID) match.player2Id else match.player1Id
                opponentSkill = if (opponentId > 0L) {
                    playerRepository.getPlayerById(opponentId).skill
                } else {
                    5
                }

                val event = TournamentEvent.valueOf(tournament.type)
                val preset = MatchDistancePreset.fromName(careerWithProfile.career.matchDistancePreset)
                val eventRules = seasonRepository.getEventRulesForSeason(tournament.seasonId)
                val allMatches = tournamentRepository.getMatchesListForTournament(match.tournamentId)
                val totalQualifierRounds = if (event.isQualifier) QualificationHelper.getRoundSequenceKeys(event, allMatches).size else null
                val matchDistance = event.getMatchDistanceByRoundKey(match.round, preset, totalQualifierRounds, eventRulesOverride = eventRules)

                val context = getApplication<Application>()
                val formatText = when (matchDistance.format) {
                    MatchFormatType.LEGS -> context.getString(R.string.match_format_legs)
                    MatchFormatType.SETS_BEST_OF_5_LEGS -> context.getString(R.string.match_format_sets_5legs)
                    MatchFormatType.SETS_BEST_OF_3_LEGS -> context.getString(R.string.match_format_sets_3legs)
                    MatchFormatType.SETS_DOUBLE_IN_OUT -> context.getString(R.string.match_format_sets_double_in_out)
                }
                val distanceText = context.getString(R.string.match_format_best_of, matchDistance.bestOf, formatText, "")
                val roundName = TournamentUiHelper.getDisplayRoundName(match.round, context)
                val metaText = context.getString(R.string.live_match_info_meta_format, roundName, distanceText)

                currentTournamentName = tournament.name
                currentRoundDisplayName = roundName

                _matchBannerInfo.value = MatchBannerInfo(
                    tournamentName = tournament.name,
                    metaText = metaText
                )

                val oomList = getOrderOfMeritUseCase(careerId, OrderOfMeritType.OOM)
                val p1Rank = oomList.find { it.playerId == match.player1Id }?.rank ?: Int.MAX_VALUE
                val p2Rank = oomList.find { it.playerId == match.player2Id }?.rank ?: Int.MAX_VALUE
                val higherRankedPlayerId = if (p1Rank <= p2Rank) match.player1Id else match.player2Id

                val p1Ui = if (match.player1Id == USER_ID) {
                    UIHelper.createUserPlayerUiInfo(careerWithProfile)
                } else if (match.player1Id > 0L) {
                    val player = playerRepository.getPlayerById(match.player1Id)
                    UIHelper.createCpuPlayerUiInfo(match.player1Id, player)
                } else null

                val p2Ui = if (match.player2Id == USER_ID) {
                    UIHelper.createUserPlayerUiInfo(careerWithProfile)
                } else if (match.player2Id > 0L) {
                    val player = playerRepository.getPlayerById(match.player2Id)
                    UIHelper.createCpuPlayerUiInfo(match.player2Id, player)
                } else null

                _player1Ui.value = p1Ui
                _player2Ui.value = p2Ui

                val existingThrows = tournamentRepository.getThrowsForMatch(matchId)

                if (existingThrows.isEmpty()) {
                    if (match.starterPlayerId != null) {
                        matchEngine.startMatchWithStarter(match.player1Id, match.player2Id, match.starterPlayerId, matchDistance)
                        callerVoiceEngine.announceThrowFirst(getPlayerNumber(match.starterPlayerId))
                        callerVoiceEngine.announceYouRequire(matchEngine.state.value.activePlayerStats.remainingScore)
                        triggerBotTurnIfNeeded()
                    } else {
                        matchEngine.startMatch(match.player1Id, match.player2Id, higherRankedPlayerId, matchDistance)

                        if (matchEngine.state.value.phase == MatchPhase.BULL_OFF) {
                            val bullOffState = matchEngine.state.value.bullOffState
                            val currentThrower = bullOffState?.currentThrowerId
                            val isScoliaInGame = scoliaRepository.connectionState.value == ScoliaConnectionState.IN_GAME
                            _isBullOffOverlayVisible.value = (currentThrower == USER_ID && !isScoliaInGame)
                            _bullOffRounds.value = listOf(
                                BullOffRoundUi(
                                    roundNumber = 1,
                                    player1Outcome = BullOffThrowOutcome.PENDING,
                                    player2Outcome = BullOffThrowOutcome.PENDING
                                )
                            )
                            handleBullOffPhase()
                        } else if (matchEngine.state.value.phase == MatchPhase.IN_PROGRESS) {
                            triggerBotTurnIfNeeded()
                        }
                    }
                } else {
                    val savedDartRecords = existingThrows.map { entity ->
                        CommittedDartRecord(
                            playerId = entity.playerId,
                            setNumber = entity.setNumber,
                            legNumber = entity.legNumber,
                            turnIndex = entity.turnIndex,
                            dartIndex = entity.dartIndex,
                            sector = entity.sector,
                            score = entity.score,
                            hitX = entity.hitX,
                            hitY = entity.hitY,
                            remainingBefore = entity.remainingBefore,
                            remainingAfter = entity.remainingAfter,
                            isBust = entity.isBust,
                            isCheckout = entity.isCheckout,
                            isCheckoutAttempt = entity.isCheckoutAttempt,
                            isLegStarter = entity.isLegStarter
                        )
                    }
                    matchEngine.restoreFromThrows(
                        player1Id = match.player1Id,
                        player2Id = match.player2Id,
                        matchDistance = matchDistance,
                        savedThrows = savedDartRecords
                    )

                    val restoredState = matchEngine.state.value
                    if (restoredState.phase == MatchPhase.MATCH_FINISHED) {
                        finalizeMatch()
                    } else if (restoredState.phase == MatchPhase.IN_PROGRESS) {
                        triggerBotTurnIfNeeded()
                    }
                }
            } catch (exception: Exception) {
                currentMatchId = -1L
                getApplication<Application>().appContainer.reportError("LiveMatchViewModel Initialisierung", exception)
            }
        }
    }

    private fun handleBullOffPhase() {
        val state = matchEngine.state.value
        if (state.phase != MatchPhase.BULL_OFF) {
            _activeDartInputIndex.value = null
            _isBotTurnActive.value = false
            _isBullOffOverlayVisible.value = false
            return
        }

        val bullOff = checkNotNull(state.bullOffState) { "BullOffState fehlt" }
        val currentThrower = bullOff.currentThrowerId

        if (currentThrower != USER_ID) {
            // CPU Throw
            _isBullOffOverlayVisible.value = false
            _isBotTurnActive.value = true
            _activeDartInputIndex.value = null
            _currentTurnDarts.value = arrayOfNulls(3)

            botTurnJob?.cancel()
            botTurnJob = viewModelScope.launch {
                executeCpuBullOffTurn()
            }
        } else {
            // User Throw
            val isScoliaInGame = scoliaRepository.connectionState.value == ScoliaConnectionState.IN_GAME
            _isBullOffOverlayVisible.value = !isScoliaInGame
            _isBotTurnActive.value = false
            _activeDartInputIndex.value = if (isScoliaInGame) null else 0
            _currentTurnDarts.value = arrayOfNulls(3)
        }
    }

    private suspend fun onBullOffDecided(starterId: Long) {
        try {
            val match = tournamentRepository.getMatchById(currentMatchId)
            tournamentRepository.updateMatch(match.copy(starterPlayerId = starterId))
        } catch (exception: Exception) {
            getApplication<Application>().appContainer.reportError("LiveMatchViewModel save starter", exception)
        }

        callerVoiceEngine.announceThrowFirst(getPlayerNumber(starterId))
        _isBullOffOverlayVisible.value = false
        _isBotTurnActive.value = false
        _activeDartInputIndex.value = null
        _currentTurnDarts.value = arrayOfNulls(3)
        triggerBotTurnIfNeeded()
    }

    private suspend fun executeCpuBullOffTurn() {
        try {
            val state = matchEngine.state.value
            if (state.phase != MatchPhase.BULL_OFF) {
                _activeDartInputIndex.value = null
                _isBotTurnActive.value = false
                _isBullOffOverlayVisible.value = false
                return
            }

            val bullOff = checkNotNull(state.bullOffState) { "BullOffState fehlt" }
            val currentThrower = bullOff.currentThrowerId
            val isFirstThrowOfRound = (bullOff.firstThrowScore == null)

            _isBotTurnActive.value = true
            _isBullOffOverlayVisible.value = false
            _activeDartInputIndex.value = null
            _currentTurnDarts.value = arrayOfNulls(3)

            val settingsManager = getApplication<Application>().appContainer.settingsManager
            delay(settingsManager.botDelayFirstDartMs.milliseconds)

            val throwResult = BotThrowGenerator.generateBullOffThrow(
                careerLevel = careerLevel,
                cpuSkill = opponentSkill,
                dailyFormFactor = opponentFormFactor
            )
            val cpuScore = if (throwResult.score == 50 || throwResult.score == 25) throwResult.score else 0
            val outcome = rawScoreToOutcome(cpuScore)

            val hitPoint = DartHitPoint(
                x = throwResult.hitX ?: 0f,
                y = throwResult.hitY ?: 0f,
                isMiss = (cpuScore == 0)
            )
            val sectorStr = when (cpuScore) {
                50 -> "DB"
                25 -> "B"
                else -> "0"
            }
            val dartResult = DartInputResult(
                sector = sectorStr,
                score = cpuScore,
                hitPoint = hitPoint
            )
            _currentTurnDarts.value = arrayOf(dartResult, null, null)
            updateBullOffOutcome(currentThrower, outcome)

            delay(settingsManager.botDelayTakeoutMs.milliseconds)

            _currentTurnDarts.value = arrayOfNulls(3)
            matchEngine.submitBullOffThrow(cpuScore)

            val newState = matchEngine.state.value
            if (newState.phase == MatchPhase.BULL_OFF) {
                if (!isFirstThrowOfRound) {
                    val bullOffState = checkNotNull(newState.bullOffState) { "BullOffState fehlt bei Gleichstand" }
                    appendNextBullOffRound(bullOffState.roundNumber)
                }
                handleBullOffPhase()
            } else if (newState.phase == MatchPhase.IN_PROGRESS) {
                val starterId = matchEngine.state.value.legStarterId
                onBullOffDecided(starterId)
            }
        } catch (exception: Exception) {
            if (exception is CancellationException) throw exception
            getApplication<Application>().appContainer.reportError("LiveMatchViewModel CPU BullOff", exception)
            _isBotTurnActive.value = false
            _isBullOffOverlayVisible.value = false
        }
    }

    private fun rawScoreToOutcome(score: Int): BullOffThrowOutcome {
        return when (score) {
            50 -> BullOffThrowOutcome.BULL
            25 -> BullOffThrowOutcome.OUTER_BULL
            else -> BullOffThrowOutcome.MISS
        }
    }

    private fun updateBullOffOutcome(throwerId: Long, outcome: BullOffThrowOutcome) {
        val state = matchEngine.state.value
        val p1Id = state.player1Stats.playerId
        val currentRounds = _bullOffRounds.value.toMutableList()
        if (currentRounds.isEmpty()) return

        val lastIndex = currentRounds.size - 1
        val lastRound = currentRounds[lastIndex]
        val updatedRound = if (throwerId == p1Id) {
            lastRound.copy(player1Outcome = outcome)
        } else {
            lastRound.copy(player2Outcome = outcome)
        }
        currentRounds[lastIndex] = updatedRound
        _bullOffRounds.value = currentRounds
    }

    private fun appendNextBullOffRound(roundNumber: Int) {
        val currentRounds = _bullOffRounds.value.toMutableList()
        currentRounds.add(
            BullOffRoundUi(
                roundNumber = roundNumber,
                player1Outcome = BullOffThrowOutcome.PENDING,
                player2Outcome = BullOffThrowOutcome.PENDING
            )
        )
        _bullOffRounds.value = currentRounds
    }

    fun openDartInput(index: Int) {
        if (_isBotTurnActive.value) return
        val state = matchEngine.state.value
        if (state.phase == MatchPhase.BULL_OFF) {
            if (state.bullOffState?.currentThrowerId == USER_ID) {
                _activeDartInputIndex.value = 0
                _isBullOffOverlayVisible.value = true
            }
            return
        }
        _activeDartInputIndex.value = index
    }

    fun onDartCardClicked(index: Int) {
        openDartInput(index)
    }

    fun openDartInputFromBoard() {
        if (_isBotTurnActive.value) return
        val state = matchEngine.state.value
        when (state.phase) {
            MatchPhase.BULL_OFF -> {
                if (state.bullOffState?.currentThrowerId == USER_ID && _currentTurnDarts.value[0] == null) {
                    openDartInput(0)
                }
            }
            MatchPhase.IN_PROGRESS -> {
                if (state.activePlayerId == USER_ID && _currentTurnDarts.value.none { it != null }) {
                    openDartInput(0)
                }
            }
            else -> Unit
        }
    }

    fun getDisplayRemainingScores(): Pair<Int, Int> {
        val matchState = matchEngine.state.value
        var p1Score = matchState.player1Stats.remainingScore
        var p2Score = matchState.player2Stats.remainingScore

        val settingsManager = getApplication<Application>().appContainer.settingsManager
        if (matchState.phase == MatchPhase.IN_PROGRESS && settingsManager.liveScores) {
            val validDarts = _currentTurnDarts.value.filterNotNull().map { it.toDartThrowInput() }
            if (validDarts.isNotEmpty()) {
                val eval = matchEngine.evaluateCurrentTurn(validDarts)
                if (matchState.activePlayerId == matchState.player1Stats.playerId) {
                    p1Score = eval.previewRemaining
                } else if (matchState.activePlayerId == matchState.player2Stats.playerId) {
                    p2Score = eval.previewRemaining
                }
            }
        }
        return Pair(p1Score, p2Score)
    }

    fun closeDartInput() {
        if (matchEngine.state.value.phase == MatchPhase.BULL_OFF) {
            // Ausbullen darf nicht manuell geschlossen werden
            return
        }
        _activeDartInputIndex.value = null
    }

    fun onDartSelected(result: DartInputResult) {
        if (_isBotTurnActive.value) return
        val currentState = matchEngine.state.value
        if (currentState.phase == MatchPhase.IN_PROGRESS && currentState.activePlayerId == USER_ID) {
            recordMatchActivity(keepRunning = true)
        }
        if (currentState.phase == MatchPhase.BULL_OFF) {
            val bullOff = checkNotNull(currentState.bullOffState) { "BullOffState fehlt" }
            val currentThrower = bullOff.currentThrowerId
            if (currentThrower != USER_ID) return

            val isFirstThrowOfRound = (bullOff.firstThrowScore == null)
            val outcome = rawScoreToOutcome(result.score)
            updateBullOffOutcome(currentThrower, outcome)
            _isBullOffOverlayVisible.value = false
            _isBotTurnActive.value = true
            _activeDartInputIndex.value = null
            matchEngine.submitBullOffThrow(result.score)

            if (isFirstThrowOfRound) {
                handleBullOffPhase()
            } else {
                // 2. Wurf der Runde durch User -> Warten bei Gleichstand wenn User als naechstes wirft
                val newState = matchEngine.state.value
                if (newState.phase == MatchPhase.BULL_OFF) {
                    val bullOffState = checkNotNull(newState.bullOffState) { "BullOffState fehlt bei Gleichstand" }
                    appendNextBullOffRound(bullOffState.roundNumber)
                    if (bullOffState.currentThrowerId == USER_ID) {
                        _currentTurnDarts.value = arrayOf(result, null, null)
                        _isBullOffOverlayVisible.value = false
                        _activeDartInputIndex.value = null
                        viewModelScope.launch {
                            val settingsManager = getApplication<Application>().appContainer.settingsManager
                            delay(settingsManager.botDelayTakeoutMs.milliseconds)
                            _currentTurnDarts.value = arrayOfNulls(3)
                            _isBotTurnActive.value = false
                            handleBullOffPhase()
                        }
                    } else {
                        _isBotTurnActive.value = false
                        handleBullOffPhase()
                    }
                } else if (newState.phase == MatchPhase.IN_PROGRESS) {
                    val starterId = matchEngine.state.value.legStarterId
                    viewModelScope.launch {
                        onBullOffDecided(starterId)
                    }
                }
            }
        } else if (currentState.phase == MatchPhase.IN_PROGRESS) {
            val currentIndex = _activeDartInputIndex.value ?: return
            val darts = _currentTurnDarts.value.copyOf()
            darts[currentIndex] = result
            _currentTurnDarts.value = darts
            checkAndAnnounceUserScore(darts, isTakeoutFinished = false)

            val validDarts = darts.filterNotNull().map { it.toDartThrowInput() }

            val evaluation = matchEngine.evaluateCurrentTurn(validDarts)
            if (evaluation.isFinishedEarly) {
                _activeDartInputIndex.value = null
            } else {
                val nextIndex = when {
                    currentIndex == 0 && darts[1] == null -> 1
                    currentIndex == 1 && darts[2] == null -> 2
                    else -> null
                }
                _activeDartInputIndex.value = nextIndex
            }
        }
    }

    fun requestCompleteTurn() {
        if (_isBotTurnActive.value) return
        val validResults = _currentTurnDarts.value.filterNotNull()
        if (validResults.isEmpty()) return
        recordMatchActivity(keepRunning = true)

        val dartInputs = validResults.map { it.toDartThrowInput() }

        val evaluation = matchEngine.evaluateCurrentTurn(dartInputs)
        confirmTurnWithCheckoutDarts(checkoutDarts = evaluation.estimatedCheckoutDarts)
    }

    fun confirmTurnWithCheckoutDarts(checkoutDarts: Int) {
        if (_isBotTurnActive.value) return
        val validResults = _currentTurnDarts.value.filterNotNull()
        if (validResults.isEmpty()) return

        val dartInputs = validResults.map { it.toDartThrowInput() }
        commitTurnAndPersist(dartInputs, checkoutDarts)
    }

    private fun commitTurnAndPersist(dartInputs: List<DartThrowInput>, checkoutDarts: Int) {
        hasAnnouncedCurrentUserTurn = false
        val prevState = matchEngine.state.value
        val prevSetNumber = prevState.currentSetNumber
        val prevLegNumberInSet = prevState.currentLegNumber

        val committedRecords = matchEngine.commitTurn(dartInputs, checkoutDartsInTurn = checkoutDarts)
        _currentTurnDarts.value = arrayOfNulls(3)
        _activeDartInputIndex.value = null

        val nextState = matchEngine.state.value
        if (nextState.phase == MatchPhase.MATCH_FINISHED) {
            callerVoiceEngine.announceGameShotMatch()
        } else if (nextState.currentSetNumber > prevSetNumber || nextState.currentLegNumber > prevLegNumberInSet) {
            if (nextState.currentSetNumber > prevSetNumber) {
                callerVoiceEngine.announceGameShotSet(prevSetNumber)
            } else {
                callerVoiceEngine.announceGameShotLeg(prevLegNumberInSet)
            }
            callerVoiceEngine.announceThrowFirst(getPlayerNumber(nextState.legStarterId))
            if (!nextState.activePlayerStats.needsDoubleIn) {
                callerVoiceEngine.announceYouRequire(nextState.activePlayerStats.remainingScore)
            }
        } else {
            if (!nextState.activePlayerStats.needsDoubleIn) {
                callerVoiceEngine.announceYouRequire(nextState.activePlayerStats.remainingScore)
            }
        }

        viewModelScope.launch {
            try {
                val entities = committedRecords.map { rec ->
                    MatchThrowEntity(
                        matchId = currentMatchId,
                        playerId = rec.playerId,
                        setNumber = rec.setNumber,
                        legNumber = rec.legNumber,
                        turnIndex = rec.turnIndex,
                        dartIndex = rec.dartIndex,
                        sector = rec.sector,
                        score = rec.score,
                        hitX = rec.hitX,
                        hitY = rec.hitY,
                        remainingBefore = rec.remainingBefore,
                        remainingAfter = rec.remainingAfter,
                        isBust = rec.isBust,
                        isCheckout = rec.isCheckout,
                        isCheckoutAttempt = rec.isCheckoutAttempt,
                        isLegStarter = rec.isLegStarter
                    )
                }
                tournamentRepository.appendMatchThrows(entities)
            } catch (exception: Exception) {
                getApplication<Application>().appContainer.reportError("LiveMatchViewModel appendMatchThrows", exception)
            }

            if (matchEngine.state.value.phase == MatchPhase.MATCH_FINISHED) {
                finalizeMatch()
            } else {
                triggerBotTurnIfNeeded()
            }
        }
    }

    private fun triggerBotTurnIfNeeded() {
        val state = matchEngine.state.value
        if (state.phase != MatchPhase.IN_PROGRESS || state.activePlayerId == USER_ID) {
            _isBotTurnActive.value = false
            return
        }
        recordMatchActivity(keepRunning = true)

        _isBotTurnActive.value = true
        _activeDartInputIndex.value = null
        _currentTurnDarts.value = arrayOfNulls(3)

        botTurnJob?.cancel()
        botTurnJob = viewModelScope.launch {
            try {
                val activeStats = state.activePlayerStats
                val (isSetDart, isMatchDart) = state.isActivePlayerOnSetOrMatchDart()
                val plan = BotThrowGenerator.generateTurn(
                    remainingScore = activeStats.remainingScore,
                    needsDoubleIn = activeStats.needsDoubleIn,
                    careerLevel = careerLevel,
                    cpuSkill = opponentSkill,
                    dailyFormFactor = opponentFormFactor,
                    isSetDart = isSetDart,
                    isMatchDart = isMatchDart
                )

                val currentDarts = arrayOfNulls<DartInputResult>(3)
                val settingsManager = getApplication<Application>().appContainer.settingsManager

                for ((index, dart) in plan.darts.withIndex()) {
                    val delayMs = if (index == 0) settingsManager.botDelayFirstDartMs else settingsManager.botDelayNextDartMs
                    delay(delayMs.milliseconds)

                    val hitPoint = DartHitPoint(
                        x = dart.hitX ?: 0f,
                        y = dart.hitY ?: 0f,
                        isMiss = (dart.score == 0)
                    )
                    val result = DartInputResult(
                        sector = dart.sector,
                        score = dart.score,
                        hitPoint = hitPoint
                    )
                    currentDarts[index] = result
                    _currentTurnDarts.value = currentDarts.copyOf()
                }

                val eval = matchEngine.evaluateCurrentTurn(plan.darts)
                if (!eval.isCheckout) {
                    val startScore = state.activePlayerStats.remainingScore
                    val botTurnScore = if (eval.isBust) 0 else (startScore - eval.previewRemaining)
                    callerVoiceEngine.announceScore(botTurnScore)
                }

                delay(settingsManager.botDelayTakeoutMs.milliseconds)
                _isBotTurnActive.value = false
                commitTurnAndPersist(plan.darts, plan.checkoutDartsInTurn)
            } catch (exception: Exception) {
                if (exception is CancellationException) throw exception
                getApplication<Application>().appContainer.reportError("LiveMatchViewModel BotTurn", exception)
                _isBotTurnActive.value = false
            }
        }
    }

    fun pauseMatchTimer() {
        if (currentMatchId <= 0L || matchEngine.state.value.phase == MatchPhase.MATCH_FINISHED) return
        recordMatchActivity(keepRunning = false)

        val matchIdToUpdate = currentMatchId
        val newDuration = accumulatedDurationMillis
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val match = tournamentRepository.getMatchById(matchIdToUpdate)
                if (!match.isCompleted) {
                    tournamentRepository.updateMatch(match.copy(durationMillis = newDuration))
                }
            } catch (exception: Exception) {
                getApplication<Application>().appContainer.reportError("LiveMatchViewModel pauseMatchTimer", exception)
            }
        }
    }

    fun resumeMatchTimer() {
        if (currentMatchId <= 0L || matchEngine.state.value.phase == MatchPhase.MATCH_FINISHED) return
        if (lastActivityElapsedRealtime == null) {
            lastActivityElapsedRealtime = SystemClock.elapsedRealtime()
        }
    }

    private suspend fun finalizeMatch() {
        val matchState = matchEngine.state.value
        val p1Stats = matchState.player1Stats
        val p2Stats = matchState.player2Stats
        val isLegFormat = matchState.matchDistance.format == MatchFormatType.LEGS
        val p1Score = if (isLegFormat) p1Stats.legsWon else p1Stats.setsWon
        val p2Score = if (isLegFormat) p2Stats.legsWon else p2Stats.setsWon

        val p1Entity = MatchPlayerStatsEntity(
            matchId = currentMatchId,
            playerId = p1Stats.playerId,
            threeDartAverage = p1Stats.threeDartAverage,
            first9Average = p1Stats.first9Average,
            totalPointsScored = p1Stats.totalPointsScored,
            totalDartsThrown = p1Stats.totalDartsThrown,
            count100Plus = p1Stats.count100Plus,
            count140Plus = p1Stats.count140Plus,
            count180 = p1Stats.count180,
            highFinish = p1Stats.highFinish,
            checkoutAttempts = p1Stats.checkoutAttempts,
            checkoutsHit = p1Stats.checkoutsHit,
            setsWon = p1Stats.setsWon,
            setsLost = p2Stats.setsWon,
            legsWon = p1Stats.totalLegsWon,
            legsLost = p1Stats.totalLegsLost,
            bestLegDarts = p1Stats.bestLegDarts,
            worstLegDarts = p1Stats.worstLegDarts,
            pointsTill170 = p1Stats.pointsTill170,
            dartsTill170 = p1Stats.dartsTill170,
            pointsTill100 = p1Stats.pointsTill100,
            dartsTill100 = p1Stats.dartsTill100,
            count60Plus = p1Stats.count60Plus,
            count80Plus = p1Stats.count80Plus,
            count120Plus = p1Stats.count120Plus,
            count160Plus = p1Stats.count160Plus,
            count100PlusFinishes = p1Stats.count100PlusFinishes,
            legsWonAgainstThrow = p1Stats.legsWonAgainstThrow,
            pointsFirst9 = p1Stats.first9Points,
            dartsFirst9 = p1Stats.first9Darts
        )
        val p2Entity = MatchPlayerStatsEntity(
            matchId = currentMatchId,
            playerId = p2Stats.playerId,
            threeDartAverage = p2Stats.threeDartAverage,
            first9Average = p2Stats.first9Average,
            totalPointsScored = p2Stats.totalPointsScored,
            totalDartsThrown = p2Stats.totalDartsThrown,
            count100Plus = p2Stats.count100Plus,
            count140Plus = p2Stats.count140Plus,
            count180 = p2Stats.count180,
            highFinish = p2Stats.highFinish,
            checkoutAttempts = p2Stats.checkoutAttempts,
            checkoutsHit = p2Stats.checkoutsHit,
            setsWon = p2Stats.setsWon,
            setsLost = p1Stats.setsWon,
            legsWon = p2Stats.totalLegsWon,
            legsLost = p2Stats.totalLegsLost,
            bestLegDarts = p2Stats.bestLegDarts,
            worstLegDarts = p2Stats.worstLegDarts,
            pointsTill170 = p2Stats.pointsTill170,
            dartsTill170 = p2Stats.dartsTill170,
            pointsTill100 = p2Stats.pointsTill100,
            dartsTill100 = p2Stats.dartsTill100,
            count60Plus = p2Stats.count60Plus,
            count80Plus = p2Stats.count80Plus,
            count120Plus = p2Stats.count120Plus,
            count160Plus = p2Stats.count160Plus,
            count100PlusFinishes = p2Stats.count100PlusFinishes,
            legsWonAgainstThrow = p2Stats.legsWonAgainstThrow,
            pointsFirst9 = p2Stats.first9Points,
            dartsFirst9 = p2Stats.first9Darts
        )

        recordMatchActivity(keepRunning = false)
        val totalDurationMillis = accumulatedDurationMillis

        try {
            completeMatchUseCase.completeLiveMatch(
                matchId = currentMatchId,
                player1Score = p1Score,
                player2Score = p2Score,
                stats = listOf(p1Entity, p2Entity),
                durationMillis = totalDurationMillis
            )
        } catch (exception: Exception) {
            getApplication<Application>().appContainer.reportError("LiveMatchViewModel Match-Abschluss", exception)
        }

        val winnerId = matchState.winnerId
        val isSetFormat = matchState.matchDistance.format != MatchFormatType.LEGS
        val p1Ui = checkNotNull(_player1Ui.value) { "Player 1 UIInfo darf beim Match-Abschluss nicht null sein" }
        val p2Ui = checkNotNull(_player2Ui.value) { "Player 2 UIInfo darf beim Match-Abschluss nicht null sein" }

        _uiEvent.emit(
            LiveMatchUiEvent.ShowMatchFinishedDialog(
                p1Stats = p1Entity,
                p2Stats = p2Entity,
                player1Ui = p1Ui,
                player2Ui = p2Ui,
                winnerId = winnerId,
                isSetFormat = isSetFormat,
                tournamentName = currentTournamentName,
                roundDisplayName = currentRoundDisplayName,
                durationMillis = totalDurationMillis
            )
        )
    }

    fun rewindLegToTurn(targetTurnIndex: Int) {
        if (_isBotTurnActive.value || matchEngine.state.value.phase != MatchPhase.IN_PROGRESS) return
        require(targetTurnIndex > 0) { "Ungültiger targetTurnIndex: $targetTurnIndex" }
        recordMatchActivity(keepRunning = true)

        callerVoiceEngine.clearQueue()
        hasAnnouncedCurrentUserTurn = false
        botTurnJob?.cancel()
        viewModelScope.launch {
            try {
                tournamentRepository.runInTransaction {
                    val currentState = matchEngine.state.value
                    val currentSetNumber = currentState.currentSetNumber
                    val currentLegNumber = currentState.currentLegNumber
                    val player1Id = currentState.player1Stats.playerId
                    val player2Id = currentState.player2Stats.playerId
                    val matchDistance = currentState.matchDistance

                    val match = tournamentRepository.getMatchById(currentMatchId)

                    val allThrows = tournamentRepository.getThrowsForMatch(currentMatchId)
                    val targetTurnThrows = allThrows.filter {
                        it.setNumber == currentSetNumber &&
                            it.legNumber == currentLegNumber &&
                            it.playerId == USER_ID &&
                            it.turnIndex == targetTurnIndex
                    }
                    require(targetTurnThrows.isNotEmpty()) {
                        "Keine Würfe für Turn $targetTurnIndex in Satz $currentSetNumber, Leg $currentLegNumber gefunden"
                    }

                    val firstThrowIdToDelete = targetTurnThrows.first().id
                    tournamentRepository.deleteThrowsFromId(
                        matchId = currentMatchId,
                        setNumber = currentSetNumber,
                        legNumber = currentLegNumber,
                        firstThrowIdToDelete = firstThrowIdToDelete
                    )

                    val remainingThrows = tournamentRepository.getThrowsForMatch(currentMatchId)

                    if (remainingThrows.isNotEmpty()) {
                        val savedDartRecords = remainingThrows.map { entity ->
                            CommittedDartRecord(
                                playerId = entity.playerId,
                                setNumber = entity.setNumber,
                                legNumber = entity.legNumber,
                                turnIndex = entity.turnIndex,
                                dartIndex = entity.dartIndex,
                                sector = entity.sector,
                                score = entity.score,
                                hitX = entity.hitX,
                                hitY = entity.hitY,
                                remainingBefore = entity.remainingBefore,
                                remainingAfter = entity.remainingAfter,
                                isBust = entity.isBust,
                                isCheckout = entity.isCheckout,
                                isCheckoutAttempt = entity.isCheckoutAttempt,
                                isLegStarter = entity.isLegStarter
                            )
                        }
                        matchEngine.restoreFromThrows(
                            player1Id = player1Id,
                            player2Id = player2Id,
                            matchDistance = matchDistance,
                            savedThrows = savedDartRecords
                        )
                    } else {
                        val starterId = requireNotNull(match.starterPlayerId) { "starterPlayerId darf nicht null sein" }
                        matchEngine.startMatchWithStarter(
                            player1Id = player1Id,
                            player2Id = player2Id,
                            starterPlayerId = starterId,
                            matchDistance = matchDistance
                        )
                    }

                    val newDarts = arrayOfNulls<DartInputResult>(3)
                    for ((index, entity) in targetTurnThrows.withIndex()) {
                        if (index < 3) {
                            newDarts[index] = DartInputResult(
                                sector = entity.sector,
                                score = entity.score,
                                hitPoint = DartHitPoint(
                                    x = entity.hitX ?: 0f,
                                    y = entity.hitY ?: 0f,
                                    isMiss = (entity.score == 0)
                                )
                            )
                        }
                    }

                    _currentTurnDarts.value = newDarts
                    checkAndAnnounceUserScore(newDarts, isTakeoutFinished = false)
                    _activeDartInputIndex.value = null
                    _isBotTurnActive.value = false
                }
            } catch (exception: Exception) {
                if (exception is CancellationException) throw exception
                getApplication<Application>().appContainer.reportError("LiveMatchViewModel rewindLegToTurn", exception)
            }
        }
    }

    override fun onCleared() {
        botTurnJob?.cancel()
        callerVoiceEngine.clearQueue()
        super.onCleared()
    }
}
