package com.walkon.app.ui.tournament

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.walkon.app.R
import com.walkon.app.appContainer
import com.walkon.app.data.db.CareerWithProfile
import com.walkon.app.data.db.MatchPlayerStatsEntity
import com.walkon.app.data.db.PLACEHOLDER_OPEN_DRAW_ID
import com.walkon.app.data.db.Player
import com.walkon.app.data.db.Tournament
import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.data.db.TournamentParticipant
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.MatchDistancePreset
import com.walkon.app.domain.enums.MatchFormatType
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.domain.model.Country
import com.walkon.app.domain.model.HeadToHeadStats
import com.walkon.app.domain.model.TournamentRoundPhase
import com.walkon.app.domain.usecase.QualificationHelper
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.enums.RoundStatus
import com.walkon.app.ui.model.EntrantGroupInfo
import com.walkon.app.ui.model.GrandSlamGroupItem
import com.walkon.app.ui.model.MatchUiModel
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.ui.model.PrizeMoneyItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

sealed interface TournamentDetailState {
    object Loading : TournamentDetailState

    data class Preview(
        val tournament: Tournament,
        val event: TournamentEvent,
        val host: String,
        val hostCountryCode: String,
        val totalPrizeFundText: String,
        val prizeMoneyItems: List<PrizeMoneyItem>,
        val isNextPlanned: Boolean,
        val careerName: String,
        val seasonNumber: Int,
        val matchDistancePreset: MatchDistancePreset = MatchDistancePreset.DEFAULT,
        val participantGroups: List<EntrantGroupInfo> = emptyList(),
        val isParticipantsFrozen: Boolean = false,
        val openQualifierSlotsText: String? = null
    ) : TournamentDetailState

    data class Active(
        val tournament: Tournament,
        val event: TournamentEvent,
        val host: String,
        val hostCountryCode: String,
        val totalPrizeFundText: String,
        val activeRoundDisplayName: String,
        val availableRounds: List<String>,
        val availableRoundDisplayNames: List<String>,
        val selectedRoundIndex: Int,
        val availableGroups: List<String>,
        val selectedGroupIndex: Int,
        val matches: List<MatchUiModel>,
        val allRoundsMatches: List<List<MatchUiModel>>,
        val prizeMoneyItems: List<PrizeMoneyItem>,
        val isCurrentRoundCompleted: Boolean,
        val isSelectedRoundPlayable: Boolean,
        val canAdvanceRound: Boolean,
        val careerName: String,
        val seasonNumber: Int,
        val matchDistancePreset: MatchDistancePreset = MatchDistancePreset.DEFAULT,
        val isOpenDrawInfoVisible: Boolean = false,
        val prevRoundDisplayName: String = "",
        val openEntrantsGroups: List<EntrantGroupInfo> = emptyList(),
        val roundStatuses: List<RoundStatus> = emptyList(),
        val grandSlamGroupStandings: Map<String, List<GrandSlamGroupItem>> = emptyMap(),
        val hasOpenCpuMatchesInActiveRound: Boolean = false,
        val openDrawInfoMap: Map<Int, Pair<String, List<EntrantGroupInfo>>> = emptyMap(),
        val isFinalRound: Boolean = false,
        val participantGroups: List<EntrantGroupInfo> = emptyList(),
        val isParticipantsFrozen: Boolean = false,
        val openQualifierSlotsText: String? = null,
        val nextPlayableUserMatchId: Long? = null,
        val isNextUserMatchStarted: Boolean = false
    ) : TournamentDetailState

    data class Review(
        val tournament: Tournament,
        val event: TournamentEvent,
        val host: String,
        val hostCountryCode: String,
        val totalPrizeFundText: String,
        val winner: PlayerUiInfo,
        val userReachedRoundText: String,
        val userEarnedPrizeMoneyText: String,
        val availableRounds: List<String>,
        val availableRoundDisplayNames: List<String>,
        val selectedRoundIndex: Int,
        val availableGroups: List<String>,
        val selectedGroupIndex: Int,
        val matches: List<MatchUiModel>,
        val allRoundsMatches: List<List<MatchUiModel>>,
        val prizeMoneyItems: List<PrizeMoneyItem>,
        val careerName: String,
        val isQualifier: Boolean = false,
        val qualifierWinners: List<PlayerUiInfo>? = emptyList(),
        val seasonNumber: Int,
        val matchDistancePreset: MatchDistancePreset = MatchDistancePreset.DEFAULT,
        val grandSlamGroupStandings: Map<String, List<GrandSlamGroupItem>> = emptyMap(),
        val participantGroups: List<EntrantGroupInfo> = emptyList(),
        val isParticipantsFrozen: Boolean = false,
        val openQualifierSlotsText: String? = null
    ) : TournamentDetailState

    data class Error(val message: String) : TournamentDetailState
}

