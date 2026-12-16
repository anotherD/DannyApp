package com.walkon.app.ui.career

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.walkon.app.appContainer
import com.walkon.app.data.db.CareerWithProfile
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.OrderOfMeritType
import com.walkon.app.ui.model.PlayerUiInfo
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface CareerDetailState {
    object Loading : CareerDetailState
    object InvalidId : CareerDetailState
    data class Success(val careerWithProfile: CareerWithProfile) : CareerDetailState
    data class Error(val message: String) : CareerDetailState
}

class CareerDetailViewModel(
    application: Application,
    private val savedStateHandle: SavedStateHandle
) : AndroidViewModel(application) {

    private val appContainer = application.appContainer
    private val careerRepository = appContainer.careerRepository
    private val seasonRepository = appContainer.seasonRepository
    private val _careerState = MutableStateFlow<CareerDetailState>(CareerDetailState.Loading)
    val careerState: StateFlow<CareerDetailState> = _careerState.asStateFlow()

    private val _openRankingEvent = MutableSharedFlow<OrderOfMeritType>(extraBufferCapacity = 1)
    val openRankingEvent: SharedFlow<OrderOfMeritType> = _openRankingEvent.asSharedFlow()

    private val _openCalendarEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val openCalendarEvent: SharedFlow<Unit> = _openCalendarEvent.asSharedFlow()

    private val _openStatsEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val openStatsEvent: SharedFlow<Unit> = _openStatsEvent.asSharedFlow()

    fun requestOpenRanking(type: OrderOfMeritType) {
        _openRankingEvent.tryEmit(type)
    }

    fun requestOpenCalendar() {
        _openCalendarEvent.tryEmit(Unit)
    }

    fun requestOpenStats() {
        _openStatsEvent.tryEmit(Unit)
    }

    init {
        val restoredCareerId = savedStateHandle.get<Long>("state_career_id") ?: -1L
        if (restoredCareerId > 0L) {
            loadCareer(restoredCareerId)
        }
    }

    fun loadCareer(careerId: Long) {
        savedStateHandle["state_career_id"] = careerId
        if (careerId <= 0L) {
            _careerState.value = CareerDetailState.InvalidId
            return
        }

        viewModelScope.launch {
            _careerState.value = CareerDetailState.Loading
            try {
                val careerWithProfile = careerRepository.getCareerById(careerId)
                _careerState.value = CareerDetailState.Success(careerWithProfile)
            } catch (e: Exception) {
                getApplication<Application>().appContainer.reportError("Karriere laden", e)
                _careerState.value = CareerDetailState.Error(e.message ?: "Unbekannter Fehler")
            }
        }
    }

    suspend fun loadQSchoolWinners(seasonId: Long): Pair<Int, List<PlayerUiInfo>>? {
        val currentCareerId = savedStateHandle.get<Long>("state_career_id") ?: -1L
        require(currentCareerId > 0L) { "Ungültige Karriere-ID: $currentCareerId" }
        return try {
            val season = seasonRepository.getSeasonById(seasonId)
            val careerWithProfile = careerRepository.getCareerById(currentCareerId)
            val winnersWithPlayer = seasonRepository.getQSchoolWinnersForSeason(seasonId)

            val userWinner = winnersWithPlayer.find { it.tourCard.playerId == USER_ID }
            val userPlayerUi = userWinner?.let {
                PlayerUiInfo(
                    id = USER_ID,
                    name = careerWithProfile.playerName,
                    countryCode = careerWithProfile.countryCode
                )
            }

            val cpuWinners = winnersWithPlayer
                .filter { it.tourCard.playerId != USER_ID }
                .map { tcWithPlayer ->
                    val player = requireNotNull(tcWithPlayer.player) { "CPU-Spieler mit ID ${tcWithPlayer.tourCard.playerId} nicht gefunden" }
                    PlayerUiInfo(
                        id = player.id,
                        name = player.name,
                        countryCode = player.countryCode
                    )
                }
                .sortedBy { it.name }

            val winnersList = mutableListOf<PlayerUiInfo>()
            if (userPlayerUi != null) {
                winnersList.add(userPlayerUi)
            }
            winnersList.addAll(cpuWinners)

            season.seasonNumber to winnersList
        } catch (e: Exception) {
            appContainer.reportError("Q-School Gewinner laden", e)
            null
        }
    }
}
