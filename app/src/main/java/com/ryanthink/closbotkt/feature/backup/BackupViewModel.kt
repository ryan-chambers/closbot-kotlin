package com.ryanthink.closbotkt.feature.backup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryanthink.closbotkt.data.backup.BackupFiles
import com.ryanthink.closbotkt.data.backup.BackupService
import com.ryanthink.closbotkt.data.backup.InvalidBackupException
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.time.ZoneId
import javax.inject.Inject
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Runs a backup or a restore once the user has chosen a file for it.
 *
 * The file picker itself is the screen's job (it is an Activity result); this class gets the chosen location as text
 * and turns it into streams with [files], then hands them to [service].
 *
 * Hints:
 * - Work in `viewModelScope.launch`, like `AddNoteViewModel.onSave`; the service does its own IO dispatching.
 * - `files.openForWriting(destination).use { service.export(it) }`: the service closes the stream too, but if it fails
 *   early it may not, and closing twice is harmless.
 * - Catch `IOException` and `InvalidBackupException` and nothing else; a `CancellationException` must stay alive.
 * - Log the reason an [InvalidBackupException] was thrown with Timber; the screen only needs to say it isn't a backup.
 */
@HiltViewModel
class BackupViewModel
@Inject
constructor(
    private val service: BackupService,
    private val files: BackupFiles,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BackupUiState())
    val uiState: StateFlow<BackupUiState> = _uiState.asStateFlow()

    /** The name to offer in the "save as" picker, such as `closbot-backup-2026-12-21.zip`, using today's date. */
    fun suggestedFileName(): String = backupFileName(clock.now(), ZoneId.systemDefault())

    /**
     * The user picked where to save the backup. [destination] is null when they backed out of the picker, which does
     * nothing. Ignored while another backup or restore is under way.
     */
    fun onBackupDestinationChosen(destination: String?) {
        if (destination == null || uiState.value.isWorking) {
            return
        }

        _uiState.update { it.copy(isWorking = true, result = null) }

        viewModelScope.launch {
            try {
                files.openForWriting(destination).use { outputStream ->
                    val summary = service.export(outputStream)
                    _uiState.update { it.copy(isWorking = false, result = BackupResult.BackedUp(summary = summary)) }
                }
            } catch (e: IOException) {
                Timber.w(e, "There was an exception exporting the backup")
                _uiState.update { it.copy(isWorking = false, result = BackupResult.BackupFailed) }
            }
        }
    }

    /**
     * The user picked a backup to restore. [source] is null when they backed out of the picker, which does nothing.
     * Ignored while another backup or restore is under way.
     */
    fun onRestoreSourceChosen(source: String?) {
        if (source == null || uiState.value.isWorking) {
            return
        }

        _uiState.update { it.copy(isWorking = true, result = null) }

        viewModelScope.launch {
            try {
                files.openForReading(source).use { inputStream ->
                    val summary = service.restore(inputStream)
                    _uiState.update { it.copy(isWorking = false, result = BackupResult.Restored(summary = summary)) }
                }
            } catch (e: IOException) {
                Timber.w(e, "There was an exception restoring the backup")
                _uiState.update { it.copy(isWorking = false, result = BackupResult.RestoreFailed) }
            } catch (e: InvalidBackupException) {
                Timber.w(e, "The backup was invalid file")
                _uiState.update { it.copy(isWorking = false, result = BackupResult.NotABackup) }
            }
        }
    }

    /** The screen has shown [BackupUiState.result]. */
    fun onResultShown() {
        _uiState.update { it.copy(isWorking = false, result = null) }
    }
}

/** `closbot-backup-2026-12-21.zip`: the date is the one [now] falls on in [zone], so it matches the user's calendar. */
fun backupFileName(now: Instant, zone: ZoneId): String {
    // TODO exporting more than once overwrites the back-up, is this a problem?
    val date = now.toJavaInstant().atZone(zone).toLocalDate()

    return "closbot-backup-$date.zip"
}
