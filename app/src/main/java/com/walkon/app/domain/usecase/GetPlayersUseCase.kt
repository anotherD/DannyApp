package com.walkon.app.domain.usecase

import com.walkon.app.data.db.Player
import com.walkon.app.data.db.PlayerRepository
import kotlinx.coroutines.flow.Flow

/**
 * UseCase zum Abrufen und Beobachten von Spielern aus dem PlayerRepository.
 */
class GetPlayersUseCase(private val playerRepository: PlayerRepository) {

    /**
     * Beobachtet die nach Fähigkeit (Skill) sortierte Spielerliste.
     */
    fun observePlayersSortedBySkill(): Flow<List<Player>> = playerRepository.playersSortedBySkill

    /**
     * Beobachtet die nach Name sortierte Spielerliste.
     */
    fun observePlayersSortedByName(): Flow<List<Player>> = playerRepository.playersSortedByName
}
