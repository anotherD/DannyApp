package com.walkon.app.domain.usecase

import com.walkon.app.data.db.MatchPlayerStatsEntity
import com.walkon.app.data.db.MatchThrowEntity
import com.walkon.app.data.db.TournamentMatchDao
import com.walkon.app.data.db.TournamentRepository
import com.walkon.app.data.db.USER_ID
import com.walkon.app.data.db.UserMatchStatsWithTimestamp
import com.walkon.app.data.db.UserThrowWithMatchTimestamp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class GetCareerPeriodStatsUseCaseTest {

    private class FakeMatchStatsDao : com.walkon.app.data.db.MatchStatsDao {
        val statsList = mutableListOf<UserMatchStatsWithTimestamp>()
        val throwsList = mutableListOf<UserThrowWithMatchTimestamp>()

        override suspend fun insertMatchPlayerStats(stats: List<MatchPlayerStatsEntity>) {}
        override suspend fun getStatsForMatch(matchId: Long): List<MatchPlayerStatsEntity> = emptyList()
        override fun getStatsFlowForPlayer(playerId: Long) = kotlinx.coroutines.flow.flowOf(emptyList<MatchPlayerStatsEntity>())
        override suspend fun getStatsForPlayerInSeason(playerId: Long, seasonId: Long): List<MatchPlayerStatsEntity> = emptyList()
        override suspend fun getCompletedUserMatchStatsForCareer(careerId: Long, userId: Long): List<UserMatchStatsWithTimestamp> =
            statsList.filter { it.stats.playerId == userId }

        override suspend fun insertMatchThrows(throws: List<MatchThrowEntity>) {}
        override suspend fun getThrowsForMatch(matchId: Long): List<MatchThrowEntity> = emptyList()
        override suspend fun getCompletedUserThrowsForCareer(careerId: Long, userId: Long): List<UserThrowWithMatchTimestamp> =
            throwsList.filter { it.dartThrow.playerId == userId }

        override suspend fun deleteThrowsForMatch(matchId: Long) {}
        override suspend fun deleteThrowsFromId(matchId: Long, setNumber: Int, legNumber: Int, firstThrowIdToDelete: Long) {}
    }

    private class FakeTournamentDao : com.walkon.app.data.db.TournamentDao {
        override fun getTournamentsForSeason(seasonId: Long) = kotlinx.coroutines.flow.flowOf(emptyList<com.walkon.app.data.db.Tournament>())
        override suspend fun getTournamentsListForSeason(seasonId: Long) = emptyList<com.walkon.app.data.db.Tournament>()
        override suspend fun getTournamentsListForSeasons(seasonIds: List<Long>) = emptyList<com.walkon.app.data.db.Tournament>()
        override suspend fun getTournamentById(id: Long) = null
        override suspend fun insertTournament(tournament: com.walkon.app.data.db.Tournament) = 1L
        override suspend fun insertTournaments(tournaments: List<com.walkon.app.data.db.Tournament>) {}
        override suspend fun updateTournament(tournament: com.walkon.app.data.db.Tournament) {}
        override suspend fun deleteTournament(tournament: com.walkon.app.data.db.Tournament) {}
        override suspend fun deleteTournamentById(id: Long) {}
        override suspend fun deleteTournamentsForSeason(seasonId: Long) {}
    }

    private class FakeMatchDao : TournamentMatchDao {
        override fun getMatchesForTournament(tournamentId: Long) = kotlinx.coroutines.flow.flowOf(emptyList<com.walkon.app.data.db.TournamentMatch>())
        override fun getMatchesFlowForSeason(seasonId: Long) = kotlinx.coroutines.flow.flowOf(emptyList<com.walkon.app.data.db.TournamentMatch>())
        override suspend fun getMatchesListForTournament(tournamentId: Long) = emptyList<com.walkon.app.data.db.TournamentMatch>()
        override suspend fun getMatchesListForSeason(seasonId: Long) = emptyList<com.walkon.app.data.db.TournamentMatch>()
        override suspend fun getMatchById(id: Long) = null
        override suspend fun getUserMatchHistoryRecords(careerId: Long, userId: Long) = emptyList<com.walkon.app.data.db.UserMatchHistoryRecord>()
        override suspend fun getCompletedMatchesBetweenPlayers(careerId: Long, player1Id: Long, player2Id: Long) = emptyList<com.walkon.app.data.db.TournamentMatch>()
        override suspend fun insertMatch(match: com.walkon.app.data.db.TournamentMatch) = 1L
        override suspend fun insertMatches(matches: List<com.walkon.app.data.db.TournamentMatch>) {}
        override suspend fun updateMatch(match: com.walkon.app.data.db.TournamentMatch) {}
        override suspend fun updateMatches(matches: List<com.walkon.app.data.db.TournamentMatch>) {}
    }

    private class FakeParticipantDao : com.walkon.app.data.db.TournamentParticipantDao {
        override suspend fun getParticipantsForTournament(tournamentId: Long) = emptyList<com.walkon.app.data.db.TournamentParticipant>()
        override suspend fun getSeededParticipantsForTournament(tournamentId: Long) = emptyList<com.walkon.app.data.db.TournamentParticipant>()
        override suspend fun getParticipantForPlayerInTournament(tournamentId: Long, playerId: Long) = null
        override suspend fun getParticipantsForSeasons(seasonIds: List<Long>) = emptyList<com.walkon.app.data.db.TournamentParticipant>()
        override fun getParticipantsFlowForSeasons(seasonIds: List<Long>) = kotlinx.coroutines.flow.flowOf(emptyList<com.walkon.app.data.db.TournamentParticipant>())
        override suspend fun insertParticipants(participants: List<com.walkon.app.data.db.TournamentParticipant>) {}
        override suspend fun updateParticipant(participant: com.walkon.app.data.db.TournamentParticipant) {}
    }

    @Test
    fun testEmptyDataReturnsEmptyList() = runBlocking {
        val fakeMatchStatsDao = FakeMatchStatsDao()
        val repository = TournamentRepository(FakeTournamentDao(), FakeMatchDao(), FakeParticipantDao(), null, fakeMatchStatsDao)
        val useCase = GetCareerPeriodStatsUseCase(repository)

        val result = useCase(careerId = 1L, granularity = StatsPeriodGranularity.DAY)
        assertTrue(result.isEmpty())
    }

    @Test
    fun testGroupingAndAveragesByDay() = runBlocking {
        val fakeMatchStatsDao = FakeMatchStatsDao()
        val repository = TournamentRepository(FakeTournamentDao(), FakeMatchDao(), FakeParticipantDao(), null, fakeMatchStatsDao)
        val useCase = GetCareerPeriodStatsUseCase(repository)

        val zoneId = ZoneId.systemDefault()
        val date1 = LocalDate.of(2027, 3, 15)
        val epochMillis1 = date1.atStartOfDay(zoneId).toInstant().toEpochMilli()

        val stats = MatchPlayerStatsEntity(
            matchId = 1L,
            playerId = USER_ID,
            threeDartAverage = 60.0,
            first9Average = 65.0,
            totalPointsScored = 501,
            totalDartsThrown = 21,
            count100Plus = 3,
            count140Plus = 1,
            count180 = 0,
            highFinish = 80,
            checkoutAttempts = 4,
            checkoutsHit = 1,
            setsWon = 1,
            setsLost = 2,
            legsWon = 1,
            legsLost = 2,
            bestLegDarts = 18
        )

        fakeMatchStatsDao.statsList.add(
            UserMatchStatsWithTimestamp(
                stats = stats,
                completedAt = epochMillis1 + 3600_000L,
                durationMillis = 600_000L,
                winnerId = USER_ID
            )
        )

        fakeMatchStatsDao.throwsList.add(
            UserThrowWithMatchTimestamp(
                dartThrow = MatchThrowEntity(
                    matchId = 1L,
                    playerId = USER_ID,
                    setNumber = 1,
                    legNumber = 1,
                    turnIndex = 6,
                    dartIndex = 3,
                    sector = "D20",
                    score = 40,
                    remainingBefore = 40,
                    remainingAfter = 0,
                    isBust = false,
                    isCheckout = true,
                    isCheckoutAttempt = true,
                    isLegStarter = true
                ),
                completedAt = epochMillis1 + 3600_000L
            )
        )

        val result = useCase(careerId = 1L, granularity = StatsPeriodGranularity.DAY)
        assertEquals(1, result.size)

        val col = result[0]
        assertEquals("2027-03-15", col.periodKey)
        assertEquals(1, col.matchesPlayed)
        assertEquals(1, col.matchesWon)
        assertEquals(100, col.matchWinPercentage)
        assertEquals(3, col.setsPlayed)
        assertEquals(1, col.setsWon)
        assertEquals(33, col.setWinPercentage)
        assertEquals(3, col.legsPlayed)
        assertEquals(1, col.legsWon)
        assertEquals(33, col.legWinPercentage)
        assertEquals(100, col.holdPercentage)
        assertEquals(null, col.breakPercentage)
        assertEquals(21, col.dartsThrown)
        assertEquals(25, col.checkoutPercentage)
        assertEquals(80, col.highestCheckout)
        assertEquals(18, col.bestLegDarts)
        assertEquals(1, col.topCheckoutDoubles.size)
        assertEquals("D20", col.topCheckoutDoubles[0].sector)
        assertEquals(1, col.topCheckoutDoubles[0].count)
    }
}
