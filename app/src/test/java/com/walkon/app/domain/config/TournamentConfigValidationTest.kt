package com.walkon.app.domain.config

import com.walkon.app.data.db.Tournament
import com.walkon.app.data.db.TournamentDao
import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.data.db.TournamentMatchDao
import com.walkon.app.data.db.TournamentParticipant
import com.walkon.app.data.db.TournamentParticipantDao
import com.walkon.app.data.db.TournamentRepository
import com.walkon.app.data.db.MatchStatsDao
import com.walkon.app.data.db.MatchPlayerStatsEntity
import com.walkon.app.data.db.MatchThrowEntity
import com.walkon.app.domain.enums.TournamentEvent
import com.walkon.app.domain.usecase.BracketGenerator
import com.walkon.app.domain.usecase.GenerateSeasonCalendarUseCase
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FileInputStream

class TournamentConfigValidationTest {

    @Before
    fun setUp() {
        TournamentConfigLoader.clearCache()
    }

    private fun loadValidJsonString(): String {
        val file = File("src/main/assets/season_calendar_2027.json").let {
            if (it.exists()) it else File("app/src/main/assets/season_calendar_2027.json")
        }
        return file.readText()
    }

    @Test
    fun validateSeasonCalendar2027Json() {
        val file = File("src/main/assets/season_calendar_2027.json").let {
            if (it.exists()) it else File("app/src/main/assets/season_calendar_2027.json")
        }
        assertTrue("season_calendar_2027.json muss existieren", file.exists())

        val config = FileInputStream(file).use { inputStream ->
            TournamentConfigLoader.loadFromStream(inputStream)
        }

        assertNotNull(config)
        assertTrue("Kalendereinträge dürfen nicht leer sein", config.calendar.isNotEmpty())

        val dummyDao = object : TournamentDao {
            override fun getTournamentsForSeason(seasonId: Long): Flow<List<Tournament>> = throw NotImplementedError()
            override suspend fun getTournamentsListForSeason(seasonId: Long): List<Tournament> = emptyList()
            override suspend fun getTournamentsListForSeasons(seasonIds: List<Long>): List<Tournament> = emptyList()
            override suspend fun getTournamentById(id: Long): Tournament? = null
            override suspend fun insertTournament(tournament: Tournament): Long = 1L
            override suspend fun insertTournaments(tournaments: List<Tournament>) {}
            override suspend fun updateTournament(tournament: Tournament) {}
            override suspend fun deleteTournament(tournament: Tournament) {}
            override suspend fun deleteTournamentById(id: Long) {}
            override suspend fun deleteTournamentsForSeason(seasonId: Long) {}
        }

        val dummyMatchDao = object : TournamentMatchDao {
            override fun getMatchesForTournament(tournamentId: Long): Flow<List<TournamentMatch>> = kotlinx.coroutines.flow.flowOf(emptyList())
            override fun getMatchesFlowForSeason(seasonId: Long): Flow<List<TournamentMatch>> = kotlinx.coroutines.flow.flowOf(emptyList())
            override suspend fun getMatchesListForTournament(tournamentId: Long): List<TournamentMatch> = emptyList()
            override suspend fun getMatchesListForSeason(seasonId: Long): List<TournamentMatch> = emptyList()
            override suspend fun getMatchById(id: Long): TournamentMatch? = null
            override suspend fun insertMatch(match: TournamentMatch): Long = 0L
            override suspend fun insertMatches(matches: List<TournamentMatch>) {}
            override suspend fun updateMatch(match: TournamentMatch) {}
            override suspend fun updateMatches(matches: List<TournamentMatch>) {}
            override suspend fun getUserMatchHistoryRecords(careerId: Long, userId: Long): List<com.walkon.app.data.db.UserMatchHistoryRecord> = emptyList()
            override suspend fun getCompletedMatchesBetweenPlayers(careerId: Long, player1Id: Long, player2Id: Long): List<TournamentMatch> = emptyList()
        }
        val dummyParticipantDao = object : TournamentParticipantDao {
            override suspend fun getParticipantsForTournament(tournamentId: Long): List<TournamentParticipant> = emptyList()
            override suspend fun getSeededParticipantsForTournament(tournamentId: Long): List<TournamentParticipant> = emptyList()
            override suspend fun getParticipantForPlayerInTournament(tournamentId: Long, playerId: Long): TournamentParticipant? = null
            override suspend fun getParticipantsForSeasons(seasonIds: List<Long>): List<TournamentParticipant> = emptyList()
            override fun getParticipantsFlowForSeasons(seasonIds: List<Long>): Flow<List<TournamentParticipant>> = kotlinx.coroutines.flow.flowOf(emptyList())
            override suspend fun insertParticipants(participants: List<TournamentParticipant>) {}
            override suspend fun updateParticipant(participant: TournamentParticipant) {}
        }

        val dummyMatchStatsDao = object : MatchStatsDao {
            override suspend fun insertMatchPlayerStats(stats: List<MatchPlayerStatsEntity>) {}
            override suspend fun getStatsForMatch(matchId: Long): List<MatchPlayerStatsEntity> = emptyList()
            override fun getStatsFlowForPlayer(playerId: Long): Flow<List<MatchPlayerStatsEntity>> = kotlinx.coroutines.flow.flowOf(emptyList())
            override suspend fun getStatsForPlayerInSeason(playerId: Long, seasonId: Long): List<MatchPlayerStatsEntity> = emptyList()
            override suspend fun getCompletedUserMatchStatsForCareer(careerId: Long, userId: Long): List<com.walkon.app.data.db.UserMatchStatsWithTimestamp> = emptyList()
            override suspend fun insertMatchThrows(throws: List<MatchThrowEntity>) {}
            override suspend fun getThrowsForMatch(matchId: Long): List<MatchThrowEntity> = emptyList()
            override suspend fun getCompletedUserThrowsForCareer(careerId: Long, userId: Long): List<com.walkon.app.data.db.UserThrowWithMatchTimestamp> = emptyList()
            override suspend fun deleteThrowsForMatch(matchId: Long) {}
            override suspend fun deleteThrowsFromId(matchId: Long, setNumber: Int, legNumber: Int, firstThrowIdToDelete: Long) {}
        }

        val tournamentRepository = TournamentRepository(dummyDao, dummyMatchDao, dummyParticipantDao, null, dummyMatchStatsDao)
        val calendarUseCase = GenerateSeasonCalendarUseCase(tournamentRepository)
        val tournaments = calendarUseCase.createSeasonCalendar(1L)
        assertTrue("Generierte Turniere dürfen nicht leer sein", tournaments.isNotEmpty())
        for (tournament in tournaments) {
            assertTrue("order muss > 0 sein", tournament.order > 0)
            assertTrue("name darf nicht leer sein", tournament.name.isNotBlank())
            assertTrue("type darf nicht leer sein", tournament.type.isNotBlank())
            assertTrue("hostCountry darf nicht leer sein", tournament.hostCountry.isNotBlank())
            assertTrue("hostCity darf nicht leer sein", tournament.hostCity.isNotBlank())
        }

        val dummyPlayerIds = (1L..256L).toList()
        val oomIds = dummyPlayerIds.take(128)
        val ptIds = dummyPlayerIds.drop(128).take(32)
        val qualIds = dummyPlayerIds.drop(160)

        for (event in TournamentEvent.entries) {
            val roundSequence = event.getRoundSequence()
            assertNotNull("RoundSequence darf nicht null sein für $event", roundSequence)
            assertTrue("RoundSequence darf nicht leer sein für $event", roundSequence.isNotEmpty())

            val prizeFund = event.effectiveTotalPrizeFund
            assertTrue("PrizeFund muss >= 0 sein für $event", prizeFund >= 0.0)

            for (round in roundSequence) {
                val distance = event.getMatchDistance(round)
                assertNotNull("MatchDistance für $round in $event darf nicht null sein", distance)
            }

            val boardCount = when (event) {
                TournamentEvent.QUALIFIER_ET -> 10
                TournamentEvent.QUALIFIER_GRAND_SLAM, TournamentEvent.QUALIFIER_WORLD_MASTERS -> 8
                TournamentEvent.QUALIFIER_WM -> 2
                else -> 1
            }
            val pairings = BracketGenerator.generateInitialMatches(
                event = event,
                oomSortedIds = if (event.isQualifier) oomIds.take(8 * boardCount) else oomIds,
                proTourSortedIds = ptIds,
                qualifierIds = qualIds,
                dynamicBoardCount = boardCount
            )
            assertNotNull("Pairings dürfen nicht null sein für $event", pairings)

            val playerIdsInMatches = mutableListOf<Long>()
            for (pairing in pairings) {
                if (pairing.player1Id > 0L) {
                    playerIdsInMatches.add(pairing.player1Id)
                }
                if (pairing.player2Id > 0L) {
                    playerIdsInMatches.add(pairing.player2Id)
                }
                if (pairing.player1Id > 0L && pairing.player2Id > 0L) {
                    assertTrue("Player1 und Player2 dürfen nicht identisch sein", pairing.player1Id != pairing.player2Id)
                }
            }
            val uniquePlayers = playerIdsInMatches.toSet()
            assertEquals(
                "Kein Spieler darf in den Erstrunden-Matches von $event doppelt gepaart werden",
                playerIdsInMatches.size,
                uniquePlayers.size
            )
        }
    }

