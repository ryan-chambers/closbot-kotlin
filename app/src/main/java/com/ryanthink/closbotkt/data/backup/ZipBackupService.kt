package com.ryanthink.closbotkt.data.backup

import com.ryanthink.closbotkt.data.notes.NewWineNote
import com.ryanthink.closbotkt.data.notes.PhotoStorage
import com.ryanthink.closbotkt.data.notes.WineNoteRepository
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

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
        // 1. Read the notes and turn them into the file's JSON (this part is done).
        val allNotes: List<BackupNote> =
            notes.observeNotes().first().map {
                BackupNote(
                    photoFileName = it.photoFileName,
                    details = it.details,
                    labels = it.labels,
                    createdAt = it.createdAt,
                )
            }
        // TODO: the file is `{"format": 1, "notes": [...]}`, not just the list. That needs a @Serializable class with
        //  both fields (the BackupFile in WineNote.kt is private to that file, so move it next to this service).
        val notesJson = Json.encodeToString(allNotes)

        // 2. Write the zip. Everything blocking goes on the IO dispatcher.
        withContext(Dispatchers.IO) {
            // `use` closes the zip, and with it `output`: the spec says the output must end up closed. Closing is also
            // what writes the zip's table of contents; without it the file is not a valid zip.
            ZipOutputStream(output).use { zip ->
                // 2a. notes.json FIRST:
                //     zip.putNextEntry(ZipEntry("notes.json")); zip.write(notesJson.toByteArray()); zip.closeEntry()
                //     (write bytes, not through a Writer that you then close)

                // 2b. Then one entry per note:
                //     val file = photos.fileFor(note.photoFileName)
                //     - if the file does not exist: count it as missing and carry on (the note is still in notes.json)
                //     - otherwise: putNextEntry(ZipEntry("photos/${note.photoFileName}")),
                //       file.inputStream().use { it.copyTo(zip) }, closeEntry(), and count the photo.
                //     Don't read the photo into memory with readBytes(): photos are camera sized and there can be
                //     hundreds; copyTo streams it.
            }
        }

        // 3. Report what was written. IOExceptions (disk full, the user's file went away) are left to propagate.
        return ExportSummary(notes = allNotes.size, photos = 0, missingPhotos = 0)
    }

    override suspend fun restore(input: InputStream): RestoreSummary {
        withContext(Dispatchers.IO) {
            // Same rules apply: use the zip stream once, and don't close anything that wraps it early.
            ZipInputStream(input).use { zip ->
                // 1. The first entry must be notes.json. `zip.nextEntry` null or another name -> InvalidBackupException
                //    (this also covers "not a zip at all": a non-zip stream gives a null first entry).

                // 2. Read its text with `zip.readBytes().decodeToString()` (reads to the end of THIS entry only, and
                //    don't `use` a reader on it). Decode it; a SerializationException / IllegalArgumentException
                //    -> InvalidBackupException. If `format` is bigger than 1 -> InvalidBackupException mentioning
                //    "newer". Nothing is changed in the app until the file has passed these checks.

                // 3. Work out which notes are new: a note whose photoFileName is already in
                //    `notes.observeNotes().first()` is "alreadyPresent" and is left alone. A photoFileName that is not a
                //    plain file name (empty, ".", "..", contains '/' or '\') is "rejected": skip it completely.

                // 4. Photos: loop `while (true) { val entry = zip.nextEntry ?: break; ... }`. For an entry named
                //    "photos/<name>" that belongs to a NEW, accepted note, call photos.copyInAs(name, zip).
                //    Careful: copyInAs closes the stream it is given, which would close the whole zip. Pass it a
                //    wrapper whose close() does nothing (a `FilterInputStream` subclass), or copy the entry yourself.
                //    Other entries are ignored.

                // 5. Insert the new notes with notes.restoreNote(NewWineNote(...), createdAt) (this is done below, in
                //    its simplest form), counting those whose photo never turned up in the zip as "missingPhotos".
                val notesJson = zip.reader().readText()
                val allNotes = Json.decodeFromString<List<BackupNote>>(notesJson)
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

        // 6. Report the four counts.
        return RestoreSummary(restored = 0, missingPhotos = 0, rejected = 0, alreadyPresent = 0)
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
