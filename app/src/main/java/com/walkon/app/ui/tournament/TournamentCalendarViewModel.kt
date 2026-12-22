package com.walkon.app.ui.tournament

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.walkon.app.R
import com.walkon.app.appContainer
import com.walkon.app.data.db.CareerWithProfile
import com.walkon.app.data.db.Player
import com.walkon.app.data.db.Tournament
import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.data.db.TournamentParticipant
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.domain.model.TournamentAdvanceAction
import com.walkon.app.domain.model.UserTournamentStatus
import com.walkon.app.domain.usecase.TournamentPhaseState
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.enums.TournamentStatus
import com.walkon.app.ui.model.MatchTickerUi
import com.walkon.app.ui.model.MatchUiModel
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.ui.model.TournamentUiModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SimulationOverlayState(
    val isDebugFastSim: Boolean,
    val current: Int = 1,
    val total: Int = 1,
    val tournamentName: String = "",
    val latestMatchTicker: MatchTickerUi? = null
)

sealed interface TournamentCalendarState {
    object Loading : TournamentCalendarState
    data class Success(val seasonId: Long, val tournaments: List<TournamentUiModel>, val overlayState: SimulationOverlayState? = null) : TournamentCalendarState
    data class Error(val message: String) : TournamentCalendarState
}

class TournamentCalendarViewModel(application: Application) : AndroidViewModel(application) {

    private val careerRepository = application.appContainer.careerRepository
    private val tournamentRepository = application.appContainer.tournamentRepository
    private val seasonRepository = application.appContainer.seasonRepository
    private val playerRepository = application.appContainer.playerRepository

    private val generateSeasonCalendarUseCase = application.appContainer.generateSeasonCalendarUseCase
    private val advanceTournamentRoundUseCase = application.appContainer.advanceTournamentRoundUseCase
    private val tournamentProgressionUseCase = application.appContainer.tournamentProgressionUseCase
    private val getTournamentSummaryUseCase = application.appContainer.getTournamentSummaryUseCase
    private val tournamentQualificationUseCase = application.appContainer.tournamentQualificationUseCase
    private val getUserTournamentStatusUseCase = application.appContainer.getUserTournamentStatusUseCase
    private val settingsManager = application.appContainer.settingsManager

    private var loadJob: Job? = null
    private var currentCareerId: Long = 0L

    private val simulationController = TournamentSimulationController(getApplication(), viewModelScope, getApplication<Application>().appContainer)
    val simulationOverlayState: StateFlow<SimulationOverlayState?> = simulationController.simulationOverlayState

    private val _uiState = MutableStateFlow<TournamentCalendarState>(TournamentCalendarState.Loading)
    val uiState: StateFlow<TournamentCalendarState> = _uiState.asStateFlow()

    /**
     * Lädt alle Turniere der aktuellen Saison einer Karriere und beobachtet deren Status.
     */
    fun loadTournaments(careerId: Long) {
        currentCareerId = careerId
        loadJob?.cancel()
        if (careerId <= 0L) {
            _uiState.value = TournamentCalendarState.Error(getApplication<Application>().getString(R.string.error_invalid_career_id))
            return
        }

        loadJob = viewModelScope.launch {
            _uiState.value = TournamentCalendarState.Loading
            try {
                val season = seasonRepository.getOrCreateInitialSeasonForCareer(careerId)

                generateSeasonCalendarUseCase(season.id)

                val allPlayers = playerRepository.getAllPlayersList().associateBy { it.id }
                val careerWithProfile = careerRepository.getCareerById(careerId)

                combine(
                    tournamentRepository.getTournamentsForSeason(season.id),
                    tournamentRepository.getMatchesFlowForSeason(season.id),
                    tournamentRepository.getPlacementsFlowForSeasons(listOf(season.id)),
                    simulationOverlayState
                ) { tournaments, matches, placements, overlayState ->
                    if (overlayState != null) {
                        null
                    } else {
                        val uiModels = buildTournamentUiModels(tournaments, matches, placements, allPlayers, careerWithProfile)
                        TournamentCalendarState.Success(season.id, uiModels, overlayState)
                    }
                }.filterNotNull().collect { state ->
                    _uiState.value = state
                }
            } catch (e: Exception) {
                getApplication<Application>().appContainer.reportError("Turnierkalender laden", e)
                _uiState.value = TournamentCalendarState.Error(e.message ?: getApplication<Application>().getString(R.string.error_unknown))
            }
        }
    }