    @Test
    fun wrongPrizeFundThrowsIllegalStateException() {
        val root = JSONObject(loadValidJsonString())
        root.getJSONObject("events").getJSONObject("PLAYERS_CHAMPIONSHIP").put("totalPrizeFund", 999999.0)
        assertThrows(IllegalStateException::class.java) {
            TournamentConfigLoader.parse(root.toString())
        }
    }

    @Test
    fun missingRoundDistanceThrowsIllegalStateException() {
        val root = JSONObject(loadValidJsonString())
        root.getJSONObject("events").getJSONObject("PLAYERS_CHAMPIONSHIP").getJSONObject("distances").remove("F")
        assertThrows(IllegalStateException::class.java) {
            TournamentConfigLoader.parse(root.toString())
        }
    }

    @Test
    fun invalidHostCountryThrowsIllegalStateException() {
        val root = JSONObject(loadValidJsonString())
        root.getJSONArray("calendar").getJSONObject(0).put("hostCountry", "SUI")
        assertThrows(IllegalStateException::class.java) {
            TournamentConfigLoader.parse(root.toString())
        }
    }



    @Test
    fun invalidJsonThrowsIllegalStateException() {
        val invalidJson = """
            {
              "seasonYear": 2027,
              "source": "Invalid Config",
              "events": {
                "PLAYERS_CHAMPIONSHIP": {
                  "totalPrizeFund": 150000.0,
                  "format": "LEGS",
                  "twoClearLegsRule": false,
                  "prizes": {
                    "WINNER": 15000.0,
                    "F": 10000.0,
                    "SF": 6500.0,
                    "QF": 4000.0,
                    "L16": 3000.0,
                    "L32": 2000.0,
                    "L64": 1250.0,
                    "L128": 0.0
                  },
                  "distances": {
                    "L128": {
                      "ORIGINAL": 10,
                      "SHORTENED": 9,
                      "COMPACT": 5,
                      "RAPID": 3
                    },
                    "L64": {
                      "ORIGINAL": 11,
                      "SHORTENED": 9,
                      "COMPACT": 5,
                      "RAPID": 3
                    },
                    "L32": {
                      "ORIGINAL": 11,
                      "SHORTENED": 9,
                      "COMPACT": 5,
                      "RAPID": 3
                    },
                    "L16": {
                      "ORIGINAL": 11,
                      "SHORTENED": 9,
                      "COMPACT": 5,
                      "RAPID": 3
                    },
                    "QF": {
                      "ORIGINAL": 11,
                      "SHORTENED": 9,
                      "COMPACT": 5,
                      "RAPID": 3
                    },
                    "SF": {
                      "ORIGINAL": 13,
                      "SHORTENED": 9,
                      "COMPACT": 7,
                      "RAPID": 3
                    },
                    "F": {
                      "ORIGINAL": 15,
                      "SHORTENED": 11,
                      "COMPACT": 7,
                      "RAPID": 3
                    }
                  }
                }
              },
              "calendar": []
            }
        """.trimIndent()

        assertThrows(IllegalStateException::class.java) {
            TournamentConfigLoader.parse(invalidJson)
        }
    }

