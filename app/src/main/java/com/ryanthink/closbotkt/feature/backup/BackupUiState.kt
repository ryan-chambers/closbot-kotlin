package com.ryanthink.closbotkt.feature.backup

import com.ryanthink.closbotkt.data.backup.ExportSummary
import com.ryanthink.closbotkt.data.backup.RestoreSummary

/**
 * What the backup actions show: whether one is under way ([isWorking]) and how the last one ended ([result], until the
 * screen has shown it and calls [BackupViewModel.onResultShown]).
 */
data class BackupUiState(val isWorking: Boolean = false, val result: BackupResult? = null)

/** How a backup or a restore ended. The screen turns each into a message. */
sealed interface BackupResult {
    data class BackedUp(val summary: ExportSummary) : BackupResult

    data class Restored(val summary: RestoreSummary) : BackupResult

    /** The backup could not be written: the chosen location can't be written to, or the disk is full. */
    data object BackupFailed : BackupResult

    /**
     * The chosen file is not a backup this version of the app can read (not a backup, damaged, or from a newer app).
     */
    data object NotABackup : BackupResult

    /** A backup could not be read, for example because the file went away part-way. Restoring again may work. */
    data object RestoreFailed : BackupResult
}
