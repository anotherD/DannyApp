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
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.domain.model.TournamentAdvanceAction
import com.walkon.app.domain.usecase.ManualScoreResult
import com.walkon.app.domain.usecase.TournamentPhaseState
import com.walkon.app.ui.UIHelper
import com.walkon.app.ui.enums.TournamentStatus
import com.walkon.app.ui.model.MatchUiModel
import com.walkon.app.ui.model.PlayerUiInfo
import com.walkon.app.ui.model.TournamentUiModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SimulationProgress(val current: Int, val total: Int, val tournamentName: String)

sealed interface TournamentCalendarState {
    object Loading : TournamentCalendarState
    data class Success(val seasonId: Long, val tournaments: List<TournamentUiModel>, val simulationProgress: SimulationProgress? = null) : TournamentCalendarState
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
    private val completeMatchUseCase = application.appContainer.completeMatchUseCase
    private val tournamentQualificationUseCase = application.appContainer.tournamentQualificationUseCase
    private val settingsManager = application.appContainer.settingsManager

    private var loadJob: Job? = null
    private var activeActionJob: Job? = null
    private var currentCareerId: Long = 0L

    private val _simulationProgress = MutableStateFlow<SimulationProgress?>(null)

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
                    _simulationProgress
                ) { tournaments, matches, placements, simulationProgress ->
                    val uiModels = buildTournamentUiModels(tournaments, matches, placements, allPlayers, careerWithProfile)
                    TournamentCalendarState.Success(season.id, uiModels, simulationProgress)
                }.collect { state ->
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
                if (winnerId == USER_ID) getApplication<Application>().getString(R.string.player_name_you) else allPlayers[winnerId]?.name ?: getApplication<Application>().getString(R.string.player_name_unknown)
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
            var nextUserMatch: MatchUiModel? = null
            var advanceAction: TournamentAdvanceAction? = null

            if (!tournament.isCompleted && settingsManager.showNextMatchCard) {
                val progressState = progressStatesByTournament[tournament.id]
                var isNextUserMatchStarted = false
                val matchId = progressState?.nextPlayableUserMatchId
                if (matchId != null) {
                    val match = matchesByTournament[tournament.id]?.find { it.id == matchId }
                    if (match != null) {
                        val event = TournamentEvent.valueOf(tournament.type)
                        val seededPlayerMap = tournamentQualificationUseCase.getSeededPlayerMap(
                            event = event,
                            seasonId = tournament.seasonId,
                            tournamentId = tournament.id
                        )
                        nextUserMatch = TournamentDetailMapper.createMatchUiModel(
                            context = getApplication(),
                            match = match,
                            careerWithProfile = careerWithProfile,
                            allPlayersMap = allPlayers,
                            roundKey = match.round,
                            event = event,
                            seededPlayerMap = seededPlayerMap
                        )
                        isNextUserMatchStarted = match.starterPlayerId != null || tournamentRepository.getThrowsForMatch(match.id).isNotEmpty()
                    }
                }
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

            TournamentUiModel(
                tournament = summary.tournament,
                status = status,
                isNextPlanned = summary.isNextPlanned,
                winnerName = winnerName,
                qualifierWinners = qualifierWinners,
                userReachedRound = userReachedRound,
                activeRoundName = activeRoundName,
                nextUserMatch = nextUserMatch,
                advanceAction = advanceAction
            )
        }
    }

    /**
     * Startet ein Turnier und wendet automatischen Fortschritt an (Schnelle Turniersteuerung).
     */
    fun startTournamentAndProgress(tournamentId: Long) {
        if (activeActionJob?.isActive == true) return
        activeActionJob = viewModelScope.launch {
            try {
                tournamentProgressionUseCase.startTournament(tournamentId)
            } catch (e: Exception) {
                getApplication<Application>().appContainer.reportError("Turnier starten", e)
            }
        }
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
        if (activeActionJob?.isActive == true) return
        activeActionJob = viewModelScope.launch {
            _simulationProgress.value = SimulationProgress(1, 1, "")
            try {
                tournamentProgressionUseCase.runExclusive {
                    completeMatchUseCase.simulateAllOpenCpuMatches(tournamentId, stopAtUserMatch = true)
                    tournamentProgressionUseCase.applyAutoProgress(tournamentId)
                }
            } catch (e: Exception) {
                getApplication<Application>().appContainer.reportError("Match simulieren", e)
            } finally {
                _simulationProgress.value = null
            }
        }
    }

    /**
     * Rückt das Turnier in die nächste Runde vor.
     */
    fun advanceRound(tournamentId: Long) {
        if (activeActionJob?.isActive == true) return
        activeActionJob = viewModelScope.launch {
            try {
                tournamentProgressionUseCase.runExclusive {
                    advanceTournamentRoundUseCase(tournamentId)
                    tournamentProgressionUseCase.applyAutoProgress(tournamentId)
                }
            } catch (e: Exception) {
                getApplication<Application>().appContainer.reportError("Rundenwechsel", e)
            }
        }
    }

    /**
     * Simuliert alle Turniere einer Saison bis einschließlich zum angegebenen Zielturnier.
     */
    fun simulateUpToTournament(targetTournamentId: Long) {
        if (_simulationProgress.value != null) return
        viewModelScope.launch {
            _simulationProgress.value = SimulationProgress(1, 1, "")
            try {
                tournamentProgressionUseCase.simulateSeasonUpToTournament(targetTournamentId) { current, total, name ->
                    _simulationProgress.value = SimulationProgress(current, total, name)
                }
            } catch (e: Exception) {
                getApplication<Application>().appContainer.reportError("Saison simulieren", e)
            } finally {
                _simulationProgress.value = null
            }
        }
    }

    /**
     * Setzt den Gewinner eines User-Matches mit vordefiniertem Sieger.
     */
    fun setUserMatchWinner(tournamentId: Long, matchId: Long, userWins: Boolean) {
        if (activeActionJob?.isActive == true) return
        activeActionJob = viewModelScope.launch {
            try {
                tournamentProgressionUseCase.runExclusive {
                    completeMatchUseCase.completeWithPresetWinner(matchId, userWins)
                    tournamentProgressionUseCase.applyAutoProgress(tournamentId)
                }
            } catch (e: Exception) {
                getApplication<Application>().appContainer.reportError("Match speichern", e)
            }
        }
    }

    /**
     * Erfasst manuell das Ergebnis eines User-Matches.
     */
    suspend fun setManualUserMatchScore(tournamentId: Long, matchId: Long, p1Score: Int, p2Score: Int): ManualScoreResult {
        if (activeActionJob?.isActive == true) {
            throw IllegalStateException("Aktion läuft bereits")
        }
        activeActionJob = kotlinx.coroutines.currentCoroutineContext()[Job]
        return try {
            tournamentProgressionUseCase.runExclusive {
                val result = completeMatchUseCase.completeManualMatch(matchId, p1Score, p2Score)
                if (result is ManualScoreResult.Success) {
                    tournamentProgressionUseCase.applyAutoProgress(tournamentId)
                }
                result
            }
        } catch (e: Exception) {
            getApplication<Application>().appContainer.reportError("Match speichern", e)
            throw e
        }
    }
}
