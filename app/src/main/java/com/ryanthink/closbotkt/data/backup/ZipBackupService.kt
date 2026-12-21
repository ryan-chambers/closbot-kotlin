package com.ryanthink.closbotkt.data.backup

import com.ryanthink.closbotkt.data.notes.PhotoStorage
import com.ryanthink.closbotkt.data.notes.WineNoteRepository
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject

/**
 * [BackupService] that writes and reads the zip described on [BackupService].
 *
 * Hints:
 * - `java.util.zip.ZipOutputStream` and `ZipInputStream` are enough; a [ZipInputStream] is read one entry after the
 *   next, which is why `notes.json` comes first.
 * - `kotlinx.serialization` is already in the project: a small `@Serializable` class for the file, and
 *   `Json.decodeFromString` throwing is how to tell a damaged `notes.json`.
 * - Do the file work in `withContext(Dispatchers.IO)`.
 * - `WineNoteRepository.observeNotes().first()` is every note; `PhotoStorage.fileFor` finds a photo on disk.
 * - Restore needs two new pieces first, each with its own tests: `PhotoStorage.copyInAs` and
 *   `WineNoteRepository.restoreNote`.
 */
class ZipBackupService
@Inject
constructor(
    private val notes: WineNoteRepository,
    private val photos: PhotoStorage,
) : BackupService {

    override suspend fun export(output: OutputStream): ExportSummary = TODO("write notes.json, then each photo")

    override suspend fun restore(input: InputStream): RestoreSummary = TODO("read notes.json, then the photos")
}
