package com.walkon.app.ui.tournament

import android.content.Context
import com.walkon.app.AppContainer
import com.walkon.app.data.db.TournamentMatch
import com.walkon.app.ui.UIHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class TournamentSimulationController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val appContainer: AppContainer
) {
    private var activeActionJob: Job? = null

    private val _simulationOverlayState = MutableStateFlow<SimulationOverlayState?>(null)
    val simulationOverlayState: StateFlow<SimulationOverlayState?> = _simulationOverlayState.asStateFlow()

    private suspend fun createTickerCallback(careerId: Long): suspend (TournamentMatch, Int) -> Unit {
        require(careerId > 0L) { "Ungültige Karriere-ID: $careerId" }
        val allPlayers = appContainer.playerRepository.getAllPlayersList().associateBy { it.id }
        val careerWithProfile = appContainer.careerRepository.getCareerById(careerId)
        return { match, totalCount ->
            val ticker = UIHelper.formatMatchTicker(match, allPlayers, careerWithProfile)
            _simulationOverlayState.value = SimulationOverlayState(isDebugFastSim = false, latestMatchTicker = ticker)
            val minDelayMs = appContainer.settingsManager.tickerMinDelayMs.coerceAtLeast(0L)
            val maxDelayMs = appContainer.settingsManager.tickerMaxDelayMs.coerceAtLeast(minDelayMs)
            val totalDurationMs = appContainer.settingsManager.tickerTotalDurationMs.coerceAtLeast(0L)
            val stepDelayMs = (totalDurationMs / totalCount.coerceAtLeast(1)).coerceIn(minDelayMs, maxDelayMs)
            if (stepDelayMs > 0L) {
                delay(stepDelayMs)
            }
        }
    }

    fun startTournament(careerId: Long, tournamentId: Long) {
        if (activeActionJob?.isActive == true) return
        activeActionJob = scope.launch {
            _simulationOverlayState.value = SimulationOverlayState(isDebugFastSim = false)
            try {
                val tickerCallback = createTickerCallback(careerId)
                appContainer.tournamentProgressionUseCase.startTournament(tournamentId, tickerCallback)
            } catch (e: Exception) {
                appContainer.reportError("Turnier starten", e)
            } finally {
                _simulationOverlayState.value = null
            }
        }
    }

    fun simulateCpuMatches(careerId: Long, tournamentId: Long, applyAutoProgressAfter: Boolean = true) {
        if (activeActionJob?.isActive == true) return
        activeActionJob = scope.launch {
            _simulationOverlayState.value = SimulationOverlayState(isDebugFastSim = false)
            try {
                val tickerCallback = createTickerCallback(careerId)
                appContainer.tournamentProgressionUseCase.runExclusive {
                    appContainer.completeMatchUseCase.simulateAllOpenCpuMatches(
                        tournamentId = tournamentId,
                        stopAtUserMatch = true,
                        onMatchSimulated = tickerCallback
                    )
                    if (applyAutoProgressAfter) {
                        appContainer.tournamentProgressionUseCase.applyAutoProgress(tournamentId, tickerCallback)
                    }
                }
            } catch (e: Exception) {
                appContainer.reportError("Match simulieren", e)
            } finally {
                _simulationOverlayState.value = null
            }
        }
    }

    fun advanceRound(careerId: Long, tournamentId: Long, onBeforeAdvance: (() -> Unit)? = null) {
        if (activeActionJob?.isActive == true) return
        activeActionJob = scope.launch {
            _simulationOverlayState.value = SimulationOverlayState(isDebugFastSim = false)
            try {
                val tickerCallback = createTickerCallback(careerId)
                appContainer.tournamentProgressionUseCase.runExclusive {
                    onBeforeAdvance?.invoke()
                    appContainer.advanceTournamentRoundUseCase(tournamentId)
                    appContainer.tournamentProgressionUseCase.applyAutoProgress(tournamentId, tickerCallback)
                }
            } catch (e: Exception) {
                appContainer.reportError("Rundenwechsel", e)
            } finally {
                _simulationOverlayState.value = null
            }
        }
    }

    fun setUserMatchWinner(careerId: Long, tournamentId: Long, matchId: Long, userWins: Boolean) {
        if (activeActionJob?.isActive == true) return
        activeActionJob = scope.launch {
            _simulationOverlayState.value = SimulationOverlayState(isDebugFastSim = false)
            try {
                val tickerCallback = createTickerCallback(careerId)
                appContainer.tournamentProgressionUseCase.runExclusive {
                    appContainer.completeMatchUseCase.completeWithPresetWinner(matchId, userWins)
                    appContainer.tournamentProgressionUseCase.applyAutoProgress(tournamentId, tickerCallback)
                }
            } catch (e: Exception) {
                appContainer.reportError("Match speichern", e)
            } finally {
                _simulationOverlayState.value = null
            }
        }
    }

    fun applyAutoProgressWithOverlay(careerId: Long, tournamentId: Long, onRoundAdvanced: (() -> Unit)? = null) {
        if (activeActionJob?.isActive == true || _simulationOverlayState.value != null) return
        activeActionJob = scope.launch {
            try {
                val state = appContainer.advanceTournamentRoundUseCase.evaluateTournamentState(tournamentId)
                val shouldShowOverlay = (appContainer.settingsManager.autoSimulateCpu && state?.hasOpenCpuMatchesInActiveRound == true) ||
                        (appContainer.settingsManager.autoAdvanceRound && state?.canAdvanceRound == true)
                if (!shouldShowOverlay) return@launch
                _simulationOverlayState.value = SimulationOverlayState(isDebugFastSim = false)

                val tickerCallback = createTickerCallback(careerId)
                val roundAdvanced = appContainer.tournamentProgressionUseCase.applyAutoProgress(tournamentId, tickerCallback)
                if (roundAdvanced) {
                    onRoundAdvanced?.invoke()
                }
            } catch (e: Exception) {
                appContainer.reportError("Auto-Fortschritt nach Einstellungen", e)
            } finally {
                _simulationOverlayState.value = null
            }
        }
    }

    fun runDebugFastSim(tournamentName: String = "", block: suspend (updateProgress: (Int, Int, String) -> Unit) -> Unit) {
        if (_simulationOverlayState.value != null) return
        scope.launch {
            _simulationOverlayState.value = SimulationOverlayState(isDebugFastSim = true, current = 1, total = 1, tournamentName = tournamentName)
            try {
                block { current, total, name ->
                    _simulationOverlayState.value = SimulationOverlayState(isDebugFastSim = true, current = current, total = total, tournamentName = name)
                }
            } catch (e: Exception) {
                appContainer.reportError("Saison simulieren", e)
            } finally {
                _simulationOverlayState.value = null
            }
        }
    }
}
