package com.walkon.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class UserMatchHistoryRecord(
    @Embedded val match: TournamentMatch,
    @ColumnInfo(name = "tournament_name") val tournamentName: String,
    @ColumnInfo(name = "tournament_type") val tournamentType: String,
    @ColumnInfo(name = "season_id") val seasonId: Long,
    @ColumnInfo(name = "season_number") val seasonNumber: Int
)

@Dao
interface TournamentMatchDao {

    @Query("SELECT * FROM tournament_matches WHERE tournament_id = :tournamentId ORDER BY `round` ASC, match_index ASC")
    fun getMatchesForTournament(tournamentId: Long): Flow<List<TournamentMatch>>

    @Query("SELECT tm.* FROM tournament_matches tm INNER JOIN tournaments t ON tm.tournament_id = t.id WHERE t.season_id = :seasonId")
    fun getMatchesFlowForSeason(seasonId: Long): Flow<List<TournamentMatch>>

    @Query("SELECT * FROM tournament_matches WHERE tournament_id = :tournamentId ORDER BY `round` ASC, match_index ASC")
    suspend fun getMatchesListForTournament(tournamentId: Long): List<TournamentMatch>

    @Query("SELECT tm.* FROM tournament_matches tm INNER JOIN tournaments t ON tm.tournament_id = t.id WHERE t.season_id = :seasonId ORDER BY tm.`round` ASC, tm.match_index ASC")
    suspend fun getMatchesListForSeason(seasonId: Long): List<TournamentMatch>

    @Query("SELECT * FROM tournament_matches WHERE id = :id")
    suspend fun getMatchById(id: Long): TournamentMatch?

    @Query("""
        SELECT tm.*, t.name as tournament_name, t.type as tournament_type, s.id as season_id, s.season_number as season_number
        FROM tournament_matches tm
        INNER JOIN tournaments t ON tm.tournament_id = t.id
        INNER JOIN seasons s ON t.season_id = s.id
        WHERE s.career_id = :careerId 
          AND tm.is_completed = 1 
          AND (tm.player_1_id = :userId OR tm.player_2_id = :userId)
        ORDER BY s.season_number DESC, t.`order` DESC, tm.completed_at DESC, tm.id DESC
    """)
    suspend fun getUserMatchHistoryRecords(careerId: Long, userId: Long = USER_ID): List<UserMatchHistoryRecord>

    @Query("""
        SELECT tm.* FROM tournament_matches tm
        INNER JOIN tournaments t ON tm.tournament_id = t.id
        INNER JOIN seasons s ON t.season_id = s.id
        WHERE s.career_id = :careerId
          AND tm.is_completed = 1
          AND ((tm.player_1_id = :player1Id AND tm.player_2_id = :player2Id)
               OR (tm.player_1_id = :player2Id AND tm.player_2_id = :player1Id))
    """)
    suspend fun getCompletedMatchesBetweenPlayers(careerId: Long, player1Id: Long, player2Id: Long): List<TournamentMatch>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMatch(match: TournamentMatch): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMatches(matches: List<TournamentMatch>)

    @Update
    suspend fun updateMatch(match: TournamentMatch)

    @Update
    suspend fun updateMatches(matches: List<TournamentMatch>)
}
