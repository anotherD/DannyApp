package com.walkon.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TournamentParticipantDao {

    @Query("SELECT * FROM tournament_participants WHERE tournament_id = :tournamentId")
    suspend fun getParticipantsForTournament(tournamentId: Long): List<TournamentParticipant>

    @Query("SELECT * FROM tournament_participants WHERE tournament_id = :tournamentId AND seed_number IS NOT NULL")
    suspend fun getSeededParticipantsForTournament(tournamentId: Long): List<TournamentParticipant>

    @Query("SELECT * FROM tournament_participants WHERE tournament_id = :tournamentId AND player_id = :playerId LIMIT 1")
    suspend fun getParticipantForPlayerInTournament(tournamentId: Long, playerId: Long): TournamentParticipant?

    @Query("SELECT tp.* FROM tournament_participants tp INNER JOIN tournaments t ON tp.tournament_id = t.id WHERE t.season_id IN (:seasonIds)")
    suspend fun getParticipantsForSeasons(seasonIds: List<Long>): List<TournamentParticipant>

    @Query("SELECT tp.* FROM tournament_participants tp INNER JOIN tournaments t ON tp.tournament_id = t.id WHERE t.season_id IN (:seasonIds)")
    fun getParticipantsFlowForSeasons(seasonIds: List<Long>): Flow<List<TournamentParticipant>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertParticipants(participants: List<TournamentParticipant>)

    @Update
    suspend fun updateParticipant(participant: TournamentParticipant)

    @Transaction
    suspend fun upsertPlayerPlacement(
        tournamentId: Long,
        playerId: Long,
        reachedRound: String,
        prizeMoney: Double
    ) {
        val existing = getParticipantForPlayerInTournament(tournamentId, playerId)
        if (existing != null) {
            updateParticipant(existing.copy(reachedRound = reachedRound, prizeMoney = prizeMoney))
        } else {
            insertParticipants(
                listOf(
                    TournamentParticipant(
                        tournamentId = tournamentId,
                        playerId = playerId,
                        qualificationType = "HISTORICAL",
                        reachedRound = reachedRound,
                        prizeMoney = prizeMoney
                    )
                )
            )
        }
    }
}
