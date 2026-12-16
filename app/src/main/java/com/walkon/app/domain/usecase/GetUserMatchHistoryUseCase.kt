package com.walkon.app.domain.usecase

import com.walkon.app.data.db.CareerRepository
import com.walkon.app.data.db.Player
import com.walkon.app.data.db.PlayerRepository
import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.data.db.TournamentRepository
import com.walkon.app.data.db.USER_ID
import com.walkon.app.domain.enums.TournamentEvent

/**
 * Domain-Modell für einen abgeschlossenen User-Match-Eintrag in der Karriere-Historie.
 */
data class UserMatchHistoryItem(
    val match: TournamentMatch,
    val tournamentName: String,
    val event: TournamentEvent,
    val seasonNumber: Int,
    val opponentPlayer: Player?,
    val userName: String,
    val userCountryCode: String,
    val userAvatarPath: String?
)

/**
 * UseCase zum Laden aller abgeschlossenen User-Matches einer Karriere (chronologisch absteigend, saisonübergreifend).
 */
class GetUserMatchHistoryUseCase(
    private val tournamentRepository: TournamentRepository,
    private val playerRepository: PlayerRepository,
    private val careerRepository: CareerRepository
) {

    /**
     * Lädt alle abgeschlossenen User-Matches für die angegebene Karriere.
     *
     * @param careerId Die Karriere-ID.
     * @return Liste von [UserMatchHistoryItem] sortiert nach Saison-Nr. DESC, Turnier-Order DESC, completed_at DESC, match.id DESC.
     * @throws IllegalArgumentException wenn [careerId] <= 0.
     * @throws IllegalStateException wenn Karriere oder ein CPU-Gegner nicht gefunden wird.
     */
    suspend operator fun invoke(careerId: Long): List<UserMatchHistoryItem> {
        require(careerId > 0L) { "Ungültige Karriere-ID: $careerId" }

        val records = tournamentRepository.getUserMatchHistoryRecords(careerId)
        val playerMap = playerRepository.getAllPlayersList().associateBy { it.id }
        val careerWithProfile = careerRepository.getCareerById(careerId)

        return records.map { record ->
            val opponentId = if (record.match.player1Id == USER_ID) record.match.player2Id else record.match.player1Id
            val opponentPlayer = if (opponentId > 0L) {
                requireNotNull(playerMap[opponentId]) { "CPU-Gegner mit ID $opponentId nicht gefunden" }
            } else {
                null
            }

            UserMatchHistoryItem(
                match = record.match,
                tournamentName = record.tournamentName,
                event = TournamentEvent.valueOf(record.tournamentType),
                seasonNumber = record.seasonNumber,
                opponentPlayer = opponentPlayer,
                userName = careerWithProfile.playerName,
                userCountryCode = careerWithProfile.countryCode,
                userAvatarPath = careerWithProfile.avatarPath
            )
        }
    }
}
