package com.walkon.app.ui.match

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.walkon.app.R

/**
 * Kapselt das Laden und Abspielen der akustischen Scolia-Status-Hinweise über [SoundPool].
 */
class ScoliaSoundPlayer(context: Context) {

    companion object {
        private const val MAX_STREAMS = 2
        private const val LOAD_PRIORITY = 1
        private const val LOAD_STATUS_SUCCESS = 0
        private const val PLAY_VOLUME = 1.0f
        private const val PLAY_PRIORITY = 1
        private const val PLAY_LOOP = 0
        private const val PLAY_RATE = 1.0f
    }

    private val loadedSoundIds = mutableSetOf<Int>()
    private var pendingSoundId: Int? = null
    private var isReleased = false

    private val soundPool: SoundPool = SoundPool.Builder()
        .setMaxStreams(MAX_STREAMS)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    private val readySoundId: Int
    private val warningSoundId: Int

    init {
        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (isReleased || (status != LOAD_STATUS_SUCCESS)) return@setOnLoadCompleteListener
            loadedSoundIds.add(sampleId)
            if (pendingSoundId == sampleId) {
                pendingSoundId = null
                playLoadedSound(sampleId)
            }
        }
        readySoundId = soundPool.load(context, R.raw.scolia_ready, LOAD_PRIORITY)
        warningSoundId = soundPool.load(context, R.raw.scolia_warning, LOAD_PRIORITY)
    }

    fun playReady() {
        playSound(readySoundId)
    }

    fun playWarning() {
        playSound(warningSoundId)
    }

    private fun playSound(soundId: Int) {
        if (isReleased) return
        if (loadedSoundIds.contains(soundId)) {
            pendingSoundId = null
            playLoadedSound(soundId)
        } else {
            pendingSoundId = soundId
        }
    }

    private fun playLoadedSound(soundId: Int) {
        soundPool.play(soundId, PLAY_VOLUME, PLAY_VOLUME, PLAY_PRIORITY, PLAY_LOOP, PLAY_RATE)
    }

    fun release() {
        if (isReleased) return
        isReleased = true
        pendingSoundId = null
        loadedSoundIds.clear()
        soundPool.release()
    }
}
