package com.ryanthink.closbotkt.data.backup

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Copies every note and photo out of the app into one file, and back in again. The notes and photos live in the app's
 * private storage, which is deleted when the app is uninstalled, so this is the way to keep them safe: the user saves
 * the file somewhere else (Drive, the Files app, a computer) and restores it after a reinstall or on a new phone.
 *
 * ## The file
 *
 * A zip file with these entries, in this order:
 * 1. `notes.json`, which is first so that a restore knows about the notes before the photos stream past:
 *    ```
 *    { "format": 1,
 *      "notes": [ { "photoFileName": "…", "details": "…", "labels": ["…"], "createdAt": "2026-03-01T12:00:00Z" } ] }
 *    ```
 *
 *    The notes are oldest first and `createdAt` is ISO-8601 (`Instant.toString()`). Ids are not saved: they belong to
 *    one database, and a restore gives the notes new ones.
 * 2. `photos/<photoFileName>` for each note, holding the photo's bytes exactly as stored.
 *
 * It is JSON and not a copy of the database file on purpose: it can be read whatever version the database is on, it
 * does not depend on SQLite's write-ahead log being flushed, and a person can open it and read their notes.
 */
interface BackupService {

    /**
     * Writes every note and photo to [output] as described above, then closes it.
     *
     * A note whose photo file is missing is still written (the words are worth keeping) and counted in
     * [ExportSummary.missingPhotos]. Nothing in the app changes.
     *
     * @throws IOException if [output] cannot be written to
     */
    suspend fun export(output: OutputStream): ExportSummary

    /**
     * Reads a backup from [input] and adds what the app does not already have, then closes it.
     *
     * Notes are told apart by their photo file name. A note the app already has is left exactly as it is (the user may
     * have edited it since), so restoring the same backup again adds nothing. If that note's photo file is gone,
     * though, the photo is put back: Android's Auto Backup restores the database without the photos, and this is how
     * they return. Restored notes keep their original `createdAt` and get new ids. A note whose photo is not in the
     * backup is still restored.
     *
     * A photo file name that is not a plain file name (it has a `/` or a `\`, or is `..`) is never used: the note is
     * skipped and counted in [RestoreSummary.rejected], so a doctored backup can't write outside the photo folder.
     *
     * If the photos cannot all be copied the error is passed on and the notes restored so far stay; restoring again
     * finishes the job, because those notes now count as already present.
     *
     * @throws InvalidBackupException if [input] is not a backup this app can read; nothing is changed
     * @throws IOException if [input] cannot be read or a photo cannot be written
     */
    suspend fun restore(input: InputStream): RestoreSummary
}

/** What [BackupService.export] wrote. */
data class ExportSummary(val notes: Int, val photos: Int, val missingPhotos: Int)

/** What [BackupService.restore] did. */
data class RestoreSummary(
    /** Notes added to the app. */
    val restored: Int,
    /** Notes in the backup that the app already had, which were left as they were. */
    val alreadyPresent: Int,
    /** Restored notes whose photo was not in the backup. */
    val missingPhotos: Int,
    /** Notes skipped because their photo file name was not a plain file name. */
    val rejected: Int,
    /** Photos put back for notes the app already had but whose photo file was gone. */
    val recoveredPhotos: Int = 0,
)

/** The file is not a backup, is damaged, or was made by a newer version of the app. */
class InvalidBackupException(message: String, cause: Throwable? = null) : Exception(message, cause)
