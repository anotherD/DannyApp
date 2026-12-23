package com.walkon.app.ui.stats

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.walkon.app.appContainer
import com.walkon.app.data.db.PLACEHOLDER_OPEN_DRAW_ID
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.MatchDistancePreset
import com.walkon.app.domain.enums.MatchFormatType
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.usecase.CareerPeriodStatsColumn
import com.walkon.app.domain.usecase.QualificationHelper
import com.walkon.app.domain.usecase.StatsPeriodGranularity
import com.walkon.app.ui.model.MatchUiModel
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.ui.tournament.TournamentDetailMapper
import com.walkon.app.ui.tournament.TournamentDetailUiEvent
import com.walkon.app.ui.tournament.TournamentUiHelper
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class StatsMatchesSortOption { DATE, DURATION, AVERAGE, CHECKOUT }

data class StatsMatchUiItem(
    val matchUiModel: MatchUiModel,
    val tournamentId: Long,
    val tournamentName: String,
    val event: TournamentEvent,
    val seasonNumber: Int,
    val showTournamentHeader: Boolean,
    val opponentUi: PlayerUiInfo,
    val userScore: Int,
    val opponentScore: Int,
    val isUserWinner: Boolean,
    val completedAt: Long?,
    val durationMillis: Long,
    val userThreeDartAverage: Double?,
    val userCheckoutPercentage: Int?
)

class CareerStatsViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    private val appContainer = application.appContainer
    private val getUserMatchHistoryUseCase = appContainer.getUserMatchHistoryUseCase
    private val getCareerPeriodStatsUseCase = appContainer.getCareerPeriodStatsUseCase
    private val careerRepository = appContainer.careerRepository
    private val playerRepository = appContainer.playerRepository
    private val tournamentRepository = appContainer.tournamentRepository
    private val seasonRepository = appContainer.seasonRepository

    val selectedTab: StateFlow<Int> = savedStateHandle.getStateFlow("state_selected_tab", 0)
    val statsMatchesSort: StateFlow<StatsMatchesSortOption> = savedStateHandle.getStateFlow("state_stats_matches_sort", StatsMatchesSortOption.DATE)

    private val _statsMatches = MutableStateFlow<List<StatsMatchUiItem>>(emptyList())
    val statsMatches: StateFlow<List<StatsMatchUiItem>> = _statsMatches.asStateFlow()

    private val _dayStats = MutableStateFlow<List<CareerPeriodStatsColumn>>(emptyList())
    val dayStats: StateFlow<List<CareerPeriodStatsColumn>> = _dayStats.asStateFlow()

    private val _monthStats = MutableStateFlow<List<CareerPeriodStatsColumn>>(emptyList())
    val monthStats: StateFlow<List<CareerPeriodStatsColumn>> = _monthStats.asStateFlow()

    private val _yearStats = MutableStateFlow<List<CareerPeriodStatsColumn>>(emptyList())
    val yearStats: StateFlow<List<CareerPeriodStatsColumn>> = _yearStats.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _isPeriodStatsLoading = MutableStateFlow(false)
    val isPeriodStatsLoading: StateFlow<Boolean> = _isPeriodStatsLoading.asStateFlow()

    private val _uiEvent = MutableSharedFlow<TournamentDetailUiEvent>(extraBufferCapacity = 1)
    val uiEvent: SharedFlow<TournamentDetailUiEvent> = _uiEvent.asSharedFlow()

    private var cachedRawStatsMatches: List<StatsMatchUiItem> = emptyList()

    init {
        val restoredCareerId = savedStateHandle.get<Long>("state_career_id")
        if (restoredCareerId != null && restoredCareerId > 0L) {
            loadStats(restoredCareerId)
        }
    }

    fun selectTab(tabIndex: Int) {
        savedStateHandle["state_selected_tab"] = tabIndex
    }

    fun selectStatsMatchesSort(option: StatsMatchesSortOption) {
        savedStateHandle["state_stats_matches_sort"] = option
        if (cachedRawStatsMatches.isNotEmpty()) {
            _statsMatches.value = applyStatsMatchesSort(cachedRawStatsMatches, option)
        } else {
            val careerId = savedStateHandle.get<Long>("state_career_id") ?: return
            loadStatsMatches(careerId)
        }
    }

    private fun applyStatsMatchesSort(
        items: List<StatsMatchUiItem>,
        sortOption: StatsMatchesSortOption
    ): List<StatsMatchUiItem> {
        return when (sortOption) {
            StatsMatchesSortOption.DATE -> {
                var lastTournamentId: Long? = null
                items.map { item ->
                    val showHeader = lastTournamentId == null || item.tournamentId != lastTournamentId
                    lastTournamentId = item.tournamentId
                    item.copy(showTournamentHeader = showHeader)
                }
            }
            StatsMatchesSortOption.DURATION -> {
                items.sortedWith(
                    compareByDescending<StatsMatchUiItem> { it.durationMillis > 0L }
                        .thenByDescending { it.durationMillis }
                        .thenByDescending { it.completedAt ?: 0L }
                        .thenByDescending { it.matchUiModel.match.id }
                ).map { it.copy(showTournamentHeader = false) }
            }
            StatsMatchesSortOption.AVERAGE -> {
                items.sortedWith(
                    compareByDescending<StatsMatchUiItem> { it.userThreeDartAverage != null }
                        .thenByDescending { it.userThreeDartAverage }
                        .thenByDescending { it.completedAt ?: 0L }
                        .thenByDescending { it.matchUiModel.match.id }
                ).map { it.copy(showTournamentHeader = false) }
            }
            StatsMatchesSortOption.CHECKOUT -> {
                items.sortedWith(
                    compareByDescending<StatsMatchUiItem> { it.userCheckoutPercentage != null }
                        .thenByDescending { it.userCheckoutPercentage }
                        .thenByDescending { it.completedAt ?: 0L }
                        .thenByDescending { it.matchUiModel.match.id }
                ).map { it.copy(showTournamentHeader = false) }
            }
        }
    }

    fun loadStats(careerId: Long) {
        if (careerId <= 0L) return
        savedStateHandle["state_career_id"] = careerId

        loadStatsMatches(careerId)
        loadPeriodStats(careerId)
    }

    private fun loadPeriodStats(careerId: Long) {
        viewModelScope.launch {
            _isPeriodStatsLoading.value = true
            try {
                _dayStats.value = getCareerPeriodStatsUseCase(careerId, StatsPeriodGranularity.DAY)
                _monthStats.value = getCareerPeriodStatsUseCase(careerId, StatsPeriodGranularity.MONTH)
                _yearStats.value = getCareerPeriodStatsUseCase(careerId, StatsPeriodGranularity.YEAR)
            } catch (e: Exception) {
                getApplication<Application>().appContainer.reportError("Zeitraum-Statistiken laden", e)
            } finally {
                _isPeriodStatsLoading.value = false
            }
        }
    }

    fun loadStatsMatches(careerId: Long) {
        if (careerId <= 0L) return
        savedStateHandle["state_career_id"] = careerId

        viewModelScope.launch {
            _isLoading.value = true
            try {
                val historyItems = getUserMatchHistoryUseCase(careerId)
                val filteredHistory = historyItems.filterNot { item ->
                    item.match.player1Id == PLACEHOLDER_OPEN_DRAW_ID || item.match.player2Id == PLACEHOLDER_OPEN_DRAW_ID
                }
                val careerWithProfile = careerRepository.getCareerById(careerId)
                val allPlayersMap = playerRepository.getAllPlayersList().associateBy { it.id }

                val rawUiItems = filteredHistory.map { historyItem ->
                    val matchUiModel = TournamentDetailMapper.createMatchUiModel(
                        context = getApplication(),
                        match = historyItem.match,
                        careerWithProfile = careerWithProfile,
                        allPlayersMap = allPlayersMap,
                        roundKey = historyItem.match.round,
                        event = historyItem.event
                    )

                    val isUser1 = historyItem.match.player1Id == USER_ID
                    val opponentUi = if (isUser1) matchUiModel.player2 else matchUiModel.player1
                    val userScore = if (isUser1) historyItem.match.player1Score else historyItem.match.player2Score
                    val opponentScore = if (isUser1) historyItem.match.player2Score else historyItem.match.player1Score
                    val isUserWinner = historyItem.match.winnerId == USER_ID

                    StatsMatchUiItem(
                        matchUiModel = matchUiModel,
                        tournamentId = historyItem.match.tournamentId,
                        tournamentName = historyItem.tournamentName,
                        event = historyItem.event,
                        seasonNumber = historyItem.seasonNumber,
                        showTournamentHeader = false,
                        opponentUi = opponentUi,
                        userScore = userScore,
                        opponentScore = opponentScore,
                        isUserWinner = isUserWinner,
                        completedAt = historyItem.completedAt,
                        durationMillis = historyItem.durationMillis,
                        userThreeDartAverage = historyItem.userThreeDartAverage,
                        userCheckoutPercentage = historyItem.userCheckoutPercentage
                    )
                }

                cachedRawStatsMatches = rawUiItems
                val currentSort = savedStateHandle.get<StatsMatchesSortOption>("state_stats_matches_sort")
                    ?: StatsMatchesSortOption.DATE
                _statsMatches.value = applyStatsMatchesSort(cachedRawStatsMatches, currentSort)
            } catch (e: Exception) {
                getApplication<Application>().appContainer.reportError("Letzte Spiele laden", e)
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun onMatchClicked(item: StatsMatchUiItem) {
        if (!item.matchUiModel.isCompleted ||
            item.matchUiModel.match.player1Id == PLACEHOLDER_OPEN_DRAW_ID ||
            item.matchUiModel.match.player2Id == PLACEHOLDER_OPEN_DRAW_ID
        ) {
            return
        }

        viewModelScope.launch {
            try {
                val careerId = checkNotNull(savedStateHandle.get<Long>("state_career_id")) {
                    "Keine Karriere-ID im SavedStateHandle gefunden"
                }
                val statsList = tournamentRepository.getStatsForMatch(item.matchUiModel.match.id)
                val player1Stats = requireNotNull(statsList.find { it.playerId == item.matchUiModel.match.player1Id }) {
                    "Match-Statistik für Spieler 1 (${item.matchUiModel.match.player1Id}) in Match ${item.matchUiModel.match.id} nicht gefunden"
                }
                val player2Stats = requireNotNull(statsList.find { it.playerId == item.matchUiModel.match.player2Id }) {
                    "Match-Statistik für Spieler 2 (${item.matchUiModel.match.player2Id}) in Match ${item.matchUiModel.match.id} nicht gefunden"
                }

                val tournament = tournamentRepository.getTournamentById(item.tournamentId)
                val careerWithProfile = careerRepository.getCareerById(careerId)

                val totalQualifierRounds = if (item.event.isQualifier) {
                    val allMatches = tournamentRepository.getMatchesListForTournament(tournament.id)
                    QualificationHelper.getRoundSequenceKeys(item.event, allMatches).size
                } else {
                    null
                }

                val eventRules = seasonRepository.getEventRulesForSeason(tournament.seasonId)
                val preset = MatchDistancePreset.fromName(careerWithProfile.career.matchDistancePreset)
                val matchDistance = item.event.getMatchDistanceByRoundKey(
                    roundKey = item.matchUiModel.match.round,
                    preset = preset,
                    totalQualifierRounds = totalQualifierRounds,
                    eventRulesOverride = eventRules
                )
                val isSetFormat = matchDistance.format != MatchFormatType.LEGS

                _uiEvent.emit(
                    TournamentDetailUiEvent.ShowMatchStatsDialog(
                        player1Stats = player1Stats,
                        player2Stats = player2Stats,
                        player1Ui = item.matchUiModel.player1,
                        player2Ui = item.matchUiModel.player2,
                        winnerId = item.matchUiModel.match.winnerId,
                        isSetFormat = isSetFormat,
                        tournamentName = item.tournamentName,
                        roundDisplayName = TournamentUiHelper.getDisplayRoundName(item.matchUiModel.match.round, getApplication()),
                        durationMillis = item.durationMillis
                    )
                )
            } catch (e: Exception) {
                getApplication<Application>().appContainer.reportError("Match-Statistiken laden", e)
            }
        }
    }
}
