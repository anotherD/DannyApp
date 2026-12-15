package com.walkon.app.data

import android.content.Context
import android.webkit.JavascriptInterface
import androidx.annotation.StringRes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ScoliaRepository(context: Context) {

    private val repositoryScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val scoliaLogger = ScoliaLogger(context)
    private val scoliaEventParser = ScoliaEventParser()

    private val _connectionState = MutableStateFlow(ScoliaConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ScoliaConnectionState> = _connectionState.asStateFlow()

    private val _isBrowserActive = MutableStateFlow(false)
    val isBrowserActive: StateFlow<Boolean> = _isBrowserActive.asStateFlow()

    fun setBrowserActive(active: Boolean) {
        _isBrowserActive.value = active
    }

    private val _scoliaEvents = MutableSharedFlow<ScoliaEvent>(
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.SUSPEND,
    )
    val scoliaEvents: SharedFlow<ScoliaEvent> = _scoliaEvents.asSharedFlow()

    private val _lowScoreWarnings = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val lowScoreWarnings: SharedFlow<Int> = _lowScoreWarnings.asSharedFlow()

    private val _connectedBoardName = MutableStateFlow<String?>(null)
    val connectedBoardName: StateFlow<String?> = _connectedBoardName.asStateFlow()

    private val _autoStartWarningResIds = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val autoStartWarningResIds: SharedFlow<Int> = _autoStartWarningResIds.asSharedFlow()

    private val _autoStartStepResId = MutableStateFlow<Int?>(null)
    val autoStartStepResId: StateFlow<Int?> = _autoStartStepResId.asStateFlow()

    fun setAutoStartStep(@StringRes stepResId: Int?) {
        _autoStartStepResId.value = stepResId
    }

    fun emitAutoStartWarning(@StringRes messageResId: Int) {
        _autoStartWarningResIds.tryEmit(messageResId)
    }

    private fun updateConnectionStateWithReason(newState: ScoliaConnectionState, reason: String) {
        val oldState = _connectionState.value
        if (oldState != newState) {
            _connectionState.value = newState
            scoliaLogger.logInfo("Status: $oldState -> $newState (Grund: $reason)")
        }
    }

    private fun updateConnectionStateFromEvent(event: ScoliaEvent) {
        when (event) {
            is ScoliaEvent.ThrowDetected -> {
                val (sector, score, x, y, _, remainingScore) = event.dartThrow
                scoliaLogger.logInfo("🎯 WURF ERKANNT: Sektor=$sector | Score=$score | Rest=${remainingScore ?: "-"} | Coords=[$x, $y]")
                if (remainingScore != null && remainingScore in 1 until LOW_SCORE_WARNING_THRESHOLD) {
                    _lowScoreWarnings.tryEmit(remainingScore)
                }
            }
            is ScoliaEvent.PhaseChanged -> {
                scoliaLogger.logInfo("🔄 SPIELPHASE: ${event.phase}")
            }
            is ScoliaEvent.GameStarted -> {
                scoliaLogger.logInfo("🎮 SPIEL GESTARTET")
            }
            is ScoliaEvent.TakeoutStarted -> {
                scoliaLogger.logInfo("🖐️ Darts herausziehen gestartet")
            }
            is ScoliaEvent.TakeoutFinished -> {
                scoliaLogger.logInfo("✅ Darts herausziehen beendet (Board ist frei)")
            }
            is ScoliaEvent.GameEnded -> {
                scoliaLogger.logInfo("🏁 SPIEL BEENDET (Match/Leg Statistik empfangen)")
            }
            is ScoliaEvent.GenericEvent -> {
                if (event.type !in NOISE_EVENT_TYPES) {
                    scoliaLogger.logInfo("UNKNOWN_EVENT: type=${event.type}")
                }
            }
            is ScoliaEvent.Unknown -> {
                scoliaLogger.logInfo("📦 Unbekanntes Event empfangen")
            }
            else -> {
                // Other events (e.g. Pong) handled elsewhere
            }
        }

        val targetState = when (event) {
            is ScoliaEvent.ThrowDetected,
            is ScoliaEvent.GameStarted,
            is ScoliaEvent.TakeoutStarted,
            is ScoliaEvent.TakeoutFinished -> {
                ScoliaConnectionState.IN_GAME
            }
            is ScoliaEvent.GameEnded -> {
                ScoliaConnectionState.CONNECTED
            }
            is ScoliaEvent.Pong,
            is ScoliaEvent.PhaseChanged -> {
                if (_connectionState.value == ScoliaConnectionState.DISCONNECTED) {
                    ScoliaConnectionState.CONNECTED
                } else {
                    null
                }
            }
            else -> {
                null
            }
        }
        if (targetState != null) {
            updateConnectionStateWithReason(targetState, "Event: ${event.javaClass.simpleName}")
        }
    }

    fun logDiagnosticWarning(message: String) {
        scoliaLogger.logWarn(message)
    }

    fun getRecentLogs(): String {
        return scoliaLogger.readRecentLogs()
    }

    inner class ScoliaJavaScriptInterface {
        @Suppress("unused")
        @JavascriptInterface
        fun onScoliaMessage(jsonData: String) {
            // 1. Raw Payload logging
            scoliaLogger.logRawPayload(jsonData)

            // 2. Parst und emittiert das Event asynchron auf dem Dispatchers.Default Background-Thread
            repositoryScope.launch {
                val event = scoliaEventParser.parse(jsonData)
                updateConnectionStateFromEvent(event)
                _scoliaEvents.emit(event)
            }
        }

        @Suppress("unused")
        @JavascriptInterface
        fun onWebSocketStateChanged(isOpen: Boolean) {
            if (isOpen) {
                if (_connectionState.value == ScoliaConnectionState.DISCONNECTED) {
                    updateConnectionStateWithReason(ScoliaConnectionState.CONNECTED, "WebSocket opened")
                }
            } else {
                _connectedBoardName.value = null
                updateConnectionStateWithReason(ScoliaConnectionState.DISCONNECTED, "WebSocket closed")
            }
        }

        @Suppress("unused")
        @JavascriptInterface
        fun onBoardNameChanged(boardName: String?) {
            val normalized = boardName?.trim()?.takeIf { it.isNotEmpty() }
            if (_connectedBoardName.value != normalized) {
                _connectedBoardName.value = normalized
                scoliaLogger.logInfo("Board-Status: ${normalized ?: "Kein Board verbunden"}")
            }
        }

        @Suppress("unused")
        @JavascriptInterface
        fun setAutoStartStepInt(stepResId: Int) {
            _autoStartStepResId.value = stepResId.takeIf { it != 0 }
        }

        @Suppress("unused")
        @JavascriptInterface
        fun clearAutoStartStep() {
            _autoStartStepResId.value = null
        }

        @Suppress("unused")
        @JavascriptInterface
        fun onAutoStartCompleted() {
            _autoStartStepResId.value = null
        }

        @Suppress("unused")
        @JavascriptInterface
        fun onMatchStartedInDom() {
            _autoStartStepResId.value = null
            if (_connectionState.value != ScoliaConnectionState.IN_GAME) {
                updateConnectionStateWithReason(ScoliaConnectionState.IN_GAME, "Match active in Scolia DOM")
            }
        }

        @Suppress("unused")
        @JavascriptInterface
        fun onMatchEndedInDom() {
            if (_connectionState.value == ScoliaConnectionState.IN_GAME) {
                updateConnectionStateWithReason(ScoliaConnectionState.CONNECTED, "Match ended in Scolia DOM")
            }
        }

        @Suppress("unused")
        @JavascriptInterface
        fun onAutoStartFailed(messageResId: Int) {
            _autoStartStepResId.value = null
            emitAutoStartWarning(messageResId)
        }
    }

    val javaScriptInterface = ScoliaJavaScriptInterface()

    companion object {
        private const val LOW_SCORE_WARNING_THRESHOLD = 200
        private val NOISE_EVENT_TYPES = setOf("API::COMMON::PUBLISH", "next", "ka")
    }
}
