package com.walkon.app.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.walkon.app.data.db.AppDatabase
import com.walkon.app.domain.usecase.AutoBackupTrigger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import androidx.core.net.toUri
import androidx.core.content.edit

/**
 * Backup engine managing ZIP export, import, and automatic backup triggers.
 */
class BackupManager(
    private val context: Context,
    private val database: AppDatabase,
    private val settingsManager: SettingsManager,
) : AutoBackupTrigger {

    private val backupMutex = Mutex()

    /**
     * Creates a standardized backup file name incorporating date, time, and optional reason.
     */
    fun createBackupFileName(reason: String? = null): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
        val timestamp = dateFormat.format(Date())
        val cleanReason = reason?.trim()
        return if (!cleanReason.isNullOrEmpty()) {
            "WalkOn_Backup_${timestamp}_$cleanReason.zip"
        } else {
            "WalkOn_Backup_${timestamp}.zip"
        }
    }

    /**
     * Exports database and profile avatars into a ZIP file at [targetUri].
     */
    suspend fun exportBackupToUri(targetUri: Uri) = withContext(Dispatchers.IO) {
        backupMutex.withLock {
            database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
                cursor.moveToFirst()
            }

            val outputStream = context.contentResolver.openOutputStream(targetUri)
                ?: error("Kann OutputStream für $targetUri nicht öffnen")

            ZipOutputStream(BufferedOutputStream(outputStream)).use { zipOut ->
                val databaseFile = context.getDatabasePath(DATABASE_NAME)
                if (databaseFile.exists()) {
                    val databaseEntry = ZipEntry(DATABASE_NAME)
                    zipOut.putNextEntry(databaseEntry)
                    databaseFile.inputStream().use { input ->
                        input.copyTo(zipOut)
                    }
                    zipOut.closeEntry()
                }

                val avatarDirectory = File(context.filesDir, AVATAR_DIR_NAME)
                if (avatarDirectory.exists() && avatarDirectory.isDirectory) {
                    val avatarFiles = avatarDirectory.listFiles()
                    if (avatarFiles != null) {
                        for (avatarFile in avatarFiles) {
                            if (avatarFile.isFile) {
                                val avatarEntry = ZipEntry("$AVATAR_DIR_NAME/${avatarFile.name}")
                                zipOut.putNextEntry(avatarEntry)
                                avatarFile.inputStream().use { input ->
                                    input.copyTo(zipOut)
                                }
                                zipOut.closeEntry()
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Imports database and profile avatars from a ZIP backup at [sourceUri].
     */
    suspend fun importBackupFromUri(sourceUri: Uri) = withContext(Dispatchers.IO) {
        backupMutex.withLock {
            val tempDirectory = File(context.cacheDir, TEMP_RESTORE_DIR_NAME)
            if (tempDirectory.exists()) {
                tempDirectory.deleteRecursively()
            }
            tempDirectory.mkdirs()

            try {
                val inputStream = context.contentResolver.openInputStream(sourceUri)
                    ?: error("Kann InputStream für $sourceUri nicht öffnen")

                ZipInputStream(BufferedInputStream(inputStream)).use { zipIn ->
                    var entry = zipIn.nextEntry
                    while (entry != null) {
                        val destinationFile = File(tempDirectory, entry.name)
                        val canonicalDestinationPath = destinationFile.canonicalPath
                        val canonicalTempDirPath = tempDirectory.canonicalPath
                        check(
                            canonicalDestinationPath.startsWith(canonicalTempDirPath + File.separator) ||
                                    canonicalDestinationPath == canonicalTempDirPath
                        ) {
                            "Zip-Slip Sicherheitsrisiko erkannt bei Pfad: ${entry.name}"
                        }

                        if (entry.isDirectory) {
                            destinationFile.mkdirs()
                        } else {
                            destinationFile.parentFile?.mkdirs()
                            destinationFile.outputStream().use { output ->
                                zipIn.copyTo(output)
                            }
                        }
                        zipIn.closeEntry()
                        entry = zipIn.nextEntry
                    }
                }

                val tempDatabaseFile = File(tempDirectory, DATABASE_NAME)
                check(tempDatabaseFile.exists() && tempDatabaseFile.length() > 0L) {
                    "Ungültiges Backup-Archiv: '$DATABASE_NAME' fehlt oder ist leer."
                }

                database.close()

                val databaseFile = context.getDatabasePath(DATABASE_NAME)
                val walFile = File(databaseFile.path + "-wal")
                val shmFile = File(databaseFile.path + "-shm")

                if (databaseFile.exists()) databaseFile.delete()
                if (walFile.exists()) walFile.delete()
                if (shmFile.exists()) shmFile.delete()

                databaseFile.parentFile?.mkdirs()
                tempDatabaseFile.copyTo(databaseFile, overwrite = true)

                val avatarDirectory = File(context.filesDir, AVATAR_DIR_NAME)
                if (avatarDirectory.exists()) {
                    avatarDirectory.deleteRecursively()
                }
                avatarDirectory.mkdirs()

                val tempAvatarDirectory = File(tempDirectory, AVATAR_DIR_NAME)
                if (tempAvatarDirectory.exists() && tempAvatarDirectory.isDirectory) {
                    val tempAvatarFiles = tempAvatarDirectory.listFiles()
                    if (tempAvatarFiles != null) {
                        for (avatarFile in tempAvatarFiles) {
                            if (avatarFile.isFile) {
                                avatarFile.copyTo(File(avatarDirectory, avatarFile.name), overwrite = true)
                            }
                        }
                    }
                }
            } finally {
                tempDirectory.deleteRecursively()
                context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                context.externalCacheDir?.listFiles()?.forEach { it.deleteRecursively() }
                context.getSharedPreferences(DB_PREFS_NAME, Context.MODE_PRIVATE).edit(commit = true) { clear() }
            }
        }
    }

    override suspend fun triggerAutoBackup(reason: String) {
        if (!settingsManager.autoBackupEnabled) return
        val treeUriString = settingsManager.autoBackupTreeUri ?: return
        if (treeUriString.isBlank()) return

        val treeUri = treeUriString.toUri()
        val targetDirectory = DocumentFile.fromTreeUri(context, treeUri)
        check(targetDirectory != null && targetDirectory.canWrite()) {
            "Auto-Backup Ordner nicht beschreibbar oder nicht gefunden ($treeUriString)"
        }

        val fileName = createBackupFileName(reason)
        val newFile = targetDirectory.createFile("application/zip", fileName)
            ?: throw IllegalStateException("Auto-Backup Datei konnte nicht im Ordner erstellt werden: $fileName")

        exportBackupToUri(newFile.uri)
    }

    companion object {
        private const val DATABASE_NAME = "walkon_database"
        private const val AVATAR_DIR_NAME = "profile_avatars"
        private const val TEMP_RESTORE_DIR_NAME = "backup_restore_temp"
        private const val DB_PREFS_NAME = "app_db_prefs"
    }
}
