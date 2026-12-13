package com.walkon.app.domain.usecase

import com.walkon.app.data.db.SeasonRepository
import com.walkon.app.data.db.Tournament
import com.walkon.app.data.db.TournamentRepository
import com.walkon.app.domain.config.TournamentConfigLoader
import com.walkon.app.domain.enums.TournamentEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class GenerateSeasonCalendarUseCase(
    private val tournamentRepository: TournamentRepository,
    private val seasonRepository: SeasonRepository? = null
) {
    suspend operator fun invoke(seasonId: Long, shortTestSeason: Boolean = false): List<Tournament> = withContext(Dispatchers.IO) {
        val existing = tournamentRepository.getTournamentsListForSeason(seasonId)
        if (existing.isNotEmpty()) {
            return@withContext existing
        }

        val season = requireNotNull(seasonRepository) { "SeasonRepository wurde nicht initialisiert." }.getSeasonById(seasonId)
        val tournaments = createSeasonCalendar(seasonId, season.seasonNumber, shortTestSeason)
        tournamentRepository.insertTournaments(tournaments)
        tournamentRepository.getTournamentsListForSeason(seasonId)
    }

    fun createSeasonCalendar(seasonId: Long, seasonNumber: Int = 1, shortTestSeason: Boolean = false): List<Tournament> {
        val config = TournamentConfigLoader.safeConfig()
            ?: throw IllegalStateException("TournamentConfigLoader wurde nicht initialisiert.")

        val calendarYear = config.seasonYear + seasonNumber - 1

        val entries = if (!shortTestSeason) {
            config.calendar
        } else {
            val pcEntries = config.calendar.filter { it.type == TournamentEvent.PLAYERS_CHAMPIONSHIP }.take(3).toSet()
            val etEntries = config.calendar.filter { it.type == TournamentEvent.EUROPEAN_TOUR }.take(3)
            val etQualifierSlotKeys = etEntries.map { "QUAL_${it.slotKey}" }.toSet()
            val etQualifierEntries = config.calendar.filter { entry ->
                entry.type == TournamentEvent.QUALIFIER_ET && entry.slotKey in etQualifierSlotKeys
            }.toSet()

            config.calendar.filter { entry ->
                entry.type.isMajor ||
                (entry.type.isQualifier && entry.type != TournamentEvent.QUALIFIER_ET) ||
                entry in pcEntries ||
                entry in etEntries ||
                entry in etQualifierEntries
            }
        }

        return entries.mapIndexed { index, entry ->
            val startDate = entry.startMonthDay.atYear(calendarYear)
            val endYear = if (entry.endsInNextCalendarYear) calendarYear + 1 else calendarYear
            val endDate = entry.endMonthDay.atYear(endYear)

            Tournament(
                seasonId = seasonId,
                name = entry.name,
                type = entry.type.name,
                order = index + 1,
                hostCountry = entry.hostCountry,
                hostCity = entry.hostCity,
                slotKey = entry.slotKey,
                startDateEpochDay = startDate.toEpochDay(),
                endDateEpochDay = endDate.toEpochDay()
            )
        }
    }
}