    /**
     * Aktualisiert den State nach Änderungen in den Einstellungen.
     */
    fun refreshSettings() {
        if (currentCareerId > 0L) {
            loadTournaments(currentCareerId)
        }
    }

    /**
     * Erstellt die UI-Modelle für alle Turniere einer Saison aus den Rohdaten.
     */
    private suspend fun buildTournamentUiModels(
        tournaments: List<Tournament>,
        matchesList: List<TournamentMatch>,
        placementsList: List<TournamentParticipant>,
        allPlayers: Map<Long, Player>,
        careerWithProfile: CareerWithProfile
    ): List<TournamentUiModel> {
        val matchesByTournament = matchesList.groupBy { it.tournamentId }
        val placementsByTournament = placementsList.groupBy { it.tournamentId }

        val progressStatesByTournament = tournaments
            .filter { !it.isCompleted && (matchesByTournament[it.id]?.isNotEmpty() == true) }
            .associate { tournament ->
                tournament.id to advanceTournamentRoundUseCase.evaluateTournamentState(tournament.id)
            }

        val activeRoundsByTournament: Map<Long, TournamentRound?> = progressStatesByTournament
            .mapValues { it.value?.activeRound }

        val summaries = getTournamentSummaryUseCase.buildSeasonSummaries(
            tournaments = tournaments,
            matchesByTournament = matchesByTournament,
            placementsByTournament = placementsByTournament,
            activeRoundsByTournament = activeRoundsByTournament
        )

        return summaries.map { summary ->
            val status = when (summary.phaseState) {
                TournamentPhaseState.COMPLETED -> TournamentStatus.COMPLETED
                TournamentPhaseState.ACTIVE -> TournamentStatus.ACTIVE
                TournamentPhaseState.PLANNED -> TournamentStatus.PLANNED
            }

            val winnerName: String? = summary.winnerId?.let { winnerId ->
                UIHelper.resolvePlayerUiInfo(
                    playerId = winnerId,
                    player = allPlayers[winnerId],
                    careerWithProfile = careerWithProfile
                ).name
            }

            val qualifierWinners: List<PlayerUiInfo>? = if (summary.qualifierWinnerIds.isNotEmpty()) {
                summary.qualifierWinnerIds.map { winnerId ->
                    UIHelper.resolvePlayerUiInfo(
                        playerId = winnerId,
                        player = allPlayers[winnerId],
                        careerWithProfile = careerWithProfile
                    )
                }
            } else null

            val activeRoundName: String? = summary.activeRound?.let { activeRound ->
                TournamentUiHelper.getDisplayRoundName(activeRound.name, getApplication())
            }

            val userReachedRound: String? = summary.userReachedRound?.let { reachedRound ->
                TournamentUiHelper.getDisplayRoundName(reachedRound, getApplication())
            }

            val tournament = summary.tournament
            val isActiveOrNextPlanned = status == TournamentStatus.ACTIVE || summary.isNextPlanned
            var nextUserMatch: MatchUiModel? = null
            var advanceAction: TournamentAdvanceAction? = null
            var userTournamentStatusText: String? = null

            if (isActiveOrNextPlanned) {
                val progressState = progressStatesByTournament[tournament.id]
                val tournamentMatches = matchesByTournament[tournament.id].orEmpty()
                val event = TournamentEvent.valueOf(tournament.type)

                val userStatus = getUserTournamentStatusUseCase(
                    careerId = currentCareerId,
                    tournament = tournament,
                    tournamentMatches = tournamentMatches,
                    seasonTournaments = tournaments,
                    progressState = progressState
                )

                var isNextUserMatchStarted = false
                when (userStatus) {
                    is UserTournamentStatus.NextFixedMatch -> {
                        val nextMatchEntity = userStatus.match
                        val seededPlayerMap = tournamentQualificationUseCase.getSeededPlayerMap(
                            event = event,
                            seasonId = tournament.seasonId,
                            tournamentId = tournament.id
                        )
                        nextUserMatch = TournamentDetailMapper.createMatchUiModel(
                            context = getApplication(),
                            match = nextMatchEntity,
                            careerWithProfile = careerWithProfile,
                            allPlayersMap = allPlayers,
                            roundKey = nextMatchEntity.round,
                            event = event,
                            seededPlayerMap = seededPlayerMap
                        )
                        if (settingsManager.showNextMatchCard) {
                            isNextUserMatchStarted = nextMatchEntity.starterPlayerId != null ||
                                tournamentRepository.getThrowsForMatch(nextMatchEntity.id).isNotEmpty()
                        }
                    }
                    is UserTournamentStatus.NextRound -> {
                        val roundDisplayName = TournamentUiHelper.getDisplayRoundName(userStatus.roundKey, getApplication())
                        userTournamentStatusText = getApplication<Application>().getString(R.string.user_tournament_status_next_round, roundDisplayName)
                    }
                    is UserTournamentStatus.Eliminated -> {
                        val roundDisplayName = TournamentUiHelper.getDisplayRoundName(userStatus.roundKey, getApplication())
                        userTournamentStatusText = getApplication<Application>().getString(R.string.user_tournament_status_eliminated, roundDisplayName)
                    }
                    UserTournamentStatus.Winner -> {
                        userTournamentStatusText = getApplication<Application>().getString(R.string.round_winner)
                    }
                    UserTournamentStatus.AlreadyQualified -> {
                        userTournamentStatusText = getApplication<Application>().getString(R.string.user_tournament_status_already_qualified)
                    }
                    UserTournamentStatus.NotQualified -> {
                        userTournamentStatusText = getApplication<Application>().getString(R.string.user_tournament_status_not_qualified)
                    }
                }

                if (!tournament.isCompleted && settingsManager.showNextMatchCard) {
                    advanceAction = TournamentAdvanceAction.resolve(
                        isCompleted = tournament.isCompleted,
                        isStarted = status == TournamentStatus.ACTIVE,
                        isNextPlanned = summary.isNextPlanned,
                        progressState = progressState,
                        isNextUserMatchStarted = isNextUserMatchStarted,
                        autoSimulateCpu = settingsManager.autoSimulateCpu,
                        autoAdvanceRound = settingsManager.autoAdvanceRound
                    )
                }
            }

            TournamentUiModel(
                tournament = summary.tournament,
                status = status,
                isNextPlanned = summary.isNextPlanned,
                winnerName = winnerName,
                qualifierWinners = qualifierWinners,
                userReachedRound = userReachedRound,
                activeRoundName = activeRoundName,
                nextUserMatch = nextUserMatch,
                advanceAction = advanceAction,
                userTournamentStatusText = userTournamentStatusText
            )
        }
    }

