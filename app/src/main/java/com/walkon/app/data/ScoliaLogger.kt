package com.walkon.app.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileWriter
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class ScoliaLogger(context: Context) {

    private val logFile: File = File(context.filesDir, "scolia_events.log")
    private val timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())

    private val logChannel = Channel<String>(Channel.UNLIMITED)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    init {
        Log.i(TAG, "📁 Scolia Event-Logdatei bereit unter: ${logFile.absolutePath}")
        startLogWriter()
    }

    private fun startLogWriter() {
        scope.launch {
            for (rawJson in logChannel) {
                writeLogEntry(rawJson)
            }
        }
    }

    fun log(rawJson: String) {
        if (!ENABLE_VERBOSE_RAW_LOG && !shouldLogMessage(rawJson)) {
            return
        }
        logChannel.trySend(rawJson)
    }

    private fun shouldLogMessage(rawJson: String): Boolean {
        val json = try {
            JSONObject(rawJson.trim())
        } catch (_: Exception) {
            return true
        }

        val type = json.optString(KEY_TYPE, "")
        if (type in NOISE_TYPES) {
            return false
        }

        val payload = json.optJSONObject(KEY_PAYLOAD)
        val payloadData = payload?.optJSONObject(KEY_DATA)

        if (type == TYPE_NEXT && payloadData?.has(KEY_LOBBY_COUNTS) == true) {
            return false
        }

        if (type == TYPE_PUBLISH) {
            val eventType = payloadData?.optString(KEY_EVENT_TYPE, "") ?: ""
            if (eventType != EVENT_BOARD_CURRENT_STATE) {
                return false
            }
        }

        return true
    }

    private fun writeLogEntry(rawJson: String) {
        val sanitizedJson = if (!ENABLE_VERBOSE_RAW_LOG) {
            BASE64_IMAGE_REGEX.replace(rawJson, BASE64_IMAGE_REPLACEMENT)
        } else {
            rawJson
        }

        val timestamp = LocalDateTime.now().format(timeFormatter)
        val formattedJson = try {
            val trimmed = sanitizedJson.trim()
            when {
                trimmed.startsWith("{") -> JSONObject(trimmed).toString(2)
                trimmed.startsWith("[") -> JSONArray(trimmed).toString(2)
                else -> sanitizedJson
            }
        } catch (_: Exception) {
            sanitizedJson
        }

        val logEntry = "────────────────────────────────────────────────────────────────\n" +
                "[$timestamp]\n" +
                "$formattedJson\n\n"

        try {
            FileWriter(logFile, true).use { writer ->
                writer.write(logEntry)
            }
        } catch (e: IOException) {
            Log.e(TAG, "Fehler beim Schreiben in die Logdatei", e)
        }
    }

    fun getLogFilePath(): String = logFile.absolutePath

    companion object {
        private const val TAG = "ScoliaLogger"
        const val ENABLE_VERBOSE_RAW_LOG = false

        private val NOISE_TYPES = setOf("API::COMMON::PONG", "ka", "ping", "pong")
        private const val TYPE_NEXT = "next"
        private const val TYPE_PUBLISH = "API::COMMON::PUBLISH"
        private const val KEY_TYPE = "type"
        private const val KEY_PAYLOAD = "payload"
        private const val KEY_DATA = "data"
        private const val KEY_EVENT_TYPE = "eventType"
        private const val KEY_LOBBY_COUNTS = "lobbyCountsUpdate"
        private const val EVENT_BOARD_CURRENT_STATE = "boardCurrentStateUpdate"

        private val BASE64_IMAGE_REGEX = Regex(""""(image|frame|snapshot|cameraImage)"\s*:\s*"[^"]{200,}"""")
        private const val BASE64_IMAGE_REPLACEMENT = """"$1": "[BASE64_IMAGE_OMITTED]""""
    }
}
