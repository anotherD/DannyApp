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

    private val logFile: File = File(context.filesDir, "walkon_scolia.log")
    private val timeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())

    private val logChannel = Channel<String>(Channel.UNLIMITED)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    init {
        Log.i(LOGCAT_TAG, "📁 Scolia Event-Logdatei bereit unter: ${logFile.absolutePath}")
        startLogWriter()
    }

    private fun startLogWriter() {
        scope.launch {
            for (line in logChannel) {
                writeLogEntry(line)
            }
        }
    }

    fun logInfo(message: String) {
        Log.i(LOGCAT_TAG, message)
        logChannel.trySend("[$timeFormatterGlobal] INFO: $message")
    }

    fun logWarn(message: String) {
        Log.w(LOGCAT_TAG, message)
        logChannel.trySend("[$timeFormatterGlobal] WARN: $message")
    }

    fun logRawPayload(rawJson: String) {
        if (!DEBUG_RAW_PAYLOADS) {
            return
        }
        if (isNoiseMessage(rawJson)) {
            return
        }

        val timestamp = LocalDateTime.now().format(timeFormatter)
        val formattedJson = try {
            val trimmed = rawJson.trim()
            when {
                trimmed.startsWith("{") -> JSONObject(trimmed).toString(2)
                trimmed.startsWith("[") -> JSONArray(trimmed).toString(2)
                else -> rawJson
            }
        } catch (_: Exception) {
            rawJson
        }

        val logEntry = "────────────────────────────────────────────────────────────────\n" +
                "[$timestamp] RAW PAYLOAD\n" +
                "$formattedJson\n\n"

        logChannel.trySend(logEntry)
    }

    private val timeFormatterGlobal: String
        get() = LocalDateTime.now().format(timeFormatter)

    private fun isNoiseMessage(rawJson: String): Boolean {
        val json = try {
            JSONObject(rawJson.trim())
        } catch (_: Exception) {
            return false
        }

        val type = json.optString(KEY_TYPE, "")
        if (type in NOISE_TYPES) {
            return true
        }

        val payload = json.optJSONObject(KEY_PAYLOAD)
        val payloadData = payload?.optJSONObject(KEY_DATA)

        if (type == TYPE_NEXT && payloadData?.has(KEY_LOBBY_COUNTS) == true) {
            return true
        }

        if (type == TYPE_PUBLISH) {
            val eventType = payloadData?.optString(KEY_EVENT_TYPE, "") ?: ""
            if (eventType != EVENT_BOARD_CURRENT_STATE) {
                return true
            }
        }

        return false
    }

    private fun writeLogEntry(line: String) {
        try {
            if (logFile.exists() && logFile.length() > MAX_LOG_FILE_BYTES) {
                try {
                    val content = logFile.readText()
                    if (content.length > 2) {
                        val truncated = content.substring(content.length / 2)
                        logFile.writeText(truncated)
                    }
                } catch (e: Exception) {
                    Log.e(LOGCAT_TAG, "Fehler beim Kürzen des Ringpuffers", e)
                }
            }

            val entryWithNewline = if (line.endsWith("\n")) line else "$line\n"
            FileWriter(logFile, true).use { writer ->
                writer.write(entryWithNewline)
            }
        } catch (e: IOException) {
            Log.e(LOGCAT_TAG, "Fehler beim Schreiben in die Logdatei", e)
        }
    }

    fun readRecentLogs(maxChars: Int = 12_000): String {
        if (!logFile.exists() || logFile.length() == 0L) {
            return ""
        }
        return try {
            val content = logFile.readText()
            if (content.length <= maxChars) {
                content
            } else {
                content.substring(content.length - maxChars)
            }
        } catch (e: Exception) {
            Log.e(LOGCAT_TAG, "Fehler beim Lesen der Logdatei", e)
            ""
        }
    }

    fun getLogFilePath(): String = logFile.absolutePath

    companion object {
        private const val LOGCAT_TAG = "WalkOnScolia"
        const val DEBUG_RAW_PAYLOADS = false
        private const val MAX_LOG_FILE_BYTES = 250 * 1024L

        private val NOISE_TYPES = setOf("API::COMMON::PONG", "API::COMMON::CAMERA_IMAGES", "ka", "ping", "pong")
        private const val TYPE_NEXT = "next"
        private const val TYPE_PUBLISH = "API::COMMON::PUBLISH"
        private const val KEY_TYPE = "type"
        private const val KEY_PAYLOAD = "payload"
        private const val KEY_DATA = "data"
        private const val KEY_EVENT_TYPE = "eventType"
        private const val KEY_LOBBY_COUNTS = "lobbyCountsUpdate"
        private const val EVENT_BOARD_CURRENT_STATE = "boardCurrentStateUpdate"
    }
}
