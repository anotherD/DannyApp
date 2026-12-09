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
        _connectionState.value = state
    }

    fun getLogFilePath(): String = scoliaLogger.getLogFilePath()

    private fun updateConnectionStateFromEvent(event: ScoliaEvent) {
        when (event) {
            is ScoliaEvent.ThrowDetected,
            is ScoliaEvent.TakeoutStarted,
            is ScoliaEvent.TakeoutFinished -> {
                _connectionState.value = ScoliaConnectionState.IN_GAME
            }
            is ScoliaEvent.GameEnded -> {
                _connectionState.value = ScoliaConnectionState.CONNECTED
            }
            is ScoliaEvent.Pong,
            is ScoliaEvent.PhaseChanged -> {
                if (_connectionState.value == ScoliaConnectionState.DISCONNECTED) {
                    _connectionState.value = ScoliaConnectionState.CONNECTED
                }
            }
            else -> {
                // Keine Zustandsänderung bei sonstigen Events
            }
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
                    _connectionState.value = ScoliaConnectionState.CONNECTED
                }
            } else {
                _connectionState.value = ScoliaConnectionState.DISCONNECTED
            }
        }
    }

    val javaScriptInterface = ScoliaJavaScriptInterface()
}
