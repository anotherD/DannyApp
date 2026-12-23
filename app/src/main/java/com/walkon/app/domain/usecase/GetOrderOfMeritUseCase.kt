package com.walkon.app.domain.usecase

import com.walkon.app.data.db.CareerRepository
import com.walkon.app.data.db.PlayerRepository
import com.walkon.app.data.db.Season
import com.walkon.app.data.db.SeasonRepository
import com.walkon.app.data.db.Tournament
import com.walkon.app.data.db.TournamentParticipant
import com.walkon.app.data.db.TournamentRepository
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.config.TournamentConfigLoader
import com.walkon.app.domain.enums.OrderOfMeritType
import com.walkon.app.domain.enums.SkillLevel
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.enums.TournamentRound
import com.walkon.app.domain.model.PlayerRankingSummary
import com.walkon.app.domain.model.PlayerSeasonStats
import com.walkon.app.domain.model.OomSeasonGroupBreakdown
import com.walkon.app.domain.model.OomTournamentResultBreakdown
import com.walkon.app.domain.model.OrderOfMeritEntry
import com.walkon.app.domain.model.OrderOfMeritPlayerBreakdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.random.Random

class GetOrderOfMeritUseCase(
    private val careerRepository: CareerRepository,
    private val seasonRepository: SeasonRepository,
    private val tournamentRepository: TournamentRepository,
    private val playerRepository: PlayerRepository
) {

    suspend operator fun invoke(careerId: Long, type: OrderOfMeritType): List<OrderOfMeritEntry> = withContext(Dispatchers.IO) {
        require(careerId > 0L) { "Ungültige Karriere-ID: $careerId" }
        val seasons = seasonRepository.getSeasonsListForCareer(careerId)
        require(seasons.isNotEmpty()) { "Keine Saisons für Karriere-ID $careerId gefunden" }

        val seasonIds = seasons.map { it.id }
        val currentSeason = seasonRepository.getCurrentSeasonForCareer(careerId)

        val allTournaments = tournamentRepository.getTournamentsListForSeasons(seasonIds)

        val allPlacements = tournamentRepository.getPlacementsForSeasons(seasonIds)
        val allPlayers = playerRepository.getAllPlayersList()
        val playerMap = allPlayers.associateBy { it.id }

        val careerWithProfile = careerRepository.getCareerById(careerId)
        val userName = careerWithProfile.playerName
        val userCountryCode = careerWithProfile.countryCode
        val userAvatarPath = careerWithProfile.avatarPath
        val userSkill = SkillLevel.DEFAULT.value

        val seasonMap = seasons.associateBy { it.id }
        val tournamentMap = allTournaments.associateBy { it.id }
        val playerResetEpochDayMap = resolvePlayerPrizeResetEpochDays(seasons, allTournaments)

        val relevantTournaments = resolveRelevantTournaments(type, currentSeason, allTournaments, seasonMap)
        val oomTournaments = if (type == OrderOfMeritType.OOM) {
            relevantTournaments
        } else {
            resolveRelevantTournaments(OrderOfMeritType.OOM, currentSeason, allTournaments, seasonMap)
        }

        val selectedTournamentIds = relevantTournaments.map { it.id }.toSet()
        val filteredPlacements = allPlacements.filter { placement ->
            if (placement.tournamentId !in selectedTournamentIds) return@filter false
            val resetEpoch = playerResetEpochDayMap[placement.playerId]
            if (resetEpoch == null) {
                true
            } else {
                val tournament = tournamentMap[placement.tournamentId]
                tournament != null && tournament.endDateEpochDay >= resetEpoch
            }
        }
        val tourCards = seasonRepository.getTourCardsListForSeason(currentSeason.id)
        val tourCardYearByPlayerId = tourCards.associate { it.tourCard.playerId to it.tourCard.tourCardYear }

        val prizeMoneyMap = mutableMapOf<Long, Double>()

        // Ensure user is in map
        prizeMoneyMap[USER_ID] = 0.0

        for (tcPlayerId in tourCardYearByPlayerId.keys) {
            if (tcPlayerId == USER_ID || playerMap.containsKey(tcPlayerId)) {
                prizeMoneyMap.putIfAbsent(tcPlayerId, 0.0)
            }
        }

        for (placement in filteredPlacements) {
            val current = prizeMoneyMap[placement.playerId] ?: 0.0
            prizeMoneyMap[placement.playerId] = current + placement.prizeMoney
        }

        val placementPrizeMap = allPlacements
            .filter { placement ->
                val resetEpoch = playerResetEpochDayMap[placement.playerId]
                if (resetEpoch == null) {
                    true
                } else {
                    val tournament = tournamentMap[placement.tournamentId]
                    tournament != null && tournament.endDateEpochDay >= resetEpoch
                }
            }
            .associate { (it.playerId to it.tournamentId) to it.prizeMoney }

        val entries = prizeMoneyMap.map { (playerId, prizeMoney) ->
            val isUser = playerId == USER_ID
            val name: String
            val countryCode: String
            val skill: Int

            if (isUser) {
                name = userName
                countryCode = userCountryCode
                skill = userSkill
            } else {
                val player = requireNotNull(playerMap[playerId]) { "CPU-Spieler mit ID $playerId nicht gefunden" }
                name = player.name
                countryCode = player.countryCode
                skill = player.skill
            }

            val tourCardYear = tourCardYearByPlayerId[playerId] ?: 0

            OrderOfMeritEntry(
                playerId = playerId,
                name = name,
                countryCode = countryCode,
                skill = skill,
                prizeMoney = prizeMoney,
                rank = 0,
                isUser = isUser,
                avatarPath = if (isUser) userAvatarPath else null,
                tourCardYear = tourCardYear
            )
        }

        val tieBreakerSeed = careerId * 31L + type.ordinal.toLong()
        val shuffledPlayerIds = entries.map { it.playerId }.shuffled(Random(tieBreakerSeed))
        val randomTieBreakerMap = shuffledPlayerIds.mapIndexed { index, playerId -> playerId to index }.toMap()

        // PDC Countback Rule (Section 3.2): Gesamtpreisgeld DESC -> Countback Sub-Rangliste -> Countback OOM -> Los (Zufall)
        val sorted = entries.sortedWith { entryA, entryB ->
            val prizeDiff = entryB.prizeMoney.compareTo(entryA.prizeMoney)
            if (prizeDiff != 0) return@sortedWith prizeDiff

            val countbackDiff = compareCountback(entryA.playerId, entryB.playerId, relevantTournaments, placementPrizeMap)
            if (countbackDiff != 0) return@sortedWith countbackDiff

            if (type != OrderOfMeritType.OOM) {
                val oomTotalA = oomTournaments.sumOf { placementPrizeMap[entryA.playerId to it.id] ?: 0.0 }
                val oomTotalB = oomTournaments.sumOf { placementPrizeMap[entryB.playerId to it.id] ?: 0.0 }
                val oomTotalDiff = oomTotalB.compareTo(oomTotalA)
                if (oomTotalDiff != 0) return@sortedWith oomTotalDiff

                val oomCountbackDiff = compareCountback(entryA.playerId, entryB.playerId, oomTournaments, placementPrizeMap)
                if (oomCountbackDiff != 0) return@sortedWith oomCountbackDiff
            }

            val tieBreakerA = requireNotNull(randomTieBreakerMap[entryA.playerId]) { "Tie-Breaker-Los für Spieler ${entryA.playerId} nicht gefunden" }
            val tieBreakerB = requireNotNull(randomTieBreakerMap[entryB.playerId]) { "Tie-Breaker-Los für Spieler ${entryB.playerId} nicht gefunden" }
            tieBreakerA.compareTo(tieBreakerB)
        }

        sorted.mapIndexed { index, entry ->
            entry.copy(rank = index + 1)
        }
    }

    suspend fun getPlayerBreakdown(
        careerId: Long,
        playerId: Long,
        type: OrderOfMeritType
    ): OrderOfMeritPlayerBreakdown = withContext(Dispatchers.IO) {
        require(careerId > 0L) { "Ungültige Karriere-ID: $careerId" }
        require(playerId == USER_ID || playerId > 0L) { "Ungültige Spieler-ID: $playerId" }

        val seasons = seasonRepository.getSeasonsListForCareer(careerId)
        require(seasons.isNotEmpty()) { "Keine Saisons für Karriere-ID $careerId gefunden" }

        val seasonIds = seasons.map { it.id }
        val currentSeason = seasonRepository.getCurrentSeasonForCareer(careerId)
        val allTournaments = tournamentRepository.getTournamentsListForSeasons(seasonIds)
        val seasonMap = seasons.associateBy { it.id }

        val playerName: String
        val countryCode: String
        val avatarPath: String?
        if (playerId == USER_ID) {
            val careerWithProfile = careerRepository.getCareerById(careerId)
            playerName = careerWithProfile.playerName
            countryCode = careerWithProfile.countryCode
            avatarPath = careerWithProfile.avatarPath
        } else {
            val player = playerRepository.getPlayerById(playerId)
            playerName = player.name
            countryCode = player.countryCode
            avatarPath = null
        }

        val allPlacements = tournamentRepository.getPlacementsForSeasons(seasonIds)
        val playerResetEpochDayMap = resolvePlayerPrizeResetEpochDays(seasons, allTournaments)
        val resetEpoch = playerResetEpochDayMap[playerId]
        val placementMap = allPlacements.filter { placement ->
            if (placement.playerId != playerId) return@filter false
            if (resetEpoch == null) {
                true
            } else {
                val tournament = allTournaments.find { it.id == placement.tournamentId }
                tournament != null && tournament.endDateEpochDay >= resetEpoch
            }
        }.associateBy { it.tournamentId }

        val breakdownsByType = OrderOfMeritType.entries.associateWith { oomType ->
            buildSeasonGroupsForType(oomType, currentSeason, allTournaments, seasonMap, placementMap)
        }

        val rankings = OrderOfMeritType.entries.map { oomType ->
            val entries = invoke(careerId, oomType)
            val entry = entries.find { it.playerId == playerId }
            PlayerRankingSummary(
                type = oomType,
                rank = entry?.rank,
                prizeMoney = entry?.prizeMoney
            )
        }

        val currentSeasonTournaments = allTournaments.filter { it.seasonId == currentSeason.id }
        val mainTournamentIds = currentSeasonTournaments
            .filter { !TournamentEvent.valueOf(it.type).isQualifier }
            .map { it.id }
            .toSet()

        val tournamentWins = allPlacements.count { placement ->
            placement.playerId == playerId &&
                    placement.tournamentId in mainTournamentIds &&
                    placement.reachedRound == TournamentRound.WINNER.name
        }

        val seasonStatsList = tournamentRepository.getStatsForPlayerInSeason(playerId, currentSeason.id)
        val totalPoints = seasonStatsList.sumOf { it.totalPointsScored }
        val totalDarts = seasonStatsList.sumOf { it.totalDartsThrown }
        val threeDartAverage = if (totalDarts > 0) (totalPoints * 3.0) / totalDarts else null

        val totalFirst9Points = seasonStatsList.sumOf { it.pointsFirst9 }
        val totalFirst9Darts = seasonStatsList.sumOf { it.dartsFirst9 }
        val first9Average = if (totalFirst9Darts > 0) (totalFirst9Points * 3.0) / totalFirst9Darts else null
        val totalPointsTill170 = seasonStatsList.sumOf { it.pointsTill170 }
        val totalDartsTill170 = seasonStatsList.sumOf { it.dartsTill170 }
        val averageTill170 = if (totalDartsTill170 > 0) (totalPointsTill170 * 3.0) / totalDartsTill170 else null
        val totalPointsTill100 = seasonStatsList.sumOf { it.pointsTill100 }
        val totalDartsTill100 = seasonStatsList.sumOf { it.dartsTill100 }
        val averageTill100 = if (totalDartsTill100 > 0) (totalPointsTill100 * 3.0) / totalDartsTill100 else null

        val checkoutsHit = seasonStatsList.sumOf { it.checkoutsHit }
        val checkoutAttempts = seasonStatsList.sumOf { it.checkoutAttempts }
        val highFinish = seasonStatsList.maxOfOrNull { it.highFinish }?.takeIf { it > 0 }
        val total180s = seasonStatsList.sumOf { it.count180 }

        val seasonStats = PlayerSeasonStats(
            seasonNumber = currentSeason.seasonNumber,
            tournamentWins = tournamentWins,
            threeDartAverage = threeDartAverage,
            first9Average = first9Average,
            averageTill170 = averageTill170,
            averageTill100 = averageTill100,
            checkoutsHit = checkoutsHit,
            checkoutAttempts = checkoutAttempts,
            highFinish = highFinish,
            total180s = total180s
        )

        val tourCardYear = seasonRepository.getTourCardsListForSeason(currentSeason.id).find { it.tourCard.playerId == playerId }?.tourCard?.tourCardYear ?: 0

        OrderOfMeritPlayerBreakdown(
            playerId = playerId,
            playerName = playerName,
            countryCode = countryCode,
            type = type,
            breakdownsByType = breakdownsByType,
            rankings = rankings,
            seasonStats = seasonStats,
            avatarPath = avatarPath,
            tourCardYear = tourCardYear
        )
    }

    private fun buildSeasonGroupsForType(
        oomType: OrderOfMeritType,
        currentSeason: Season,
        allTournaments: List<Tournament>,
        seasonMap: Map<Long, Season>,
        placementMap: Map<Long, TournamentParticipant>
    ): List<OomSeasonGroupBreakdown> {
        val relevantTournaments = resolveRelevantTournaments(oomType, currentSeason, allTournaments, seasonMap)

        val results = relevantTournaments.mapNotNull { tournament ->
            val placement = placementMap[tournament.id]
            if (placement != null) {
                val season = requireNotNull(seasonMap[tournament.seasonId]) { "Season mit ID ${tournament.seasonId} nicht gefunden" }
                Triple(
                    season.seasonNumber,
                    tournament,
                    OomTournamentResultBreakdown(
                        tournamentId = tournament.id,
                        tournamentName = tournament.name,
                        reachedRoundKey = placement.reachedRound,
                        prizeMoney = placement.prizeMoney,
                        isQualifier = TournamentEvent.valueOf(tournament.type).isQualifier
                    )
                )
            } else {
                null
            }
        }

        return results
            .groupBy { (seasonNumber, _, _) -> seasonNumber }
            .map { (seasonNumber, list) ->
                OomSeasonGroupBreakdown(
                    seasonNumber = seasonNumber,
                    results = list
                        .sortedWith(compareByDescending<Triple<Int, Tournament, OomTournamentResultBreakdown>> { it.second.order }.thenByDescending { it.second.id })
                        .map { (_, _, breakdown) -> breakdown }
                )
            }
            .sortedByDescending { it.seasonNumber }
    }

    private suspend fun resolvePlayerPrizeResetEpochDays(
        seasons: List<Season>,
        allTournaments: List<Tournament>
    ): Map<Long, Long> {
        val validSeasons = seasons.filter { it.seasonNumber >= 1 }.sortedBy { it.seasonNumber }
        if (validSeasons.isEmpty()) return emptyMap()

        val seasonCards = seasonRepository.getTourCardsForSeasons(validSeasons.map { it.id })
            .groupBy { it.seasonId }

        val playerResetMap = mutableMapOf<Long, Long>()
        val seasonByNumber = validSeasons.associateBy { it.seasonNumber }

        for (season in validSeasons) {
            if (season.seasonNumber < 2) continue
            val prevSeason = seasonByNumber[season.seasonNumber - 1] ?: continue
            val prevCards = seasonCards[prevSeason.id] ?: emptyList()
            val currentCards = seasonCards[season.id] ?: emptyList()
            val currentCardMap = currentCards.associateBy { it.playerId }

            val baseYear = TournamentConfigLoader.safeConfig()?.seasonYear ?: 2027
            val resetEpochDay = LocalDate.of(baseYear + season.seasonNumber - 1, 1, 4).toEpochDay()

            for (prevCard in prevCards) {
                val currentCard = currentCardMap[prevCard.playerId]
                val lostTourCard = (currentCard == null || currentCard.isResetAfterCardLoss)
                if (lostTourCard) {
                    val existing = playerResetMap[prevCard.playerId]
                    if (existing == null || resetEpochDay > existing) {
                        playerResetMap[prevCard.playerId] = resetEpochDay
                    }
                }
            }
        }

        return playerResetMap
    }

    private fun resolveReferenceDate(currentSeason: Season, allTournaments: List<Tournament>): LocalDate {
        val startedInCurrentSeason = allTournaments.filter {
            it.seasonId == currentSeason.id && (it.isCompleted || it.currentRound != null)
        }
        return if (startedInCurrentSeason.isNotEmpty()) {
            LocalDate.ofEpochDay(startedInCurrentSeason.maxOf { it.endDateEpochDay })
        } else {
            val baseYear = TournamentConfigLoader.safeConfig()?.seasonYear ?: 2027
            LocalDate.of(baseYear + currentSeason.seasonNumber - 1, 1, 4)
        }
    }

    private fun resolveRelevantTournaments(
        type: OrderOfMeritType,
        currentSeason: Season,
        allTournaments: List<Tournament>,
        seasonMap: Map<Long, Season>
    ): List<Tournament> {
        val tournamentChronologicalDescendingComparator = compareByDescending<Tournament> { it.endDateEpochDay }
            .thenByDescending { it.order }
            .thenByDescending { it.id }

        val startedOrCompletedTournaments = allTournaments.filter { it.isCompleted || it.currentRound != null || seasonMap[it.seasonId]?.isCompleted == true }

        val referenceDate = resolveReferenceDate(currentSeason, allTournaments)
        val oomCutoffDate = referenceDate.minusYears(2)
        val ptOomCutoffDate = referenceDate.minusYears(1)

        val oomTournaments = startedOrCompletedTournaments
            .filter { LocalDate.ofEpochDay(it.endDateEpochDay).isAfter(oomCutoffDate) }
            .groupBy { it.slotKey }
            .flatMap { (_, tournaments) ->
                tournaments.sortedWith(tournamentChronologicalDescendingComparator).take(2)
            }
            .sortedWith(tournamentChronologicalDescendingComparator)

        val ptOomTournaments = startedOrCompletedTournaments
            .filter {
                val tournamentType = it.type.uppercase()
                (tournamentType.contains("PLAYERS_CHAMPIONSHIP") || tournamentType.contains("EUROPEAN_TOUR")) &&
                        LocalDate.ofEpochDay(it.endDateEpochDay).isAfter(ptOomCutoffDate)
            }
            .groupBy { it.slotKey }
            .flatMap { (_, tournaments) ->
                tournaments.sortedWith(tournamentChronologicalDescendingComparator).take(1)
            }
            .sortedWith(tournamentChronologicalDescendingComparator)

        val pcOomTournaments = allTournaments.filter {
            it.seasonId == currentSeason.id && it.type.uppercase().contains("PLAYERS_CHAMPIONSHIP")
        }.sortedWith(tournamentChronologicalDescendingComparator)

        val etOomTournaments = allTournaments.filter {
            it.seasonId == currentSeason.id && it.type.uppercase().contains("EUROPEAN_TOUR")
        }.sortedWith(tournamentChronologicalDescendingComparator)

        return when (type) {
            OrderOfMeritType.OOM -> oomTournaments
            OrderOfMeritType.PT_OOM -> ptOomTournaments
            OrderOfMeritType.PC_OOM -> pcOomTournaments
            OrderOfMeritType.ET_OOM -> etOomTournaments
        }
    }

    /**
     * Vergleicht zwei Spieler anhand der PDC-Countback-Regel auf einer Liste chronologisch absteigend sortierter Turniere.
     * 1. Kumulierte Preisgeldsumme der letzten 4 Turniere.
     * 2. Schrittweiser Vergleich des 5., 6., ... Turniers bis zum Anfang des Fensters.
     * Gibt einen negativen Wert zurück, wenn playerA vor playerB rangiert (höheres Preisgeld).
     */
    private fun compareCountback(
        playerA: Long,
        playerB: Long,
        tournaments: List<Tournament>,
        placementPrizeMap: Map<Pair<Long, Long>, Double>
    ): Int {
        if (tournaments.isEmpty()) return 0

        val last4Tournaments = tournaments.take(4)
        val sumA4 = last4Tournaments.sumOf { placementPrizeMap[playerA to it.id] ?: 0.0 }
        val sumB4 = last4Tournaments.sumOf { placementPrizeMap[playerB to it.id] ?: 0.0 }
        val diff4 = sumB4.compareTo(sumA4)
        if (diff4 != 0) return diff4

        for (i in 4 until tournaments.size) {
            val tournament = tournaments[i]
            val prizeA = placementPrizeMap[playerA to tournament.id] ?: 0.0
            val prizeB = placementPrizeMap[playerB to tournament.id] ?: 0.0
            val diff = prizeB.compareTo(prizeA)
            if (diff != 0) return diff
        }

        return 0
    }

    /**
     * Beobachtet reaktiv Saisons und Platzierungen für eine Karriere
     * und emittiert bei jeder Änderung die berechnete Order of Merit Einträge.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun observeOrderOfMerit(careerId: Long, type: OrderOfMeritType): Flow<List<OrderOfMeritEntry>> {
        require(careerId > 0L) { "Ungültige Karriere-ID: $careerId" }
        return seasonRepository.getSeasonsForCareer(careerId)
            .flatMapLatest { seasons ->
                if (seasons.isEmpty()) {
                    flowOf(emptyList())
                } else {
                    val seasonIds = seasons.map { it.id }
                    val currentSeason = requireNotNull(seasons.maxByOrNull { it.seasonNumber }) { "Keine Saison für Karriere-ID $careerId gefunden" }
                    combine(
                        tournamentRepository.getPlacementsFlowForSeasons(seasonIds),
                        seasonRepository.getTourCardsForSeason(currentSeason.id)
                    ) { _, _ ->
                        invoke(careerId, type)
                    }
                }
            }
    }
}
