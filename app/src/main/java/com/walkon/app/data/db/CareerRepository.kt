package com.walkon.app.data.db

import androidx.room.withTransaction
import com.walkon.app.domain.usecase.InitializeCareerOomUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class CareerRepository(
    private val careerDao: CareerDao,
    private val seasonRepository: SeasonRepository,
    private val initializeCareerOomUseCase: InitializeCareerOomUseCase? = null,
    private val database: AppDatabase? = null
) {

    val careersFlow: Flow<List<CareerWithProfile>> = careerDao.getAllCareers()

    suspend fun getCareers(): List<CareerWithProfile> = withContext(Dispatchers.IO) {
        careerDao.getAllCareersList()
    }

    /**
     * Retrieves a career with profile by its ID.
     * Throws [IllegalArgumentException] if ID is invalid or [IllegalStateException] if career is not found.
     *
     * @param id The career ID.
     * @return The [CareerWithProfile] instance.
     */
    suspend fun getCareerById(id: Long): CareerWithProfile = withContext(Dispatchers.IO) {
        require(id > 0L) { "Ungültige Karriere-ID: $id" }
        requireNotNull(careerDao.getCareerById(id)) { "Karriere mit ID $id nicht gefunden" }
    }

    suspend fun getCareerCountForProfile(profileId: Long): Int = withContext(Dispatchers.IO) {
        careerDao.getCareerCountForProfile(profileId)
    }

    suspend fun saveCareer(career: Career, prefillOrderOfMerit: Boolean = true, shortTestSeason: Boolean = false): Long = withContext(Dispatchers.IO) {
        val performSave = suspend {
            val isNewCareer = career.id == 0L
            val careerId = careerDao.insertCareer(career)
            if (isNewCareer) {
                if (prefillOrderOfMerit) {
                    checkNotNull(initializeCareerOomUseCase) { "InitializeCareerOomUseCase wurde nicht initialisiert" }
                    initializeCareerOomUseCase(careerId)
                }
                seasonRepository.createSeason(careerId, shortTestSeason)
            }
            careerId
        }

        val db = database
        if (db != null) {
            db.withTransaction { performSave() }
        } else {
            performSave()
        }
    }

    /**
     * Updates an existing career in the database.
     */
    suspend fun updateCareer(career: Career) = withContext(Dispatchers.IO) {
        require(career.id > 0L) { "Cannot update career without valid ID" }
        careerDao.updateCareer(career)
    }

    suspend fun deleteCareer(id: Long) = withContext(Dispatchers.IO) {
        careerDao.deleteCareerById(id)
    }
}
