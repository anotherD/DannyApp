package com.walkon.app.audio

import android.content.Context
import android.media.MediaPlayer
import com.walkon.app.data.SettingsManager
import com.walkon.app.domain.match.CheckoutTableLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import kotlin.coroutines.resume

/**
 * Engine zur Verwaltung und sequenziellen Wiedergabe von Caller-Sprachansagen.
 */
class CallerVoiceEngine(
    private val context: Context,
    private val settingsManager: SettingsManager
) {

    private var activeCaller: String? = null
    private var isReleased = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioChannel = Channel<QueuedCall>(Channel.UNLIMITED)
    private var currentMediaPlayer: MediaPlayer? = null
    private var workerJob: Job? = null

    init {
        startQueueProcessor()
    }

    private fun startQueueProcessor() {
        workerJob = scope.launch {
            for (call in audioChannel) {
                processQueuedCall(call)
            }
        }
    }

    /**
     * Liest alle nicht-leeren Caller-Verzeichnisse aus den Assets aus (sortiert).
     */
    fun getAvailableCallers(): List<String> {
        val callerEntries = context.assets.list("caller") ?: return emptyList()
        return callerEntries
            .filter { dir ->
                val contents = context.assets.list("caller/$dir")
                !contents.isNullOrEmpty()
            }
            .sorted()
    }

    /**
     * Initialisiert den aktiven Caller für ein Match.
     *
     * @param savedCallerName Bereits gespeicherter Caller-Name oder null.
     * @return Der gesetzte [activeCaller].
     */
    fun initCallerForMatch(savedCallerName: String?): String? {
        activeCaller = if (!savedCallerName.isNullOrBlank()) {
            savedCallerName
        } else {
            getAvailableCallers().randomOrNull()
        }
        return activeCaller
    }

    /**
     * Kündigt an, wer als Erstes wirft (Player 1 oder Player 2).
     */
    fun announceThrowFirst(playerNumber: Int, delayBeforeMs: Long = 0L) {
        val caller = activeCaller ?: return
        require(playerNumber in PLAYER_MIN..PLAYER_MAX) {
            "playerNumber muss $PLAYER_MIN oder $PLAYER_MAX sein, war: $playerNumber"
        }
        enqueueCall("caller/$caller/tf_player$playerNumber.wav", delayBeforeMs = delayBeforeMs)
    }

    /**
     * Kündigt den geworfenen Score an.
     */
    fun announceScore(score: Int, delayBeforeMs: Long = DEFAULT_SCORE_DELAY_MS) {
        val caller = activeCaller ?: return
        val fileName = if (score == SCORE_180) {
            "180v${(1..MAX_180_VARIATION).random()}.wav"
        } else {
            "$score.wav"
        }
        enqueueCall("caller/$caller/announce/$fileName", delayBeforeMs = delayBeforeMs)
    }

    /**
     * Kündigt die verbleibenden Restpunkte für ein Checkout an.
     */
    fun announceYouRequire(remainingScore: Int) {
        val caller = activeCaller ?: return
        if (remainingScore !in MIN_CHECKOUT_SCORE..MAX_CHECKOUT_SCORE || remainingScore in CheckoutTableLoader.BOGEY_SCORES) {
            return
        }
        enqueueCall("caller/$caller/you_require/$remainingScore.wav")
    }

    /**
     * Kündigt den Gewinn eines Legs an.
     */
    fun announceGameShotLeg(legNumberInSet: Int) {
        val caller = activeCaller ?: return
        enqueueCall("caller/$caller/game_shot/gl_$legNumberInSet.wav", delayAfterMs = GAME_SHOT_DELAY_AFTER_MS)
    }

    /**
     * Kündigt den Gewinn eines Sets an.
     */
    fun announceGameShotSet(setNumber: Int) {
        val caller = activeCaller ?: return
        enqueueCall("caller/$caller/game_shot/gls_$setNumber.wav", delayAfterMs = GAME_SHOT_DELAY_AFTER_MS)
    }

    /**
     * Kündigt den Gewinn des Matches an.
     */
    fun announceGameShotMatch() {
        val caller = activeCaller ?: return
        enqueueCall("caller/$caller/game_shot/gsm.wav")
    }

    /**
     * Leert die Warteschlange und bricht die aktuelle Wiedergabe ab.
     */
    fun clearQueue() {
        while (audioChannel.tryReceive().isSuccess) {
            // Warteschlange leeren
        }
        workerJob?.cancel()
        try {
            currentMediaPlayer?.let { player ->
                if (player.isPlaying) {
                    player.stop()
                }
            }
        } catch (_: Exception) {}
        currentMediaPlayer = null
        if (!isReleased) {
            startQueueProcessor()
        }
    }

    /**
     * Bricht die laufende Wiedergabe und Warteschlange ab und gibt den CoroutineScope frei.
     */
    fun release() {
        isReleased = true
        clearQueue()
        audioChannel.close()
        scope.cancel()
    }

    private fun enqueueCall(relativeAssetPath: String, delayBeforeMs: Long = 0L, delayAfterMs: Long = 0L) {
        if (activeCaller == null || isReleased) return
        audioChannel.trySend(QueuedCall(relativeAssetPath, delayBeforeMs, delayAfterMs))
    }

    private suspend fun processQueuedCall(call: QueuedCall) {
        if (!settingsManager.callerVoiceEnabled) return

        if (call.delayBeforeMs > 0L) {
            delay(call.delayBeforeMs)
        }

        val afd = try {
            context.assets.openFd(call.relativeAssetPath)
        } catch (_: IOException) {
            return
        }

        var mediaPlayer: MediaPlayer? = null
        try {
            suspendCancellableCoroutine<Unit> { continuation ->
                val player = MediaPlayer()
                mediaPlayer = player
                currentMediaPlayer = player

                continuation.invokeOnCancellation {
                    try {
                        if (player.isPlaying) {
                            player.stop()
                        }
                    } catch (_: Exception) {}
                }

                try {
                    player.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    player.setOnCompletionListener {
                        if (continuation.isActive) {
                            continuation.resume(Unit)
                        }
                    }
                    player.setOnErrorListener { _, _, _ ->
                        if (continuation.isActive) {
                            continuation.resume(Unit)
                        }
                        true
                    }
                    player.prepare()
                    player.start()
                } catch (_: Exception) {
                    if (continuation.isActive) {
                        continuation.resume(Unit)
                    }
                }
            }
        } finally {
            try {
                mediaPlayer?.release()
            } catch (_: Exception) {}
            currentMediaPlayer = null
            try {
                afd.close()
            } catch (_: Exception) {}
        }

        if (call.delayAfterMs > 0L) {
            delay(call.delayAfterMs)
        }
    }

    private data class QueuedCall(
        val relativeAssetPath: String,
        val delayBeforeMs: Long = 0L,
        val delayAfterMs: Long = 0L
    )

    private companion object {
        private const val SCORE_180 = 180
        private const val MAX_180_VARIATION = 3
        private const val DEFAULT_SCORE_DELAY_MS = 200L
        private const val GAME_SHOT_DELAY_AFTER_MS = 500L
        private const val MIN_CHECKOUT_SCORE = 2
        private const val MAX_CHECKOUT_SCORE = 170
        private const val PLAYER_MIN = 1
        private const val PLAYER_MAX = 2
    }
}
