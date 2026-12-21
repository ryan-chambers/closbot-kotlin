package com.ryanthink.closbotkt.data.backup

import com.ryanthink.closbotkt.data.notes.NewWineNote
import com.ryanthink.closbotkt.data.notes.PhotoStorage
import com.ryanthink.closbotkt.data.notes.WineNote
import com.ryanthink.closbotkt.data.notes.WineNoteRepository
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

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

    override suspend fun export(output: OutputStream): ExportSummary {
        val allNotes: List<WineNote> = notes.observeNotes().first()
        val notesJson = Json.encodeToString(allNotes)

        withContext(Dispatchers.IO) {
            output.bufferedWriter().use { it.write(notesJson) }
        }

        return ExportSummary(notes = allNotes.size, photos = 0, missingPhotos = 0)
    }

    override suspend fun restore(input: InputStream): RestoreSummary {
        withContext(Dispatchers.IO) {
            input.reader().use {
                val notesJson = it.readText()
                val allNotes = Json.decodeFromString<List<WineNote>>(notesJson)
                allNotes.forEach { note ->
                    val newNote =
                        NewWineNote(
                            photoFileName = note.photoFileName,
                            details = note.details,
                            labels = note.labels,
                        )
                    notes.restoreNote(newNote, note.createdAt)
                }
            }
        }

        return RestoreSummary(restored = 0, missingPhotos = 0, rejected = 0, alreadyPresent = 0)
    }
}
