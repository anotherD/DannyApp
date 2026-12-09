package com.walkon.app.data

import android.content.Context
import android.webkit.JavascriptInterface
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

    fun updateConnectionState(state: ScoliaConnectionState) {
        val oldState = _connectionState.value
        if (oldState != state) {
            _connectionState.value = state
            android.util.Log.i(LOG_TAG, "Status: $oldState -> $state (Grund: updateConnectionState)")
        }
    }

    private fun updateConnectionStateWithReason(newState: ScoliaConnectionState, reason: String) {
        val oldState = _connectionState.value
        if (oldState != newState) {
            _connectionState.value = newState
            android.util.Log.i(LOG_TAG, "Status: $oldState -> $newState (Grund: $reason)")
        }
    }

    fun getLogFilePath(): String = scoliaLogger.getLogFilePath()

    private fun updateConnectionStateFromEvent(event: ScoliaEvent) {
        val targetState = when (event) {
            is ScoliaEvent.ThrowDetected,
            is ScoliaEvent.GameStarted,
            is ScoliaEvent.TakeoutStarted,
            is ScoliaEvent.TakeoutFinished -> {
                android.util.Log.i(LOG_TAG, "Event empfangen: ${event.javaClass.simpleName}")
                ScoliaConnectionState.IN_GAME
            }
            is ScoliaEvent.GameEnded -> {
                android.util.Log.i(LOG_TAG, "Event empfangen: ${event.javaClass.simpleName}")
                ScoliaConnectionState.CONNECTED
            }
            is ScoliaEvent.Pong,
            is ScoliaEvent.PhaseChanged -> {
                android.util.Log.i(LOG_TAG, "Event empfangen: ${event.javaClass.simpleName}")
                if (_connectionState.value == ScoliaConnectionState.DISCONNECTED) {
                    ScoliaConnectionState.CONNECTED
                } else {
                    null
                }
            }
            else -> {
                android.util.Log.i(LOG_TAG, "Event empfangen: ${event.javaClass.simpleName}")
                null
            }
        }
        if (targetState != null) {
            updateConnectionStateWithReason(targetState, "Event: ${event.javaClass.simpleName}")
        }
    }

    inner class ScoliaJavaScriptInterface {
        @Suppress("unused")
        @JavascriptInterface
        fun onScoliaMessage(jsonData: String) {
            // 1. Ungefiltert in Datei loggen
            scoliaLogger.log(jsonData)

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
                updateConnectionStateWithReason(ScoliaConnectionState.DISCONNECTED, "WebSocket closed")
            }
        }
    }

    val javaScriptInterface = ScoliaJavaScriptInterface()

    companion object {
        private const val LOG_TAG = "WalkOnScolia"
    }
}
