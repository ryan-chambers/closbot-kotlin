package com.ryanthink.closbotkt.data.backup

import com.ryanthink.closbotkt.data.notes.NewWineNote
import com.ryanthink.closbotkt.data.notes.PhotoStorage
import com.ryanthink.closbotkt.data.notes.WineNoteRepository
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import timber.log.Timber

/**
 * [BackupService] that writes and reads the zip described on [BackupService].
 *
 * How zip streams work, in short:
 * - A zip is a series of **entries**, each with a name (`notes.json`, `photos/abc`) and some bytes.
 * - [ZipOutputStream] wraps the real destination. To write an entry: `putNextEntry(ZipEntry(name))`, write the bytes
 *   (they go to whichever entry is open), then `closeEntry()`. Only one entry is open at a time.
 * - [ZipInputStream] wraps the real source. `nextEntry` moves to the next entry (null at the end), and reading from the
 *   stream gives that entry's bytes only, ending where the entry ends. It can only go forwards, which is why
 *   `notes.json` is first.
 * - Closing a zip stream closes the stream underneath it. So never wrap one in something that gets `use`d or closed
 *   half-way (a `bufferedWriter().use { }` on the zip would close the whole zip after the first entry). Do the `use`
 *   once, on the zip stream itself.
 *
 * Other hints:
 * - `kotlinx.serialization` is already in the project: a small `@Serializable` class for the file, and
 *   `Json.decodeFromString` throwing is how to tell a damaged `notes.json`.
 * - Do the file work in `withContext(Dispatchers.IO)`.
 * - `WineNoteRepository.observeNotes().first()` is every note; `PhotoStorage.fileFor` finds a photo on disk.
 */
class ZipBackupService
@Inject
constructor(
    private val notes: WineNoteRepository,
    private val photos: PhotoStorage,
) : BackupService {
    val notesJsonFileName = "notes.json"

    override suspend fun export(output: OutputStream): ExportSummary {
        val allNotes: List<BackupNote> =
            notes.observeNotes().first().reversed().map {
                BackupNote(
                    photoFileName = it.photoFileName,
                    details = it.details,
                    labels = it.labels,
                    createdAt = it.createdAt,
                )
            }
        val backup = BackupFile(format = 1, notes = allNotes)
        val notesJson = Json.encodeToString(backup)
        var foundPhotos = 0
        var missingPhotos = 0

        withContext(Dispatchers.IO) {
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry(notesJsonFileName))
                zip.write(notesJson.toByteArray())
                zip.closeEntry()

                allNotes.forEach { note ->
                    val file = photos.fileFor(note.photoFileName)
                    if (file.exists()) {
                        foundPhotos++
                        zip.putNextEntry(ZipEntry("photos/${note.photoFileName}"))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    } else {
                        missingPhotos++
                    }
                }
            }
        }

        return ExportSummary(notes = allNotes.size, photos = foundPhotos, missingPhotos = missingPhotos)
    }

    override suspend fun restore(input: InputStream): RestoreSummary {
        var alreadyPresent = 0
        var rejected = 0
        withContext(Dispatchers.IO) {
            ZipInputStream(input).use { zip ->
                val firstEntry = zip.nextEntry
                if (firstEntry.name != notesJsonFileName) {
                    throw InvalidBackupException("First entry was not notes.json")
                }

                val backupJson = zip.readBytes().decodeToString()
                var backupNotes: BackupFile?
                try {
                    backupNotes = Json.decodeFromString<BackupFile>(backupJson)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SerializationException) {
                    throw InvalidBackupException(e.message.orEmpty(), e)
                } catch (e: IllegalArgumentException) {
                    throw InvalidBackupException(e.message.orEmpty(), e)
                }

                if (backupNotes.format != 1) {
                    throw InvalidBackupException(
                        "This version of the app can only handle format = 1, please update to a newer version"
                    )
                }

                while (true) {
                    val entry = zip.nextEntry ?: break;
                    val name = entry.name
                    if (name.startsWith("photos/")) {

                    } else {
                        Timber.i("Rejecting zip entry with name $name")
                        rejected++
                    }
                }
                // 4. Photos: loop `while (true) { val entry = zip.nextEntry ?: break; ... }`. For an entry named
                //    "photos/<name>" that belongs to a NEW, accepted note, call photos.copyInAs(name, zip).
                //    Careful: copyInAs closes the stream it is given, which would close the whole zip. Pass it a
                //    wrapper whose close() does nothing (a `FilterInputStream` subclass), or copy the entry yourself.
                //    Other entries are ignored.

                // 5. Insert the new notes with notes.restoreNote(NewWineNote(...), createdAt) (this is done below, in
                //    its simplest form), counting those whose photo never turned up in the zip as "missingPhotos".

                val existingNotes: List<String> = notes.observeNotes().first().map { it.photoFileName }

                backupNotes.notes.forEach { note ->
                    if (existingNotes.contains(note.photoFileName)) {
                        alreadyPresent++
                    } else {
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
        }

        // 6. Report the four counts.
        return RestoreSummary(restored = 0, missingPhotos = 0, rejected = rejected, alreadyPresent = alreadyPresent)
    }
}

@Serializable
data class BackupNote(
    val photoFileName: String,
    val details: String,
    val labels: List<String>,
    val createdAt: Instant,
)

@Serializable private class BackupFile(val format: Int, val notes: List<BackupNote>)
