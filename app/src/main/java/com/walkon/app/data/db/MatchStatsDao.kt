package com.walkon.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class UserMatchStatsWithTimestamp(
    @Embedded val stats: MatchPlayerStatsEntity,
    @ColumnInfo(name = "completed_at") val completedAt: Long?,
    @ColumnInfo(name = "duration_millis") val durationMillis: Long,
    @ColumnInfo(name = "winner_id") val winnerId: Long? = null
)

data class UserThrowWithMatchTimestamp(
    @Embedded val dartThrow: MatchThrowEntity,
    @ColumnInfo(name = "completed_at") val completedAt: Long?
)

@Dao
interface MatchStatsDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMatchPlayerStats(stats: List<MatchPlayerStatsEntity>)

    @Query("SELECT * FROM match_player_stats WHERE match_id = :matchId")
    suspend fun getStatsForMatch(matchId: Long): List<MatchPlayerStatsEntity>

    @Query("SELECT * FROM match_player_stats WHERE player_id = :playerId ORDER BY created_at DESC")
    fun getStatsFlowForPlayer(playerId: Long): Flow<List<MatchPlayerStatsEntity>>

    @Query("""
        SELECT mps.* FROM match_player_stats mps
        INNER JOIN tournament_matches tm ON mps.match_id = tm.id
        INNER JOIN tournaments t ON tm.tournament_id = t.id
        WHERE mps.player_id = :playerId AND t.season_id = :seasonId AND tm.is_completed = 1
    """)
    suspend fun getStatsForPlayerInSeason(playerId: Long, seasonId: Long): List<MatchPlayerStatsEntity>

    @Query("""
        SELECT mps.*, tm.completed_at, tm.duration_millis, tm.winner_id
        FROM match_player_stats mps
        INNER JOIN tournament_matches tm ON mps.match_id = tm.id
        INNER JOIN tournaments t ON tm.tournament_id = t.id
        INNER JOIN seasons s ON t.season_id = s.id
        WHERE s.career_id = :careerId 
          AND tm.is_completed = 1 
          AND mps.player_id = :userId 
          AND tm.player_1_id != -998 
          AND tm.player_2_id != -998
    """)
    suspend fun getCompletedUserMatchStatsForCareer(
        careerId: Long,
        userId: Long = USER_ID
    ): List<UserMatchStatsWithTimestamp>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMatchThrows(throws: List<MatchThrowEntity>)

    @Query("SELECT * FROM match_throws WHERE match_id = :matchId ORDER BY id ASC")
    suspend fun getThrowsForMatch(matchId: Long): List<MatchThrowEntity>

    @Query("""
        SELECT mt.*, tm.completed_at
        FROM match_throws mt
        INNER JOIN tournament_matches tm ON mt.match_id = tm.id
        INNER JOIN tournaments t ON tm.tournament_id = t.id
        INNER JOIN seasons s ON t.season_id = s.id
        WHERE s.career_id = :careerId 
          AND tm.is_completed = 1 
          AND mt.player_id = :userId 
          AND tm.player_1_id != -998 
          AND tm.player_2_id != -998
        ORDER BY mt.match_id ASC, mt.set_number ASC, mt.leg_number ASC, mt.turn_index ASC, mt.dart_index ASC
    """)
    suspend fun getCompletedUserThrowsForCareer(
        careerId: Long,
        userId: Long = USER_ID
    ): List<UserThrowWithMatchTimestamp>

    @Query("DELETE FROM match_throws WHERE match_id = :matchId")
    suspend fun deleteThrowsForMatch(matchId: Long)

    @Query("""
        DELETE FROM match_throws
        WHERE match_id = :matchId
          AND (
              set_number > :setNumber
              OR (set_number = :setNumber AND leg_number > :legNumber)
              OR (set_number = :setNumber AND leg_number = :legNumber AND id >= :firstThrowIdToDelete)
          )
    """)
    suspend fun deleteThrowsFromId(
        matchId: Long,
        setNumber: Int,
        legNumber: Int,
        firstThrowIdToDelete: Long
    )
}
