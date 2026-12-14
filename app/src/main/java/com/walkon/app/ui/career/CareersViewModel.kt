package com.walkon.app.ui.career

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.walkon.app.R
import com.walkon.app.appContainer
import com.walkon.app.data.db.Career
import com.walkon.app.data.db.CareerWithProfile
import com.walkon.app.data.db.UserProfile
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

sealed interface CareersUiState {
    object Loading : CareersUiState
    data class Success(val careers: List<CareerWithProfile>) : CareersUiState
}

sealed interface SaveCareerResult {
    data class Success(val careerName: String, val level: Int) : SaveCareerResult
    data class Error(val message: String) : SaveCareerResult
}

class CareersViewModel(application: Application) : AndroidViewModel(application) {

    private val careerRepository = application.appContainer.careerRepository
    private val userProfileRepository = application.appContainer.userProfileRepository

    val careersState: StateFlow<CareersUiState> = careerRepository.careersFlow
        .map { CareersUiState.Success(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = CareersUiState.Loading
        )

    suspend fun getUserProfiles(): List<UserProfile> {
        return userProfileRepository.getUserProfiles()
    }

    suspend fun saveCareer(career: Career, prefillOrderOfMerit: Boolean = true, shortTestSeason: Boolean = false): SaveCareerResult {
        return try {
            careerRepository.saveCareer(career, prefillOrderOfMerit, shortTestSeason)
            SaveCareerResult.Success(career.name, career.level)
        } catch (e: Exception) {
            getApplication<Application>().appContainer.reportError("Karriere-Aktion", e)
            SaveCareerResult.Error(e.localizedMessage ?: getApplication<Application>().getString(R.string.error_save_career))
        }
    }

    /**
     * Updates the name of an existing career after validation.
     */
    suspend fun updateCareerName(career: Career, newName: String): SaveCareerResult {
        val trimmedName = newName.trim()
        if (trimmedName.isEmpty()) {
            return SaveCareerResult.Error(getApplication<Application>().getString(R.string.careers_create_error_empty_name))
        }
        return try {
            careerRepository.updateCareer(career.copy(name = trimmedName))
            SaveCareerResult.Success(trimmedName, career.level)
        } catch (exception: Exception) {
            getApplication<Application>().appContainer.reportError("Karriere-Aktion", exception)
            SaveCareerResult.Error(exception.localizedMessage ?: getApplication<Application>().getString(R.string.error_save_career))
        }
    }

    suspend fun deleteCareer(careerId: Long) {
        require(careerId > 0L) { "Ungültige Karriere-ID: $careerId" }
        try {
            careerRepository.deleteCareer(careerId)
        } catch (e: Exception) {
            getApplication<Application>().appContainer.reportError("Karriere-Aktion", e)
            throw e
        }
    }
}
