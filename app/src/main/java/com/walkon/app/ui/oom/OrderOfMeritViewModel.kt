package com.walkon.app.ui.oom

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.walkon.app.appContainer
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.OrderOfMeritType
import com.walkon.app.domain.model.OomSeasonGroupBreakdown
import com.walkon.app.domain.model.OomTournamentResultBreakdown
import com.walkon.app.domain.model.OrderOfMeritEntry
import com.walkon.app.domain.model.OrderOfMeritPlayerBreakdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OrderOfMeritViewModel(application: Application) : AndroidViewModel(application) {

    private val getOrderOfMeritUseCase = application.appContainer.getOrderOfMeritUseCase

    private val _oomEntries = MutableStateFlow<List<OrderOfMeritEntry>>(emptyList())
    val oomEntries: StateFlow<List<OrderOfMeritEntry>> = _oomEntries.asStateFlow()

    private val _ptOomEntries = MutableStateFlow<List<OrderOfMeritEntry>>(emptyList())
    val ptOomEntries: StateFlow<List<OrderOfMeritEntry>> = _ptOomEntries.asStateFlow()

    private val _pcOomEntries = MutableStateFlow<List<OrderOfMeritEntry>>(emptyList())
    val pcOomEntries: StateFlow<List<OrderOfMeritEntry>> = _pcOomEntries.asStateFlow()

    private val _etOomEntries = MutableStateFlow<List<OrderOfMeritEntry>>(emptyList())
    val etOomEntries: StateFlow<List<OrderOfMeritEntry>> = _etOomEntries.asStateFlow()

    private val _selectedOomType = MutableStateFlow(OrderOfMeritType.OOM)
    val selectedOomType: StateFlow<OrderOfMeritType> = _selectedOomType.asStateFlow()

    fun selectOomType(type: OrderOfMeritType) {
        _selectedOomType.value = type
    }

    private var currentCareerId: Long = -1L
    private var loadJob: Job? = null

    suspend fun loadPlayerBreakdown(playerId: Long, type: OrderOfMeritType): OrderOfMeritPlayerBreakdown? = withContext(Dispatchers.IO) {
        try {
            val careerId = if (currentCareerId > 0L) {
                currentCareerId
            } else {
                getApplication<Application>().appContainer.careerRepository.getCareers().firstOrNull()?.career?.id ?: return@withContext null
            }

            val appContainer = getApplication<Application>().appContainer
            val seasons = appContainer.seasonRepository.getSeasonsListForCareer(careerId)
            if (seasons.isEmpty()) return@withContext null

            val seasonIds = seasons.map { it.id }
            val currentSeason = appContainer.seasonRepository.getCurrentSeasonForCareer(careerId)
            val allTournaments = appContainer.tournamentRepository.getTournamentsListForSeasons(seasonIds)
            val allPlacements = appContainer.tournamentRepository.getPlacementsForSeasons(seasonIds)
            val allPlayers = appContainer.playerRepository.getAllPlayersList()
            val playerMap = allPlayers.associateBy { it.id }

            val careerWithProfile = appContainer.careerRepository.getCareerById(careerId)
            val userName = careerWithProfile.playerName
            val userCountryCode = careerWithProfile.countryCode

            val playerName: String
            val countryCode: String
            if (playerId == USER_ID) {
                playerName = userName
                countryCode = userCountryCode
            } else {
                val player = playerMap[playerId]
                playerName = player?.name ?: ""
                countryCode = player?.countryCode ?: ""
            }

            val seasonMap = seasons.associateBy { it.id }

            val tournamentChronologicalDescendingComparator = compareByDescending<com.walkon.app.data.db.Tournament> {
                val season = seasonMap[it.seasonId]
                season?.seasonNumber ?: 0
            }.thenByDescending { it.order }
                .thenByDescending { it.id }

            val startedOrCompletedTournaments = allTournaments.filter { it.isCompleted || it.currentRound != null || seasonMap[it.seasonId]?.isCompleted == true }

            val oomTournaments = startedOrCompletedTournaments.groupBy { it.name }
                .flatMap { (_, tournaments) ->
                    tournaments.sortedWith(tournamentChronologicalDescendingComparator).take(2)
                }
                .sortedWith(tournamentChronologicalDescendingComparator)

            val ptOomTournaments = startedOrCompletedTournaments.filter {
                val tournamentType = it.type.uppercase()
                tournamentType.contains("PLAYERS_CHAMPIONSHIP") || tournamentType.contains("EUROPEAN_TOUR")
            }.groupBy { it.name }
                .flatMap { (_, tournaments) ->
                    tournaments.sortedWith(tournamentChronologicalDescendingComparator).take(1)
                }
                .sortedWith(tournamentChronologicalDescendingComparator)

            val pcOomTournaments = allTournaments.filter {
                currentSeason != null && it.seasonId == currentSeason.id && it.type.uppercase().contains("PLAYERS_CHAMPIONSHIP")
            }.sortedWith(tournamentChronologicalDescendingComparator)

            val etOomTournaments = allTournaments.filter {
                currentSeason != null && it.seasonId == currentSeason.id && it.type.uppercase().contains("EUROPEAN_TOUR")
            }.sortedWith(tournamentChronologicalDescendingComparator)

            val relevantTournaments = when (type) {
                OrderOfMeritType.OOM -> oomTournaments
                OrderOfMeritType.PT_OOM -> ptOomTournaments
                OrderOfMeritType.PC_OOM -> pcOomTournaments
                OrderOfMeritType.ET_OOM -> etOomTournaments
            }

            val playerPlacements = allPlacements.filter { it.playerId == playerId }
            val placementMap = playerPlacements.associateBy { it.tournamentId }

            val results = relevantTournaments.mapNotNull { tournament ->
                val placement = placementMap[tournament.id]
                if (placement != null) {
                    val season = seasonMap[tournament.seasonId]
                    val seasonNumber = season?.seasonNumber ?: 1
                    Triple(
                        seasonNumber,
                        tournament,
                        OomTournamentResultBreakdown(
                            tournamentName = tournament.name,
                            reachedRoundKey = placement.reachedRound,
                            prizeMoney = placement.prizeMoney
                        )
                    )
                } else {
                    null
                }
            }

            val seasonGroups = results.groupBy { it.first }
                .map { (seasonNumber, list) ->
                    OomSeasonGroupBreakdown(
                        seasonNumber = seasonNumber,
                        results = list.sortedByDescending { it.second.order }.map { it.third }
                    )
                }
                .sortedByDescending { it.seasonNumber }

            OrderOfMeritPlayerBreakdown(
                playerId = playerId,
                playerName = playerName,
                countryCode = countryCode,
                type = type,
                seasonGroups = seasonGroups
            )
        } catch (e: Exception) {
            getApplication<Application>().appContainer.reportError("Spieler-Details laden", e)
            null
        }
    }

    fun loadOrderOfMerit(careerId: Long) {
        if (careerId <= 0L) return
        this.currentCareerId = careerId

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                _oomEntries.value = getOrderOfMeritUseCase(careerId, OrderOfMeritType.OOM)
                _ptOomEntries.value = getOrderOfMeritUseCase(careerId, OrderOfMeritType.PT_OOM)
                _pcOomEntries.value = getOrderOfMeritUseCase(careerId, OrderOfMeritType.PC_OOM)
                _etOomEntries.value = getOrderOfMeritUseCase(careerId, OrderOfMeritType.ET_OOM)
            } catch (e: Exception) {
                getApplication<Application>().appContainer.reportError("Rangliste laden", e)
            }

            launch {
                try {
                    getOrderOfMeritUseCase.observeOrderOfMerit(careerId, OrderOfMeritType.OOM)
                        .collect { _oomEntries.value = it }
                } catch (e: Exception) {
                    getApplication<Application>().appContainer.reportError("Rangliste laden", e)
                }
            }
            launch {
                try {
                    getOrderOfMeritUseCase.observeOrderOfMerit(careerId, OrderOfMeritType.PT_OOM)
                        .collect { _ptOomEntries.value = it }
                } catch (e: Exception) {
                    getApplication<Application>().appContainer.reportError("Rangliste laden", e)
                }
            }
            launch {
                try {
                    getOrderOfMeritUseCase.observeOrderOfMerit(careerId, OrderOfMeritType.PC_OOM)
                        .collect { _pcOomEntries.value = it }
                } catch (e: Exception) {
                    getApplication<Application>().appContainer.reportError("Rangliste laden", e)
                }
            }
            launch {
                try {
                    getOrderOfMeritUseCase.observeOrderOfMerit(careerId, OrderOfMeritType.ET_OOM)
                        .collect { _etOomEntries.value = it }
                } catch (e: Exception) {
                    getApplication<Application>().appContainer.reportError("Rangliste laden", e)
                }
            }
        }
    }
}
