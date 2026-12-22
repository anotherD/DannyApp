package com.walkon.app.data.db

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * Repository zur Verwaltung aller Turnier-Daten (Turniere, Matches, Platzierungen, Teilnehmer).
 */
class TournamentRepository(
    private val tournamentDao: TournamentDao,
    private val tournamentMatchDao: TournamentMatchDao,
    private val tournamentParticipantDao: TournamentParticipantDao,
    private val database: AppDatabase? = null,
    private val matchStatsDao: MatchStatsDao,
) {

    /**
     * Führt einen Code-Block innerhalb einer Datenbanktransaktion aus.
     */
    suspend fun <T> runInTransaction(block: suspend () -> T): T {
        return if (database != null) {
            database.withTransaction { block() }
        } else {
            block()
        }
    }

    // --- Tournaments ---

    /**
     * Liefert einen [Flow] aller Turniere einer bestimmten Saison.
     */
    fun getTournamentsForSeason(seasonId: Long): Flow<List<Tournament>> {
        return tournamentDao.getTournamentsForSeason(seasonId)
    }

    /**
     * Ruft die Liste aller Turniere einer bestimmten Saison einmalig ab.
     */
    suspend fun getTournamentsListForSeason(seasonId: Long): List<Tournament> {
        return tournamentDao.getTournamentsListForSeason(seasonId)
    }

    /**
     * Ruft die Liste aller Turniere für die angegebenen Saison-IDs ab.
     */
    suspend fun getTournamentsListForSeasons(seasonIds: List<Long>): List<Tournament> {
        if (seasonIds.isEmpty()) return emptyList()
        return tournamentDao.getTournamentsListForSeasons(seasonIds)
    }

    /**
     * Ruft ein Turnier anhand seiner [id] ab.
     *
     * @throws IllegalArgumentException wenn [id] <= 0.
     * @throws IllegalStateException wenn das Turnier nicht gefunden wird.
     */
    suspend fun getTournamentById(id: Long): Tournament {
        require(id > 0L) { "Ungültige Turnier-ID: $id" }
        return requireNotNull(tournamentDao.getTournamentById(id)) { "Turnier mit ID $id nicht gefunden" }
    }

    /**
     * Fügt eine Liste von Turnieren in die Datenbank ein.
     */
    suspend fun insertTournaments(tournaments: List<Tournament>) {
        tournamentDao.insertTournaments(tournaments)
    }

    /**
     * Aktualisiert die Daten eines bestehenden Turniers.
     */
    suspend fun updateTournament(tournament: Tournament) {
        tournamentDao.updateTournament(tournament)
    }

    // --- Matches ---

    /**
     * Liefert einen [Flow] aller Matches eines bestimmten Turniers.
     */
    fun getMatchesForTournament(tournamentId: Long): Flow<List<TournamentMatch>> {
        return tournamentMatchDao.getMatchesForTournament(tournamentId)
    }

    /**
     * Liefert einen [Flow] aller Matches über alle Turniere einer Saison.
     */
    fun getMatchesFlowForSeason(seasonId: Long): Flow<List<TournamentMatch>> {
        return tournamentMatchDao.getMatchesFlowForSeason(seasonId)
    }

    /**
     * Ruft die Liste aller Matches eines bestimmten Turniers einmalig ab.
     */
    suspend fun getMatchesListForTournament(tournamentId: Long): List<TournamentMatch> {
        return tournamentMatchDao.getMatchesListForTournament(tournamentId)
    }

    /**
     * Ruft die Liste aller Matches einer bestimmten Saison einmalig ab.
     */
    suspend fun getMatchesListForSeason(seasonId: Long): List<TournamentMatch> {
        return tournamentMatchDao.getMatchesListForSeason(seasonId)
    }

    /**
     * Ruft ein Match anhand seiner [id] ab.
     *
     * @throws IllegalArgumentException wenn [id] <= 0.
     * @throws IllegalStateException wenn das Match nicht gefunden wird.
     */
    suspend fun getMatchById(id: Long): TournamentMatch {
        require(id > 0L) { "Ungültige Match-ID: $id" }
        return requireNotNull(tournamentMatchDao.getMatchById(id)) { "Match mit ID $id nicht gefunden" }
    }

    /**
     * Fügt eine Liste von Matches in die Datenbank ein.
     */
    suspend fun insertMatches(matches: List<TournamentMatch>) {
        tournamentMatchDao.insertMatches(matches)
    }

    /**
     * Aktualisiert die Daten eines bestehenden Matches.
     */
    suspend fun updateMatch(match: TournamentMatch) {
        tournamentMatchDao.updateMatch(match)
    }

    /**
     * Aktualisiert eine Liste bestehender Matches in der Datenbank.
     */
    suspend fun updateMatches(matches: List<TournamentMatch>) {
        if (matches.isEmpty()) return
        tournamentMatchDao.updateMatches(matches)
    }

    /**
     * Ruft alle abgeschlossenen User-Match-History-Datensätze einer Karriere ab.
     *
     * @throws IllegalArgumentException wenn [careerId] <= 0.
     */
    suspend fun getUserMatchHistoryRecords(careerId: Long): List<UserMatchHistoryRecord> {
        require(careerId > 0L) { "Ungültige Karriere-ID: $careerId" }
        return tournamentMatchDao.getUserMatchHistoryRecords(careerId)
    }

    /**
     * Ruft alle abgeschlossenen Matches zwischen zwei Spielern innerhalb einer Karriere ab.
     *
     * @throws IllegalArgumentException wenn [careerId] <= 0.
     */
    suspend fun getCompletedMatchesBetweenPlayers(careerId: Long, player1Id: Long, player2Id: Long): List<TournamentMatch> {
        require(careerId > 0L) { "Ungültige Karriere-ID: $careerId" }
        return tournamentMatchDao.getCompletedMatchesBetweenPlayers(careerId, player1Id, player2Id)
    }

    // --- Placements ---

    /**
     * Ruft die Liste aller Platzierungen eines bestimmten Turniers ab.
     */
    suspend fun getPlacementsListForTournament(tournamentId: Long): List<TournamentParticipant> {
        return tournamentParticipantDao.getParticipantsForTournament(tournamentId)
    }

    /**
     * Ruft die Liste aller Platzierungen für die angegebenen Saison-IDs ab.
     */
    suspend fun getPlacementsForSeasons(seasonIds: List<Long>): List<TournamentParticipant> {
        if (seasonIds.isEmpty()) return emptyList()
        return tournamentParticipantDao.getParticipantsForSeasons(seasonIds)
    }

    /**
     * Liefert einen [Flow] aller Platzierungen für die angegebenen Saison-IDs.
     */
    fun getPlacementsFlowForSeasons(seasonIds: List<Long>): Flow<List<TournamentParticipant>> {
        if (seasonIds.isEmpty()) return flowOf(emptyList())
        return tournamentParticipantDao.getParticipantsFlowForSeasons(seasonIds)
    }

    /**
     * Fügt eine Liste von Platzierungen in die Datenbank ein.
     */
    suspend fun insertPlacements(placements: List<TournamentParticipant>) {
        tournamentParticipantDao.insertParticipants(placements)
    }

    /**
     * Erstellt oder aktualisiert eine Spielerplatzierung für ein Turnier.
     */
    suspend fun upsertPlayerPlacement(
        tournamentId: Long,
        playerId: Long,
        reachedRound: String,
        prizeMoney: Double,
    ) {
        tournamentParticipantDao.upsertPlayerPlacement(tournamentId, playerId, reachedRound, prizeMoney)
    }

    // --- Participants ---

    /**
     * Fügt eine Liste von Turnierteilnehmern in die Datenbank ein.
     */
    suspend fun insertParticipants(participants: List<TournamentParticipant>) {
        tournamentParticipantDao.insertParticipants(participants)
    }

    /**
     * Ruft alle Teilnehmer eines bestimmten Turniers ab.
     */
    suspend fun getParticipantsForTournament(tournamentId: Long): List<TournamentParticipant> {
        return tournamentParticipantDao.getParticipantsForTournament(tournamentId)
    }

    /**
     * Ruft alle gesetzten Teilnehmer eines bestimmten Turniers ab.
     */
    suspend fun getSeededParticipantsForTournament(tournamentId: Long): List<TournamentParticipant> {
        return tournamentParticipantDao.getSeededParticipantsForTournament(tournamentId)
    }

    // --- Match Stats & Throws ---

    /**
     * Speichert oder aktualisiert aggregierte Spielerstatistiken für ein Match.
     */
    suspend fun saveMatchPlayerStats(stats: List<MatchPlayerStatsEntity>) {
        if (stats.isEmpty()) return
        matchStatsDao.insertMatchPlayerStats(stats)
    }

    /**
     * Ruft alle gespeicherten Spielerstatistiken für ein bestimmtes Match ab.
     *
     * @throws IllegalArgumentException wenn [matchId] <= 0.
     */
    suspend fun getStatsForMatch(matchId: Long): List<MatchPlayerStatsEntity> {
        require(matchId > 0L) { "Ungültige Match-ID: $matchId" }
        return matchStatsDao.getStatsForMatch(matchId)
    }

    /**
     * Liefert einen [Flow] aller Match-Statistiken eines Spielers, absteigend nach Erstellzeitpunkt sortiert.
     */
    fun getStatsFlowForPlayer(playerId: Long): Flow<List<MatchPlayerStatsEntity>> {
        return matchStatsDao.getStatsFlowForPlayer(playerId)
    }

    /**
     * Ruft alle gespeicherten Spielerstatistiken für einen Spieler in einer bestimmten Saison ab.
     *
     * @throws IllegalArgumentException wenn [seasonId] <= 0.
     */
    suspend fun getStatsForPlayerInSeason(playerId: Long, seasonId: Long): List<MatchPlayerStatsEntity> {
        require(seasonId > 0L) { "Ungültige Saison-ID: $seasonId" }
        return matchStatsDao.getStatsForPlayerInSeason(playerId, seasonId)
    }

    /**
     * Ruft alle abgeschlossenen Match-Statistiken des Spielers für eine gesamte Karriere ab (inkl. Timestamp & Match-Dauer).
     *
     * @throws IllegalArgumentException wenn [careerId] <= 0.
     */
    suspend fun getCompletedUserMatchStatsForCareer(
        careerId: Long,
        userId: Long = USER_ID
    ): List<UserMatchStatsWithTimestamp> {
        require(careerId > 0L) { "Ungültige Karriere-ID: $careerId" }
        return matchStatsDao.getCompletedUserMatchStatsForCareer(careerId, userId)
    }

    /**
     * Speichert eine Liste einzelner Dartwürfe für ein Match.
     */
    suspend fun appendMatchThrows(throws: List<MatchThrowEntity>) {
        if (throws.isEmpty()) return
        matchStatsDao.insertMatchThrows(throws)
    }

    /**
     * Ruft alle gespeicherten Dartwürfe eines Matches in chronologischer Reihenfolge ab.
     *
     * @throws IllegalArgumentException wenn [matchId] <= 0.
     */
    suspend fun getThrowsForMatch(matchId: Long): List<MatchThrowEntity> {
        require(matchId > 0L) { "Ungültige Match-ID: $matchId" }
        return matchStatsDao.getThrowsForMatch(matchId)
    }

    /**
     * Ruft alle geworfenen Darts des Spielers aus abgeschlossenen Matches einer Karriere ab (inkl. Match-Timestamp).
     *
     * @throws IllegalArgumentException wenn [careerId] <= 0.
     */
    suspend fun getCompletedUserThrowsForCareer(
        careerId: Long,
        userId: Long = USER_ID
    ): List<UserThrowWithMatchTimestamp> {
        require(careerId > 0L) { "Ungültige Karriere-ID: $careerId" }
        return matchStatsDao.getCompletedUserThrowsForCareer(careerId, userId)
    }

    /**
     * Löscht alle gespeicherten Dartwürfe eines bestimmten Matches.
     *
     * @throws IllegalArgumentException wenn [matchId] <= 0.
     */
    suspend fun clearThrowsForMatch(matchId: Long) {
        require(matchId > 0L) { "Ungültige Match-ID: $matchId" }
        matchStatsDao.deleteThrowsForMatch(matchId)
    }

    /**
     * Löscht alle Würfe eines Matches ab einschließlich einer bestimmten Throw-ID im aktuellen Satz und Leg.
     *
     * @throws IllegalArgumentException wenn [matchId] <= 0 oder [firstThrowIdToDelete] <= 0.
     */
    suspend fun deleteThrowsFromId(
        matchId: Long,
        setNumber: Int,
        legNumber: Int,
        firstThrowIdToDelete: Long
    ) {
        require(matchId > 0L) { "Ungültige Match-ID: $matchId" }
        require(firstThrowIdToDelete > 0L) { "Ungültige Throw-ID: $firstThrowIdToDelete" }
        matchStatsDao.deleteThrowsFromId(matchId, setNumber, legNumber, firstThrowIdToDelete)
    }
}