    @Test
    fun calendarEntryWithOrderThrowsIllegalArgumentException() {
        val root = JSONObject(loadValidJsonString())
        val calendarArray = root.getJSONArray("calendar")
        val firstEntry = calendarArray.getJSONObject(0)
        firstEntry.put("order", 1)
        assertThrows(IllegalArgumentException::class.java) {
            TournamentConfigLoader.parse(root.toString())
        }
    }

    @Test
    fun emptyCalendarThrowsIllegalArgumentException() {
        val root = JSONObject(loadValidJsonString())
        val calendarArray = root.getJSONArray("calendar")
        while (calendarArray.length() > 0) {
            calendarArray.remove(0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TournamentConfigLoader.parse(root.toString())
        }
    }

    @Test
    fun verifyNoOrderFieldInCalendarJson() {
        val file = File("src/main/assets/season_calendar_2027.json").let {
            if (it.exists()) it else File("app/src/main/assets/season_calendar_2027.json")
        }
        val root = JSONObject(file.readText())
        val calendarArray = root.getJSONArray("calendar")
        for (i in 0 until calendarArray.length()) {
            val entry = calendarArray.getJSONObject(i)
            assertTrue("Kalendereintrag darf kein 'order'-Feld enthalten", !entry.has("order"))
        }
    }

    @Test
    fun parseDateRangeValidFormats() {
        val single = TournamentConfigLoader.parseDateRange("27.01.2027", 2027)
        assertEquals(java.time.LocalDate.of(2027, 1, 27), single.startDate)
        assertEquals(java.time.LocalDate.of(2027, 1, 27), single.endDate)
        assertEquals(java.time.MonthDay.of(1, 27), single.startMonthDay)
        assertEquals(java.time.MonthDay.of(1, 27), single.endMonthDay)
        assertTrue(!single.endsInNextCalendarYear)

        val sameMonth = TournamentConfigLoader.parseDateRange("28.01.2027-31.01.2027", 2027)
        assertEquals(java.time.LocalDate.of(2027, 1, 28), sameMonth.startDate)
        assertEquals(java.time.LocalDate.of(2027, 1, 31), sameMonth.endDate)
        assertEquals(java.time.MonthDay.of(1, 28), sameMonth.startMonthDay)
        assertEquals(java.time.MonthDay.of(1, 31), sameMonth.endMonthDay)
        assertTrue(!sameMonth.endsInNextCalendarYear)

        val crossMonth = TournamentConfigLoader.parseDateRange("27.09.2027-03.10.2027", 2027)
        assertEquals(java.time.LocalDate.of(2027, 9, 27), crossMonth.startDate)
        assertEquals(java.time.LocalDate.of(2027, 10, 3), crossMonth.endDate)
        assertEquals(java.time.MonthDay.of(9, 27), crossMonth.startMonthDay)
        assertEquals(java.time.MonthDay.of(10, 3), crossMonth.endMonthDay)
        assertTrue(!crossMonth.endsInNextCalendarYear)

        val crossYear = TournamentConfigLoader.parseDateRange("11.12.2027-03.01.2028", 2027)
        assertEquals(java.time.LocalDate.of(2027, 12, 11), crossYear.startDate)
        assertEquals(java.time.LocalDate.of(2028, 1, 3), crossYear.endDate)
        assertEquals(java.time.MonthDay.of(12, 11), crossYear.startMonthDay)
        assertEquals(java.time.MonthDay.of(1, 3), crossYear.endMonthDay)
        assertTrue(crossYear.endsInNextCalendarYear)
    }

    @Test
    fun parseDateRangeOldFormatThrowsIllegalStateException() {
        assertThrows(IllegalStateException::class.java) {
            TournamentConfigLoader.parseDateRange("28.–31.01.2027", 2027)
        }
    }

    @Test
    fun parseDateRangeInvalidFormatThrowsIllegalStateException() {
        assertThrows(IllegalStateException::class.java) {
            TournamentConfigLoader.parseDateRange("invalid-date", 2027)
        }
    }

    @Test
    fun parseDateRangeYearMismatchThrowsIllegalStateException() {
        assertThrows(IllegalStateException::class.java) {
            TournamentConfigLoader.parseDateRange("27.01.2026", 2027)
        }
    }

    @Test
    fun duplicateSlotKeyThrowsIllegalStateException() {
        val root = JSONObject(loadValidJsonString())
        val calendarArray = root.getJSONArray("calendar")
        calendarArray.getJSONObject(1).put("slotKey", calendarArray.getJSONObject(0).getString("slotKey"))
        assertThrows(IllegalStateException::class.java) {
            TournamentConfigLoader.parse(root.toString())
        }
    }

    @Test
    fun blankSlotKeyThrowsIllegalStateException() {
        val root = JSONObject(loadValidJsonString())
        val calendarArray = root.getJSONArray("calendar")
        calendarArray.getJSONObject(0).put("slotKey", "   ")
        assertThrows(IllegalStateException::class.java) {
            TournamentConfigLoader.parse(root.toString())
        }
    }

    @Test
    fun missingEtQualifierSlotKeyThrowsIllegalStateException() {
        val root = JSONObject(loadValidJsonString())
        val calendarArray = root.getJSONArray("calendar")
        for (i in 0 until calendarArray.length()) {
            val entry = calendarArray.getJSONObject(i)
            if (entry.getString("slotKey") == "QUAL_ET_1") {
                entry.put("slotKey", "QUAL_ET_999")
                break
            }
        }
        assertThrows(IllegalStateException::class.java) {
            TournamentConfigLoader.parse(root.toString())
        }
    }
}
