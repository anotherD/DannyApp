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
    private var assetPathIndex: Map<String, String> = emptyMap()
    private var available180Keys: List<String> = emptyList()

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
     * Initialisiert den aktiven Caller für ein Match und baut die Asset-Index-Map auf.
     *
     * @param savedCallerName Bereits gespeicherter Caller-Name oder null.
     * @return Der gesetzte [activeCaller].
     */
    fun initCallerForMatch(savedCallerName: String?): String? {
        val resolved = if (!savedCallerName.isNullOrBlank()) {
            savedCallerName
        } else {
            getAvailableCallers().randomOrNull()
        }
        activeCaller = resolved
        buildAssetPathIndex(resolved)
        return resolved
    }

    private fun buildAssetPathIndex(caller: String?) {
        if (caller.isNullOrBlank()) {
            assetPathIndex = emptyMap()
            available180Keys = emptyList()
            return
        }
        val map = mutableMapOf<String, String>()

        // Root "" -> caller/$caller
        val rootFiles = context.assets.list("caller/$caller")
        rootFiles?.forEach { file ->
            if (file.contains('.')) {
                val nameWithoutExt = file.substringBeforeLast('.')
                map[nameWithoutExt] = "caller/$caller/$file"
            }
        }

        // Subfolders: announce, game_shot, you_require
        val subfolders = listOf("announce", "game_shot", "you_require")
        subfolders.forEach { sub ->
            val files = context.assets.list("caller/$caller/$sub")
            files?.forEach { file ->
                if (file.contains('.')) {
                    val nameWithoutExt = file.substringBeforeLast('.')
                    map["$sub/$nameWithoutExt"] = "caller/$caller/$sub/$file"
                }
            }
        }

        assetPathIndex = map
        available180Keys = map.keys.filter { key ->
            key == "announce/180" || key.startsWith("announce/180v") || key == "180" || key.startsWith("180v")
        }
    }

    /**
     * Kündigt an, wer als Erstes wirft (Player 1 oder Player 2).
     */
    fun announceThrowFirst(playerNumber: Int, delayBeforeMs: Long = 0L) {
        if (activeCaller == null || isReleased) return
        require(playerNumber in PLAYER_MIN..PLAYER_MAX) {
            "playerNumber muss $PLAYER_MIN oder $PLAYER_MAX sein, war: $playerNumber"
        }
        val tfKey = "tf_player$playerNumber"
        val tfPath = assetPathIndex[tfKey]
        val gameOnPath = assetPathIndex["gameon"]

        if (tfPath != null) {
            enqueueCall(tfPath, delayBeforeMs = delayBeforeMs)
            if (gameOnPath != null) {
                enqueueCall(gameOnPath, delayBeforeMs = PAUSE_AFTER_THROW_FIRST_MS)
            }
        } else if (gameOnPath != null) {
            enqueueCall(gameOnPath, delayBeforeMs = delayBeforeMs)
        }
    }

    /**
     * Kündigt den geworfenen Score an.
     */
    fun announceScore(score: Int, delayBeforeMs: Long = DEFAULT_SCORE_DELAY_MS) {
        if (activeCaller == null || isReleased) return
        val path = if (score == SCORE_180) {
            val key = available180Keys.randomOrNull() ?: "announce/180"
            assetPathIndex[key] ?: return
        } else {
            assetPathIndex["announce/$score"] ?: assetPathIndex["$score"] ?: return
        }
        enqueueCall(path, delayBeforeMs = delayBeforeMs)
    }

    /**
     * Kündigt die verbleibenden Restpunkte für ein Checkout an.
     */
    fun announceYouRequire(remainingScore: Int) {
        if (activeCaller == null || isReleased) return
        if (remainingScore !in MIN_CHECKOUT_SCORE..MAX_CHECKOUT_SCORE || remainingScore in CheckoutTableLoader.BOGEY_SCORES) {
            return
        }
        val numberPath = assetPathIndex["you_require/$remainingScore"]
            ?: assetPathIndex["announce/$remainingScore"]
            ?: assetPathIndex["$remainingScore"]
            ?: return

        val yrPath = assetPathIndex["you_require/yr"]
        if (yrPath != null) {
            enqueueCall(yrPath)
            enqueueCall(numberPath)
        } else {
            enqueueCall(numberPath)
        }
    }

    /**
     * Kündigt den Gewinn eines Legs an.
     */
    fun announceGameShotLeg(legNumberInSet: Int) {
        if (activeCaller == null || isReleased) return
        val path = assetPathIndex["game_shot/gl_$legNumberInSet"] ?: assetPathIndex["game_shot/gameshot"] ?: return
        enqueueCall(path, delayAfterMs = GAME_SHOT_DELAY_AFTER_MS)
    }

    /**
     * Kündigt den Gewinn eines Sets an.
     */
    fun announceGameShotSet(setNumber: Int) {
        if (activeCaller == null || isReleased) return
        val path = assetPathIndex["game_shot/gls_$setNumber"] ?: assetPathIndex["game_shot/gameshot"] ?: return
        enqueueCall(path, delayAfterMs = GAME_SHOT_DELAY_AFTER_MS)
    }

    /**
     * Kündigt den Gewinn des Matches an.
     */
    fun announceGameShotMatch() {
        if (activeCaller == null || isReleased) return
        val path = assetPathIndex["game_shot/gsm"] ?: assetPathIndex["game_shot/gameshot"] ?: return
        enqueueCall(path)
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
        private const val DEFAULT_SCORE_DELAY_MS = 200L
        private const val GAME_SHOT_DELAY_AFTER_MS = 500L
        private const val PAUSE_AFTER_THROW_FIRST_MS = 200L
        private const val MIN_CHECKOUT_SCORE = 2
        private const val MAX_CHECKOUT_SCORE = 170
        private const val PLAYER_MIN = 1
        private const val PLAYER_MAX = 2
    }
}
