package com.ryanthink.closbotkt.feature.backup

import com.ryanthink.closbotkt.MainDispatcherRule
import com.ryanthink.closbotkt.data.backup.ExportSummary
import com.ryanthink.closbotkt.data.backup.FakeBackupFiles
import com.ryanthink.closbotkt.data.backup.FakeBackupService
import com.ryanthink.closbotkt.data.backup.InvalidBackupException
import com.ryanthink.closbotkt.data.backup.RestoreSummary
import com.ryanthink.closbotkt.data.notes.FixedClock
import java.io.IOException
import java.time.ZoneId
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Specifies [BackupViewModel]: what happens once the user has picked a file to save a backup to, or to restore from.
 * The service and the files are fakes, so these tests are about the screen's behaviour, not about zip files.
 */
class BackupViewModelTest {

    @get:Rule val mainDispatcherRule = MainDispatcherRule()

    private val service = FakeBackupService()
    private val files = FakeBackupFiles()
    private val viewModel = BackupViewModel(service, files, FixedClock(Instant.parse("2026-12-21T12:00:00Z")))

    private val state
        get() = viewModel.uiState.value

    // --- The file name offered by the picker ---

    @Test
    fun `a backup is named after the day it is made on`() {
        val noon = Instant.parse("2026-12-21T12:00:00Z")

        assertEquals("closbot-backup-2026-12-21.zip", backupFileName(noon, ZoneId.of("UTC")))
    }

    @Test
    fun `the day is the one on the user's calendar, not in Greenwich`() {
        val lateEvening = Instant.parse("2026-12-21T23:30:00Z")

        assertEquals("closbot-backup-2026-12-21.zip", backupFileName(lateEvening, ZoneId.of("America/Toronto")))
        assertEquals("closbot-backup-2026-12-22.zip", backupFileName(lateEvening, ZoneId.of("Pacific/Auckland")))
    }

    @Test
    fun `the name offered to the picker is a zip named for a backup`() {
        assertTrue(viewModel.suggestedFileName().matches(Regex("closbot-backup-\\d{4}-\\d{2}-\\d{2}\\.zip")))
    }

    // --- Backing up ---

    @Test
    fun `starts with nothing happening`() {
        assertEquals(BackupUiState(), state)
    }

    @Test
    fun `a backup is written to the chosen place and reported`() {
        service.exportSummary = ExportSummary(notes = 12, photos = 11, missingPhotos = 1)

        viewModel.onBackupDestinationChosen("content://files/backup.zip")

        assertArrayEquals(
            FakeBackupService.EXPORTED,
            files.written.getValue("content://files/backup.zip").toByteArray(),
        )
        assertEquals(BackupUiState(result = BackupResult.BackedUp(service.exportSummary)), state)
    }

    @Test
    fun `backing out of the picker does nothing`() {
        viewModel.onBackupDestinationChosen(null)

        assertEquals(0, service.exports)
        assertTrue(files.written.isEmpty())
        assertEquals(BackupUiState(), state)
    }

    @Test
    fun `the file is closed after a backup`() {
        viewModel.onBackupDestinationChosen("content://files/backup.zip")

        assertTrue(files.written.getValue("content://files/backup.zip").closed)
    }

    @Test
    fun `the file is closed even when the backup fails`() {
        service.failure = IOException("disk full")

        viewModel.onBackupDestinationChosen("content://files/backup.zip")

        assertTrue(files.written.getValue("content://files/backup.zip").closed)
    }

    @Test
    fun `a backup that cannot be written is reported, and can be tried again`() {
        service.failure = IOException("disk full")

        viewModel.onBackupDestinationChosen("content://files/backup.zip")

        assertEquals(BackupUiState(result = BackupResult.BackupFailed), state)

        service.failure = null
        viewModel.onBackupDestinationChosen("content://files/backup.zip")

        assertTrue(state.result is BackupResult.BackedUp)
    }

    @Test
    fun `a place that cannot be opened is reported as a failed backup`() {
        files.openFailure = IOException("permission revoked")

        viewModel.onBackupDestinationChosen("content://files/backup.zip")

        assertEquals(BackupUiState(result = BackupResult.BackupFailed), state)
        assertEquals(0, service.exports)
    }