sealed interface TournamentDetailUiEvent {
    data class ShowMatchStatsDialog(
        val player1Stats: MatchPlayerStatsEntity,
        val player2Stats: MatchPlayerStatsEntity,
        val player1Ui: PlayerUiInfo,
        val player2Ui: PlayerUiInfo,
        val winnerId: Long?,
        val isSetFormat: Boolean,
        val tournamentName: String,
        val roundDisplayName: String,
        val durationMillis: Long = 0L
    ) : TournamentDetailUiEvent
}

data class HeadToHeadUiData(
    val stats: HeadToHeadStats,
    val player1Ui: PlayerUiInfo,
    val player2Ui: PlayerUiInfo,
    val tournamentName: String,
    val roundDisplayName: String
)

/**
 * ViewModel managing UI state and user interactions for tournament details.
 */
class TournamentDetailViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    private val settingsManager = application.appContainer.settingsManager
    private val tournamentRepository = application.appContainer.tournamentRepository
    private val seasonRepository = application.appContainer.seasonRepository
    private val playerRepository = application.appContainer.playerRepository
    private val careerRepository = application.appContainer.careerRepository

    private val advanceTournamentRoundUseCase = application.appContainer.advanceTournamentRoundUseCase
    private val tournamentProgressionUseCase = application.appContainer.tournamentProgressionUseCase
    private val tournamentQualificationUseCase = application.appContainer.tournamentQualificationUseCase
    private val calculateGroupStandingsUseCase = application.appContainer.calculateGroupStandingsUseCase
    private val getTournamentSummaryUseCase = application.appContainer.getTournamentSummaryUseCase
    private val getHeadToHeadStatsUseCase = application.appContainer.getHeadToHeadStatsUseCase

    private val _uiState = MutableStateFlow<TournamentDetailState>(TournamentDetailState.Loading)
    val uiState: StateFlow<TournamentDetailState> = _uiState.asStateFlow()

    private val _uiEvent = MutableSharedFlow<TournamentDetailUiEvent>(extraBufferCapacity = 1)
    val uiEvent: SharedFlow<TournamentDetailUiEvent> = _uiEvent.asSharedFlow()

    private val simulationController = TournamentSimulationController(viewModelScope, getApplication<Application>().appContainer)
    val simulationOverlayState: StateFlow<SimulationOverlayState?> = simulationController.simulationOverlayState

    companion object {
        private const val KEY_TOURNAMENT_ID = "state_tournament_id"
        private const val KEY_CAREER_ID = "state_career_id"
        private const val KEY_SELECTED_ROUND_INDEX = "state_selected_round_index"
        private const val KEY_SELECTED_GROUP_INDEX = "state_selected_group_index"
        private const val KEY_HAS_USER_SELECTED_ROUND = "state_has_user_selected_round"
    }

    private var currentTournamentId: Long = savedStateHandle.get<Long>(KEY_TOURNAMENT_ID) ?: -1L
    private var currentCareerId: Long = -1L

    private var hasUserSelectedRound: Boolean
        get() = savedStateHandle.get<Boolean>(KEY_HAS_USER_SELECTED_ROUND) ?: false
        set(value) {
            savedStateHandle[KEY_HAS_USER_SELECTED_ROUND] = value
        }

    private val selectedRoundIndexFlow = savedStateHandle.getStateFlow(KEY_SELECTED_ROUND_INDEX, 0)
    private val selectedGroupIndexFlow = savedStateHandle.getStateFlow(KEY_SELECTED_GROUP_INDEX, 0)
    private var loadJob: Job? = null

    init {
        if (currentTournamentId > 0L) {
            val careerId = savedStateHandle.get<Long>(KEY_CAREER_ID) ?: -1L
            if (careerId > 0L) {
                loadTournament(currentTournamentId, careerId)
            } else {
                viewModelScope.launch {
                    try {
                        val tournament = tournamentRepository.getTournamentById(currentTournamentId)
                        val season = seasonRepository.getSeasonById(tournament.seasonId)
                        loadTournament(currentTournamentId, season.careerId)
                    } catch (e: Exception) {
                        getApplication<Application>().appContainer.reportError("Turnier laden", e)
                        _uiState.value = TournamentDetailState.Error(e.message ?: getApplication<Application>().getString(R.string.error_unknown))
                    }
                }
            }
        }
    }

    val autoSimulateCpu: Boolean get() = settingsManager.autoSimulateCpu
    val autoAdvanceRound: Boolean get() = settingsManager.autoAdvanceRound

    /**
     * Lädt ein Turnier und initialisiert den reaktiven UI-State.
     */
    fun loadTournament(tournamentId: Long, careerId: Long) {
        this.currentTournamentId = tournamentId
        this.currentCareerId = careerId
        savedStateHandle[KEY_TOURNAMENT_ID] = tournamentId
        savedStateHandle[KEY_CAREER_ID] = careerId
        hasUserSelectedRound = false

        observeTournament(tournamentId, showLoading = true)
    }

    /**
     * Lädt die Turnierdaten samt aktuellem Karriere-/Profilstand neu,
     * ohne die vom Benutzer gewählte Runde zurückzusetzen.
     */
    fun refreshTournamentData() {
        if (currentTournamentId > 0L && currentCareerId > 0L) {
            observeTournament(currentTournamentId, showLoading = false)
        }
    }

    private fun observeTournament(tournamentId: Long, showLoading: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (showLoading) {
                _uiState.value = TournamentDetailState.Loading
            }
            try {
                val targetTournament = tournamentRepository.getTournamentById(tournamentId)

                combine(
                    tournamentRepository.getTournamentsForSeason(targetTournament.seasonId),
                    tournamentRepository.getMatchesForTournament(tournamentId),
                    selectedRoundIndexFlow,
                    selectedGroupIndexFlow,
                    simulationOverlayState
                ) { tournaments, matches, _, _, overlayState ->
                    if (overlayState != null) null
                    else {
                        val updatedTournament = tournaments.find { it.id == tournamentId } ?: targetTournament
                        val event = TournamentEvent.valueOf(updatedTournament.type)
                        Triple(updatedTournament, event, matches)
                    }
                }.filterNotNull().collect { triple ->
                    val tournament = triple.first
                    val event = triple.second
                    val matches = triple.third
                    val allTournaments = tournamentRepository.getTournamentsListForSeason(tournament.seasonId)
                    val careerWithProfile = careerRepository.getCareerById(currentCareerId)
                    val careerName = careerWithProfile.career.name
                    val seasonNumber = careerWithProfile.career.season

                    if (tournament.isCompleted) {
                        buildReviewState(tournament, event, matches, careerName, seasonNumber, careerWithProfile)
                    } else if (matches.isEmpty()) {
                        buildPreviewState(tournament, event, allTournaments, careerName, seasonNumber, careerWithProfile)
                    } else {
                        buildActiveState(tournament, event, matches, careerName, seasonNumber, careerWithProfile)
                    }
                }
            } catch (e: Exception) {
                getApplication<Application>().appContainer.reportError("Turnier laden", e)
                _uiState.value = TournamentDetailState.Error(e.message ?: getApplication<Application>().getString(R.string.error_unknown))
            }
        }
    }

    /**
     * Baut den Preview-State für ein noch nicht gestartetes Turnier auf.
     */
    private suspend fun buildPreviewState(
        tournament: Tournament,
        event: TournamentEvent,
        allTournaments: List<Tournament>,
        careerName: String,
        seasonNumber: Int,
        careerWithProfile: CareerWithProfile
    ) {
        val host = TournamentUiHelper.getTournamentCity(tournament.hostCity)
        val eventRules = seasonRepository.getEventRulesForSeason(tournament.seasonId)
        val totalPrize = event.getEffectiveTotalPrizeFund(eventRules)
        val totalPrizeText = if (totalPrize > 0) {
            getApplication<Application>().getString(R.string.tournament_total_prize_fund_format, totalPrize.toLong())
        } else {
            getApplication<Application>().getString(R.string.tournament_qualifying_no_prize)
        }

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
            careerId = currentCareerId
        )
        val participantData = TournamentDetailMapper.buildParticipantPreviewUiData(
            context = getApplication(),
            event = event,
            previewResult = previewResult,
            allPlayersMap = allPlayersMap,
            careerWithProfile = careerWithProfile
        )
        val preset = MatchDistancePreset.fromName(careerWithProfile.career.matchDistancePreset)

        _uiState.value = TournamentDetailState.Preview(
            tournament = tournament,
            event = event,
            host = host,
            hostCountryCode = tournament.hostCountry,
            totalPrizeFundText = totalPrizeText,
            prizeMoneyItems = getPrizeMoneyItems(tournament, event, preset),
            isNextPlanned = isNextPlanned,
            careerName = careerName,
            seasonNumber = seasonNumber,
            matchDistancePreset = preset,
            participantGroups = participantData.participantGroups,
            isParticipantsFrozen = participantData.isParticipantsFrozen || (isNextPlanned && event.qualifierEventForMain == null),
            openQualifierSlotsText = participantData.openQualifierSlotsText
        )
    }

    /**
     * Baut den Active-State für ein laufendes Turnier auf.
     */
    private suspend fun buildActiveState(
        tournament: Tournament,
        event: TournamentEvent,
        allMatches: List<TournamentMatch>,
        careerName: String,
        seasonNumber: Int,
        careerWithProfile: CareerWithProfile
    ) {
        val eventRules = seasonRepository.getEventRulesForSeason(tournament.seasonId)
        val totalPrize = event.getEffectiveTotalPrizeFund(eventRules)
        val totalPrizeText = if (totalPrize > 0) {
            getApplication<Application>().getString(R.string.tournament_total_prize_fund_format, totalPrize.toLong())
        } else {
            getApplication<Application>().getString(R.string.tournament_qualifying_no_prize)
        }
        val availableRounds = QualificationHelper.getRoundSequenceKeys(event, allMatches)
        val availableRoundDisplayNames = availableRounds.map { TournamentUiHelper.getDisplayRoundName(it, getApplication()) }

        val progressState = advanceTournamentRoundUseCase.evaluateTournamentState(currentTournamentId)

        val nextUserMatch = progressState?.nextPlayableUserMatchId?.let { nextId ->
            allMatches.find { it.id == nextId }
        }
        val isNextUserMatchStarted = nextUserMatch != null && (
            nextUserMatch.starterPlayerId != null ||
            tournamentRepository.getThrowsForMatch(nextUserMatch.id).isNotEmpty()
        )

        if (!hasUserSelectedRound && progressState?.activeRoundKey != null) {
            val activeIndex = availableRounds.indexOf(progressState.activeRoundKey)
            if (activeIndex != -1) savedStateHandle[KEY_SELECTED_ROUND_INDEX] = activeIndex
        }

        if (selectedRoundIndexFlow.value !in availableRounds.indices) {
            savedStateHandle[KEY_SELECTED_ROUND_INDEX] = 0
        }

        val currentRoundKey = availableRounds.getOrNull(selectedRoundIndexFlow.value) ?: ""
        val dbMatchesForRound = allMatches.filter { it.round == currentRoundKey }
        val isCurrentRoundCompleted = dbMatchesForRound.isNotEmpty() && dbMatchesForRound.all { it.isCompleted }

        val activeRoundDisplayName = progressState?.activeRoundKey?.let {
            TournamentUiHelper.getDisplayRoundName(it, getApplication())
        } ?: availableRoundDisplayNames.firstOrNull() ?: ""

        val canAdvanceRound = progressState?.canAdvanceRound ?: false
        val isFinalRound = progressState?.isFinalRound ?: false
        val hasOpenCpuMatchesInActiveRound = progressState?.hasOpenCpuMatchesInActiveRound ?: false

        val roundStatuses = availableRounds.map { roundKey ->
            when (progressState?.roundPhaseKeys?.get(roundKey)) {
                TournamentRoundPhase.COMPLETED -> RoundStatus.COMPLETED
                TournamentRoundPhase.ACTIVE -> RoundStatus.ACTIVE
                TournamentRoundPhase.PENDING, null -> RoundStatus.PENDING
            }
        }

        val isUkOpenUngenerated = isOpenDrawRoundPending(event, currentRoundKey, dbMatchesForRound)

        val isOpenDrawEvent = (event == TournamentEvent.UK_OPEN || event == TournamentEvent.EUROPEAN_OPEN)
        val preloadedParticipants = if (isOpenDrawEvent) tournamentRepository.getParticipantsForTournament(currentTournamentId) else null
        val preloadedPlayers = if (isOpenDrawEvent) playerRepository.getAllPlayersList() else null

        val openDrawInfoMap = mutableMapOf<Int, Pair<String, List<EntrantGroupInfo>>>()
        for ((roundIndex, roundKey) in availableRounds.withIndex()) {
            val matchesInRound = allMatches.filter { it.round == roundKey }
            if (isOpenDrawRoundPending(event, roundKey, matchesInRound)) {
                val prevName = availableRoundDisplayNames.getOrNull(roundIndex - 1) ?: ""
                val groups = getUkOpenEntrantGroups(
                    tournamentId = currentTournamentId,
                    roundKey = roundKey,
                    allMatches = allMatches,
                    event = event,
                    preloadedParticipants = preloadedParticipants,
                    preloadedPlayers = preloadedPlayers
                )
                openDrawInfoMap[roundIndex] = prevName to groups
            }
        }

        val openEntrantsGroups = if (isUkOpenUngenerated) {
            openDrawInfoMap[selectedRoundIndexFlow.value]?.second ?: getUkOpenEntrantGroups(
                tournamentId = currentTournamentId,
                roundKey = currentRoundKey,
                allMatches = allMatches,
                event = event,
                preloadedParticipants = preloadedParticipants,
                preloadedPlayers = preloadedPlayers
            )
        } else emptyList()

        val availableGroups = if (event == TournamentEvent.GRAND_SLAM_OF_DARTS) ('A'..'P').map { it.toString() } else emptyList()
        val isGrandSlamGroup = (event == TournamentEvent.GRAND_SLAM_OF_DARTS && currentRoundKey == TournamentRound.GROUP.name)

        if (isGrandSlamGroup && selectedGroupIndexFlow.value !in availableGroups.indices) {
            savedStateHandle[KEY_SELECTED_GROUP_INDEX] = 0
        }

        val filteredMatches = if (isGrandSlamGroup && availableGroups.isNotEmpty()) {
            dbMatchesForRound.filter { it.groupName == availableGroups[selectedGroupIndexFlow.value] }
        } else dbMatchesForRound

        val allPlayersMap = (preloadedPlayers ?: playerRepository.getAllPlayersList()).associateBy { it.id }
        val seededPlayerMap = getSeededPlayerMap(event, tournament.seasonId, tournament.id)

        val matchUiModels = TournamentDetailMapper.buildRoundMatchUiModels(
            context = getApplication(),
            matches = filteredMatches,
            roundKey = currentRoundKey,
            event = event,
            careerWithProfile = careerWithProfile,
            allPlayersMap = allPlayersMap,
            seededPlayerMap = seededPlayerMap
        )

        val isSelectedRoundPlayable = dbMatchesForRound.isNotEmpty() && dbMatchesForRound.any { !it.isCompleted }
        val prevRoundDisplayName = if (selectedRoundIndexFlow.value > 0) {
            availableRoundDisplayNames.getOrNull(selectedRoundIndexFlow.value - 1) ?: ""
        } else ""

        val allRoundsMatches = TournamentDetailMapper.buildAllRoundsMatches(
            context = getApplication(),
            availableRounds = availableRounds,
            allMatches = allMatches,
            event = event,
            careerWithProfile = careerWithProfile,
            allPlayersMap = allPlayersMap,
            seededPlayerMap = seededPlayerMap
        )

        val grandSlamGroupStandings = if (event == TournamentEvent.GRAND_SLAM_OF_DARTS) {
            calculateGrandSlamGroupStandings(allMatches, careerWithProfile, allPlayersMap, tournament.seasonId, tournament.id)
        } else emptyMap()

        val previewResult = tournamentQualificationUseCase.getPreviewParticipants(
            tournament = tournament,
            seasonId = tournament.seasonId,
            careerId = currentCareerId
        )
        val participantData = TournamentDetailMapper.buildParticipantPreviewUiData(
            context = getApplication(),
            event = event,
            previewResult = previewResult,
            allPlayersMap = allPlayersMap,
            careerWithProfile = careerWithProfile
        )
        val preset = MatchDistancePreset.fromName(careerWithProfile.career.matchDistancePreset)

        _uiState.value = TournamentDetailState.Active(
            tournament = tournament,
            event = event,
            host = TournamentUiHelper.getTournamentCity(tournament.hostCity),
            hostCountryCode = tournament.hostCountry,
            totalPrizeFundText = totalPrizeText,
            activeRoundDisplayName = activeRoundDisplayName,
            availableRounds = availableRounds,
            availableRoundDisplayNames = availableRoundDisplayNames,
            selectedRoundIndex = selectedRoundIndexFlow.value,
            availableGroups = availableGroups,
            selectedGroupIndex = selectedGroupIndexFlow.value,
            matches = matchUiModels,
            allRoundsMatches = allRoundsMatches,
            prizeMoneyItems = getPrizeMoneyItems(tournament, event, preset),
            isCurrentRoundCompleted = isCurrentRoundCompleted,
            isSelectedRoundPlayable = isSelectedRoundPlayable,
            canAdvanceRound = canAdvanceRound,
            careerName = careerName,
            seasonNumber = seasonNumber,
            matchDistancePreset = preset,
            isOpenDrawInfoVisible = isUkOpenUngenerated,
            prevRoundDisplayName = prevRoundDisplayName,
            openEntrantsGroups = openEntrantsGroups,
            roundStatuses = roundStatuses,
            grandSlamGroupStandings = grandSlamGroupStandings,
            hasOpenCpuMatchesInActiveRound = hasOpenCpuMatchesInActiveRound,
            openDrawInfoMap = openDrawInfoMap,
            isFinalRound = isFinalRound,
            participantGroups = participantData.participantGroups,
            isParticipantsFrozen = participantData.isParticipantsFrozen,
            openQualifierSlotsText = participantData.openQualifierSlotsText,
            nextPlayableUserMatchId = progressState?.nextPlayableUserMatchId,
            isNextUserMatchStarted = isNextUserMatchStarted
        )
    }

    /**
     * Baut den Review-State für ein beendetes Turnier auf.
     */
    private suspend fun buildReviewState(
        tournament: Tournament,
        event: TournamentEvent,
        allMatches: List<TournamentMatch>,
        careerName: String,
        seasonNumber: Int,
        careerWithProfile: CareerWithProfile
    ) {
        val eventRules = seasonRepository.getEventRulesForSeason(tournament.seasonId)
        val totalPrize = event.getEffectiveTotalPrizeFund(eventRules)
        val totalPrizeText = if (totalPrize > 0) {
            getApplication<Application>().getString(R.string.tournament_total_prize_fund_format, totalPrize.toLong())
        } else {
            getApplication<Application>().getString(R.string.tournament_qualifying_no_prize)
        }
        val finalMatch = allMatches.find { it.round == TournamentRound.F.name } ?: allMatches.lastOrNull()
        val allPlayersMap = playerRepository.getAllPlayersList().associateBy { it.id }

        val winnerId = finalMatch?.winnerId
        val winner = if (winnerId != null) {
            UIHelper.resolvePlayerUiInfo(
                playerId = winnerId,
                player = allPlayersMap[winnerId],
                careerWithProfile = careerWithProfile
            )
        } else PlayerUiInfo(name = getApplication<Application>().getString(R.string.player_name_unknown), countryCode = Country.DEFAULT_CODE)

        val userPlacement = tournamentRepository.getPlacementsListForTournament(tournament.id).find { it.playerId == USER_ID }
        val userReachedRound = userPlacement?.reachedRound
        val userReachedRoundText = if (userReachedRound != null) {
            TournamentUiHelper.getDisplayRoundName(userReachedRound, getApplication())
        } else getApplication<Application>().getString(R.string.tournament_review_not_qualified)

        val userEarnedPrizeMoneyText = if (userPlacement != null && userPlacement.prizeMoney > 0) {
            getApplication<Application>().getString(R.string.prize_money_format, userPlacement.prizeMoney)
        } else "£0"

        val availableRounds = QualificationHelper.getRoundSequenceKeys(event, allMatches)

        if (!hasUserSelectedRound || selectedRoundIndexFlow.value !in availableRounds.indices) {
            savedStateHandle[KEY_SELECTED_ROUND_INDEX] = availableRounds.lastIndex.coerceAtLeast(0)
        }

        val currentRoundKey = availableRounds.getOrNull(selectedRoundIndexFlow.value) ?: ""
        val availableRoundDisplayNames = availableRounds.map { TournamentUiHelper.getDisplayRoundName(it, getApplication()) }
        val dbMatchesForRound = allMatches.filter { it.round == currentRoundKey }

        val availableGroups = if (event == TournamentEvent.GRAND_SLAM_OF_DARTS) ('A'..'P').map { it.toString() } else emptyList()
        val isGrandSlamGroup = (event == TournamentEvent.GRAND_SLAM_OF_DARTS && currentRoundKey == TournamentRound.GROUP.name)

        if (isGrandSlamGroup && selectedGroupIndexFlow.value !in availableGroups.indices) {
            savedStateHandle[KEY_SELECTED_GROUP_INDEX] = 0
        }

        val filteredMatches = if (isGrandSlamGroup && availableGroups.isNotEmpty()) {
            dbMatchesForRound.filter { it.groupName == availableGroups[selectedGroupIndexFlow.value] }
        } else dbMatchesForRound

        val isQualifier = event.isQualifier
        val qualifierWinners = if (isQualifier) {
            allMatches.filter { it.round == TournamentRound.QUAL_FINAL.name }.sortedBy { it.matchIndex }.mapNotNull { match ->
                val wId = match.winnerId ?: return@mapNotNull null
                UIHelper.resolvePlayerUiInfo(
                    playerId = wId,
                    player = allPlayersMap[wId],
                    careerWithProfile = careerWithProfile
                )
            }
        } else null

        val seededPlayerMap = getSeededPlayerMap(event, tournament.seasonId, tournament.id)

        val matchUiModels = TournamentDetailMapper.buildRoundMatchUiModels(
            context = getApplication(),
            matches = filteredMatches,
            roundKey = currentRoundKey,
            event = event,
            careerWithProfile = careerWithProfile,
            allPlayersMap = allPlayersMap,
            seededPlayerMap = seededPlayerMap
        )

        val allRoundsMatches = TournamentDetailMapper.buildAllRoundsMatches(
            context = getApplication(),
            availableRounds = availableRounds,
            allMatches = allMatches,
            event = event,
            careerWithProfile = careerWithProfile,
            allPlayersMap = allPlayersMap,
            seededPlayerMap = seededPlayerMap
        )

        val grandSlamGroupStandings = if (event == TournamentEvent.GRAND_SLAM_OF_DARTS) {
            calculateGrandSlamGroupStandings(allMatches, careerWithProfile, allPlayersMap, tournament.seasonId, tournament.id)
        } else emptyMap()

        val previewResult = tournamentQualificationUseCase.getPreviewParticipants(
            tournament = tournament,
            seasonId = tournament.seasonId,
            careerId = currentCareerId
        )
        val participantData = TournamentDetailMapper.buildParticipantPreviewUiData(
            context = getApplication(),
            event = event,
            previewResult = previewResult,
            allPlayersMap = allPlayersMap,
            careerWithProfile = careerWithProfile
        )
        val preset = MatchDistancePreset.fromName(careerWithProfile.career.matchDistancePreset)

        _uiState.value = TournamentDetailState.Review(
            tournament = tournament,
            event = event,
            host = TournamentUiHelper.getTournamentCity(tournament.hostCity),
            hostCountryCode = tournament.hostCountry,
            totalPrizeFundText = totalPrizeText,
            winner = winner,
            userReachedRoundText = userReachedRoundText,
            userEarnedPrizeMoneyText = userEarnedPrizeMoneyText,
            availableRounds = availableRounds,
            availableRoundDisplayNames = availableRoundDisplayNames,
            selectedRoundIndex = selectedRoundIndexFlow.value,
            availableGroups = availableGroups,
            selectedGroupIndex = selectedGroupIndexFlow.value,
            matches = matchUiModels,
            allRoundsMatches = allRoundsMatches,
            prizeMoneyItems = getPrizeMoneyItems(tournament, event, preset),
            careerName = careerName,
            isQualifier = isQualifier,
            qualifierWinners = qualifierWinners,
            seasonNumber = seasonNumber,
            matchDistancePreset = preset,
            grandSlamGroupStandings = grandSlamGroupStandings,
            participantGroups = participantData.participantGroups,
            isParticipantsFrozen = participantData.isParticipantsFrozen,
            openQualifierSlotsText = participantData.openQualifierSlotsText
        )
    }

    /**
     * Berechnet die Gruppentabellen für den Grand Slam of Darts.
     */
    private suspend fun calculateGrandSlamGroupStandings(
        allMatches: List<TournamentMatch>,
        careerWithProfile: CareerWithProfile,
        allPlayersMap: Map<Long, Player>,
        seasonId: Long,
        tournamentId: Long
    ): Map<String, List<GrandSlamGroupItem>> {
        if (allMatches.none { it.round == TournamentRound.GROUP.name }) return emptyMap()
        val seededPlayerMap = getSeededPlayerMap(TournamentEvent.GRAND_SLAM_OF_DARTS, seasonId, tournamentId)
        val standingsByGroup = calculateGroupStandingsUseCase(allMatches)
        return TournamentDetailMapper.mapGrandSlamGroupStandings(standingsByGroup, careerWithProfile, allPlayersMap, seededPlayerMap)
    }

    /**
     * Erstellt die Liste der Preisgeldverteilung für das Event.
     */
    private suspend fun getPrizeMoneyItems(
        tournament: Tournament,
        event: TournamentEvent,
        preset: MatchDistancePreset = MatchDistancePreset.DEFAULT
    ): List<PrizeMoneyItem> {
        val eventRules = seasonRepository.getEventRulesForSeason(tournament.seasonId)
        val rounds = QualificationHelper.getRoundSequenceKeys(event).mapNotNull { TournamentRound.fromKey(it) }
        return TournamentDetailMapper.buildPrizeMoneyItems(getApplication(), event, rounds, preset, eventRulesOverride = eventRules)
    }

    /**
     * Startet das aktuelle Turnier und wendet automatischen Fortschritt an.
     */
    fun startTournament() {
        simulationController.startTournament(currentCareerId, currentTournamentId)
    }

    /**
     * Wählt eine bestimmte Runde im Turnier aus.
     */
    fun selectRound(index: Int) {
        hasUserSelectedRound = true
        savedStateHandle[KEY_SELECTED_ROUND_INDEX] = index
    }

    /**
     * Wählt eine bestimmte Gruppe aus.
     */
    fun selectGroup(index: Int) {
        savedStateHandle[KEY_SELECTED_GROUP_INDEX] = index
    }

    /**
     * Simuliert alle verbleibenden CPU-Matches der aktiven Runde.
     */
    fun simulateCpuMatches() {
        simulationController.simulateCpuMatches(currentCareerId, currentTournamentId, applyAutoProgressAfter = false)
    }

    /**
     * Liefert das nächste anstehende User-Match als UI-Modell.
     */
    fun getNextPlayableUserMatch(): MatchUiModel? {
        val state = _uiState.value as? TournamentDetailState.Active ?: return null
        val nextId = state.nextPlayableUserMatchId ?: return null
        return state.matches.find { it.match.id == nextId }
            ?: state.allRoundsMatches.flatten().find { it.match.id == nextId }
    }

    /**
     * Simuliert das gesamte Turnier bis zum Finale.
     */
    fun simulateCompleteTournament() {
        simulationController.runDebugFastSim { _ ->
            hasUserSelectedRound = false
            tournamentProgressionUseCase.simulateCompleteTournament(currentTournamentId)
        }
    }

    /**
     * Rückt das Turnier in die nächste Runde vor.
     */
    fun advanceRound() {
        simulationController.advanceRound(currentCareerId, currentTournamentId) {
            hasUserSelectedRound = false
        }
    }

    /**
     * Setzt den Gewinner eines User-Matches mit vordefiniertem Sieger.
     */
    fun setUserMatchWinner(matchId: Long, userWins: Boolean) {
        simulationController.setUserMatchWinner(currentCareerId, currentTournamentId, matchId, userWins)
    }

    /**
     * Wird aufgerufen, wenn der Benutzer aus den Einstellungen zurückkehrt,
     * um eventuell geänderte Auto-Simulation/Auto-Fortschritt-Einstellungen sowie
     * Profil-/Karriereänderungen anzuwenden.
     */
    fun onSettingsResumed() {
        if (currentTournamentId > 0L) {
            simulationController.applyAutoProgressWithOverlay(currentCareerId, currentTournamentId) {
                hasUserSelectedRound = false
            }
            refreshTournamentData()
        }
    }

    /**
     * Prüft, ob für eine Auslosungsrunde (Open Draw) noch Matches ausstehen.
     */
    private fun isOpenDrawRoundPending(event: TournamentEvent, roundKey: String, matchesForRound: List<TournamentMatch>): Boolean {
        if (matchesForRound.isNotEmpty()) return false
        val round = TournamentRound.fromKey(roundKey) ?: return false
        return event.isOpenDrawRound(round)
    }

    /**
     * Ruft die Setzliste der Spieler für das Event ab.
     */
    private suspend fun getSeededPlayerMap(event: TournamentEvent, seasonId: Long, tournamentId: Long = 0L): Map<Long, Int> {
        return tournamentQualificationUseCase.getSeededPlayerMap(event, seasonId, tournamentId)
    }

    /**
     * Ermittelt die Teilnehmergruppen für Auslosungsrunden (z. B. UK Open).
     */
    private suspend fun getUkOpenEntrantGroups(
        tournamentId: Long,
        roundKey: String,
        allMatches: List<TournamentMatch>,
        event: TournamentEvent,
        preloadedParticipants: List<TournamentParticipant>? = null,
        preloadedPlayers: List<Player>? = null
    ): List<EntrantGroupInfo> {
        val domainGroups = tournamentQualificationUseCase.getUkOpenEntrantGroups(
            tournamentId = tournamentId,
            roundKey = roundKey,
            allMatches = allMatches,
            event = event,
            currentCareerId = currentCareerId,
            preloadedParticipants = preloadedParticipants,
            preloadedPlayers = preloadedPlayers
        )
        return TournamentDetailUiHelper.mapEntrantGroupsToUi(getApplication(), domainGroups)
    }

    /**
     * Wird aufgerufen, wenn ein abgeschlossenes Match angetippt wird, um die Statistiken anzuzeigen.
     */
    fun onCompletedMatchClicked(matchModel: MatchUiModel) {
        if (!matchModel.isCompleted || matchModel.match.player1Id == PLACEHOLDER_OPEN_DRAW_ID || matchModel.match.player2Id == PLACEHOLDER_OPEN_DRAW_ID) {
            return
        }
        viewModelScope.launch {
            try {
                val statsList = tournamentRepository.getStatsForMatch(matchModel.match.id)
                val player1Stats = requireNotNull(statsList.find { it.playerId == matchModel.match.player1Id }) {
                    "Match-Statistik für Spieler 1 (${matchModel.match.player1Id}) in Match ${matchModel.match.id} nicht gefunden"
                }
                val player2Stats = requireNotNull(statsList.find { it.playerId == matchModel.match.player2Id }) {
                    "Match-Statistik für Spieler 2 (${matchModel.match.player2Id}) in Match ${matchModel.match.id} nicht gefunden"
                }

                val currentState = _uiState.value
                val (tournament, event, preset) = when (currentState) {
                    is TournamentDetailState.Active -> Triple(currentState.tournament, currentState.event, currentState.matchDistancePreset)
                    is TournamentDetailState.Review -> Triple(currentState.tournament, currentState.event, currentState.matchDistancePreset)
                    else -> return@launch
                }

                val allMatches = tournamentRepository.getMatchesListForTournament(tournament.id)
                val totalQualifierRounds = if (event.isQualifier) {
                    QualificationHelper.getRoundSequenceKeys(event, allMatches).size
                } else {
                    null
                }
                val eventRules = seasonRepository.getEventRulesForSeason(tournament.seasonId)
                val matchDistance = event.getMatchDistanceByRoundKey(matchModel.match.round, preset, totalQualifierRounds, eventRulesOverride = eventRules)
                val isSetFormat = matchDistance.format != MatchFormatType.LEGS

                _uiEvent.emit(
                    TournamentDetailUiEvent.ShowMatchStatsDialog(
                        player1Stats = player1Stats,
                        player2Stats = player2Stats,
                        player1Ui = matchModel.player1,
                        player2Ui = matchModel.player2,
                        winnerId = matchModel.match.winnerId,
                        isSetFormat = isSetFormat,
                        tournamentName = tournament.name,
                        roundDisplayName = TournamentUiHelper.getDisplayRoundName(matchModel.match.round, getApplication()),
                        durationMillis = matchModel.match.durationMillis
                    )
                )
            } catch (exception: Exception) {
                getApplication<Application>().appContainer.reportError("Match-Statistiken laden", exception)
            }
        }
    }

    /**
     * Lädt die Head-to-Head-Statistiken für ein anstehendes Match mit zwei feststehenden Spielern.
     */
    suspend fun loadHeadToHeadStats(matchId: Long): HeadToHeadUiData? {
        if (currentCareerId <= 0L) return null
        val match = tournamentRepository.getMatchById(matchId)
        val hasTwoFixedPlayers = !match.isCompleted &&
            (match.player1Id == USER_ID || match.player1Id > 0L) &&
            (match.player2Id == USER_ID || match.player2Id > 0L)
        if (!hasTwoFixedPlayers) return null

        val tournament = tournamentRepository.getTournamentById(match.tournamentId)
        val event = TournamentEvent.valueOf(tournament.type)
        val careerWithProfile = careerRepository.getCareerById(currentCareerId)
        val allPlayersMap = playerRepository.getAllPlayersList().associateBy { it.id }
        val seededPlayerMap = getSeededPlayerMap(event, tournament.seasonId, tournament.id)
        val stats = getHeadToHeadStatsUseCase(currentCareerId, match.player1Id, match.player2Id)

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
        val roundDisplayName = TournamentUiHelper.getDisplayRoundName(match.round, getApplication())

        return HeadToHeadUiData(
            stats = stats,
            player1Ui = player1Ui,
            player2Ui = player2Ui,
            tournamentName = tournament.name,
            roundDisplayName = roundDisplayName
        )
    }
}
