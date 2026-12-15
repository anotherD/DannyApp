package com.walkon.app.domain.usecase

/**
 * Domain interface for triggering automatic backups upon significant domain events
 * (such as match completion or tournament conclusion).
 */
interface AutoBackupTrigger {
    suspend fun triggerAutoBackup(reason: String)
}
