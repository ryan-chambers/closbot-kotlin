package com.ryanthink.closbotkt.data.backup

import com.ryanthink.closbotkt.data.notes.NewWineNote
import com.ryanthink.closbotkt.data.notes.PhotoStorage
import com.ryanthink.closbotkt.data.notes.WineNoteRepository
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
        val backup = BackupFile(format = FORMAT, notes = allNotes)
        val notesJson = Json.encodeToString(backup)
        var foundPhotos = 0
        var missingPhotos = 0

        withContext(Dispatchers.IO) {
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry(NOTES_JSON))
                zip.write(notesJson.toByteArray())
                zip.closeEntry()

                allNotes.forEach { note ->
                    val file = photos.fileFor(note.photoFileName)
                    if (file.exists()) {
                        foundPhotos++
                        zip.putNextEntry(ZipEntry("$PHOTOS_PREFIX${note.photoFileName}"))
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

    override suspend fun restore(input: InputStream): RestoreSummary =
        withContext(Dispatchers.IO) {
            ZipInputStream(input).use { zip ->
                val backup = readBackupFile(zip)
                val alreadyHave = notes.observeNotes().first().map { it.photoFileName }.toSet()

                // Sort the notes in the file out before anything is changed. `waiting` holds the new notes that have
                // not been restored yet, by photo name: a note is added when its photo arrives, so a failure half-way
                // leaves only whole notes, and restoring again finishes the job.
                var alreadyPresent = 0
                var rejected = 0
                val waiting = LinkedHashMap<String, BackupNote>()
                // Notes the app has whose photo file is gone, for example after Android's Auto Backup.
                val lostPhotos = mutableSetOf<String>()
                for (note in backup.notes) {
                    val name = note.photoFileName
                    when {
                        !PhotoStorage.isPlainFileName(name) -> {
                            Timber.w("Rejecting note with unsafe photo name: $name")
                            rejected++
                        }
                        name in alreadyHave -> {
                            alreadyPresent++
                            if (!photos.fileFor(name).exists()) lostPhotos += name
                        }
                        name in waiting -> alreadyPresent++
                        else -> waiting[name] = note
                    }
                }

                var restored = 0
                var recoveredPhotos = 0
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!entry.name.startsWith(PHOTOS_PREFIX)) continue
                    val name = entry.name.removePrefix(PHOTOS_PREFIX)
                    // copyInAs closes what it is given, and that must not close the whole zip.
                    if (lostPhotos.remove(name)) {
                        photos.copyInAs(name, UnclosableInputStream(zip))
                        recoveredPhotos++
                        continue
                    }
                    // Photos nobody refers to (or whose note and photo we have) are skipped; the zip moves on by
                    // itself.
                    val note = waiting.remove(name) ?: continue
                    photos.copyInAs(name, UnclosableInputStream(zip))
                    notes.restoreNote(note.toNewWineNote(), note.createdAt)
                    restored++
                }

                // What is left never had a photo in the zip. The words are still worth keeping.
                val missingPhotos = waiting.size
                for (note in waiting.values) {
                    notes.restoreNote(note.toNewWineNote(), note.createdAt)
                    restored++
                }

                RestoreSummary(
                    restored = restored,
                    alreadyPresent = alreadyPresent,
                    missingPhotos = missingPhotos,
                    rejected = rejected,
                    recoveredPhotos = recoveredPhotos,
                )
            }
        }

    /**
     * Reads and checks `notes.json`, the first entry. Throws [InvalidBackupException] if it is not a backup we read.
     */
    private fun readBackupFile(zip: ZipInputStream): BackupFile {
        val text =
            try {
                val first = zip.nextEntry ?: throw InvalidBackupException("This is not a backup file (not a zip)")
                if (first.name != NOTES_JSON) {
                    throw InvalidBackupException("This is not a backup file: $NOTES_JSON must be the first entry")
                }
                zip.readBytes().decodeToString()
            } catch (e: ZipException) {
                throw InvalidBackupException("The backup file is damaged", e)
            }

        try {
            // The version is checked on its own first: a newer file may have a layout that this one can't decode.
            val format = Json.parseToJsonElement(text).jsonObject["format"]?.jsonPrimitive?.intOrNull
            if (format != null && format > FORMAT) {
                throw InvalidBackupException(
                    "This backup was made by a newer version of the app (format $format). Please update the app."
                )
            }
            return Json.decodeFromString<BackupFile>(text)
        } catch (e: SerializationException) {
            throw InvalidBackupException("The backup file is damaged", e)
        } catch (e: IllegalArgumentException) {
            throw InvalidBackupException("The backup file is damaged", e)
        }
    }

    private fun BackupNote.toNewWineNote() = NewWineNote(photoFileName, details, labels)

    /** Passes everything through except `close()`, so a [ZipInputStream] can be lent to code that closes its source. */
    private class UnclosableInputStream(stream: InputStream) : FilterInputStream(stream) {
        override fun close() = Unit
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

private const val NOTES_JSON = "notes.json"
private const val PHOTOS_PREFIX = "photos/"

/** The layout of `notes.json` this app writes, and the newest it can read. */
private const val FORMAT = 1