    // --- Restoring ---

    @Test
    fun `a restore reads the chosen file and reports what it did`() {
        files.contents["content://files/backup.zip"] = "the backup".toByteArray()
        service.restoreSummary = RestoreSummary(restored = 3, alreadyPresent = 2, missingPhotos = 1, rejected = 0)

        viewModel.onRestoreSourceChosen("content://files/backup.zip")

        assertEquals(listOf("the backup"), service.restoredFrom)
        assertEquals(BackupUiState(result = BackupResult.Restored(service.restoreSummary)), state)
    }

    @Test
    fun `backing out of the restore picker does nothing`() {
        viewModel.onRestoreSourceChosen(null)

        assertTrue(service.restoredFrom.isEmpty())
        assertEquals(BackupUiState(), state)
    }

    @Test
    fun `the file is closed after a restore, even when it fails`() {
        files.contents["content://files/ok.zip"] = byteArrayOf(1)
        files.contents["content://files/bad.zip"] = byteArrayOf(2)

        viewModel.onRestoreSourceChosen("content://files/ok.zip")
        service.failure = InvalidBackupException("not a zip")
        viewModel.onRestoreSourceChosen("content://files/bad.zip")

        assertTrue(files.read.getValue("content://files/ok.zip").closed)
        assertTrue(files.read.getValue("content://files/bad.zip").closed)
    }

    @Test
    fun `a file that is not a backup is reported as such`() {
        files.contents["content://files/holiday.jpg"] = byteArrayOf(1)
        service.failure = InvalidBackupException("not a zip")

        viewModel.onRestoreSourceChosen("content://files/holiday.jpg")

        assertEquals(BackupUiState(result = BackupResult.NotABackup), state)
    }

    @Test
    fun `a file that cannot be read is reported as a failed restore`() {
        files.contents["content://files/backup.zip"] = byteArrayOf(1)
        service.failure = IOException("card removed")

        viewModel.onRestoreSourceChosen("content://files/backup.zip")

        assertEquals(BackupUiState(result = BackupResult.RestoreFailed), state)
    }

    @Test
    fun `a file that cannot be opened is reported as a failed restore`() {
        files.openFailure = IOException("gone")

        viewModel.onRestoreSourceChosen("content://files/backup.zip")

        assertEquals(BackupUiState(result = BackupResult.RestoreFailed), state)
    }

    // --- Both ---

    @Test
    fun `the screen is told work is under way, and again when it is over`() {
        service.gate = CompletableDeferred()

        viewModel.onBackupDestinationChosen("content://files/backup.zip")

        assertTrue(state.isWorking)
        assertNull(state.result)

        service.gate?.complete(Unit)

        assertFalse(state.isWorking)
        assertTrue(state.result is BackupResult.BackedUp)
    }

    @Test
    fun `a second request while one is under way is ignored`() {
        service.gate = CompletableDeferred()
        files.contents["content://files/backup.zip"] = byteArrayOf(1)

        viewModel.onBackupDestinationChosen("content://files/first.zip")
        viewModel.onBackupDestinationChosen("content://files/second.zip")
        viewModel.onRestoreSourceChosen("content://files/backup.zip")
        service.gate?.complete(Unit)

        assertEquals(setOf("content://files/first.zip"), files.written.keys)
        assertTrue(files.read.isEmpty())
        assertEquals(1, service.exports)
    }

    @Test
    fun `an old result is cleared when the next request starts`() {
        viewModel.onBackupDestinationChosen("content://files/one.zip")
        service.gate = CompletableDeferred()

        viewModel.onBackupDestinationChosen("content://files/two.zip")

        assertNull(state.result)
        assertTrue(state.isWorking)
    }

    @Test
    fun `once the result has been shown it is gone`() {
        viewModel.onBackupDestinationChosen("content://files/backup.zip")

        viewModel.onResultShown()

        assertEquals(BackupUiState(), state)
    }
}
