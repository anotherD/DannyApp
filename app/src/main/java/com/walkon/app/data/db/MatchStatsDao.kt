package com.walkon.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMatchThrows(throws: List<MatchThrowEntity>)

    @Query("SELECT * FROM match_throws WHERE match_id = :matchId ORDER BY id ASC")
    suspend fun getThrowsForMatch(matchId: Long): List<MatchThrowEntity>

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