    /**
     * Startet ein Turnier und wendet automatischen Fortschritt an (Schnelle Turniersteuerung).
     */
    fun startTournamentAndProgress(tournamentId: Long) {
        simulationController.startTournament(currentCareerId, tournamentId)
    }

    /**
     * Startet ein Turnier und wendet automatischen Fortschritt an.
     */
    suspend fun startTournament(tournamentId: Long): Boolean = withContext(Dispatchers.IO) {
        try {
            tournamentProgressionUseCase.startTournament(tournamentId)
            true
        } catch (e: Exception) {
            getApplication<Application>().appContainer.reportError("Turnier starten", e)
            false
        }
    }

    /**
     * Simuliert alle verbleibenden CPU-Matches der aktiven Runde eines Turniers.
     */
    fun simulateCpuMatches(tournamentId: Long) {
        simulationController.simulateCpuMatches(currentCareerId, tournamentId, applyAutoProgressAfter = true)
    }

    /**
     * Rückt das Turnier in die nächste Runde vor.
     */
    fun advanceRound(tournamentId: Long) {
        simulationController.advanceRound(currentCareerId, tournamentId)
    }

    /**
     * Simuliert alle Turniere einer Saison bis einschließlich zum angegebenen Zielturnier.
     */
    fun simulateUpToTournament(targetTournamentId: Long) {
        simulationController.runDebugFastSim { updateProgress ->
            tournamentProgressionUseCase.simulateSeasonUpToTournament(targetTournamentId, updateProgress)
        }
    }

    /**
     * Setzt den Gewinner eines User-Matches mit vordefiniertem Sieger.
     */
    fun setUserMatchWinner(tournamentId: Long, matchId: Long, userWins: Boolean) {
        simulationController.setUserMatchWinner(currentCareerId, tournamentId, matchId, userWins)
    }

}
