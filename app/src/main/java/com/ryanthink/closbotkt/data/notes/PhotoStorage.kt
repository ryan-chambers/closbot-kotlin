package com.ryanthink.closbotkt.data.notes

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.util.UUID

/**
 * Where note photos live on disk. A note stores only the file name ([WineNote.photoFileName]), so the directory can
 * move without touching the database.
 */
class PhotoStorage(private val directory: File) {

    fun fileFor(photoFileName: String): File = File(directory, photoFileName)

    /**
     * Copies [source] into the photo directory under a new unique name, closes it, and returns the name. A failed copy
     * leaves no partial file behind.
     *
     * The name has no extension: the app never trusts it to say what the bytes are, and the image loader works that out
     * from the content.
     *
     * @throws IOException if [source] can't be read or the photo can't be written
     */
    fun copyIn(source: InputStream): String {
        val fileName = UUID.randomUUID().toString()
        copyInAs(fileName, source)
        return fileName
    }

    /**
     * Copies [source] into the photo directory under [fileName], closes it, and replaces any photo already stored under
     * that name. Used to put a photo back under the name its note already has, when restoring a backup.
     *
     * A failed copy leaves no partial file behind.
     *
     * @throws IllegalArgumentException if [fileName] is not a plain file name: it must not be empty, `.` or `..`, or
     *   contain a `/` or a `\`, so a name can never lead outside the photo directory. Nothing is written or closed.
     * @throws IOException if [source] can't be read or the photo can't be written
     */
    fun copyInAs(fileName: String, source: InputStream) {
        // TODO share this logic when importing
        if (fileName.isBlank()) {
            throw IllegalArgumentException("Empty file name")
        }
        val trimmed = fileName.trim()
        if (fileName != trimmed) {
            throw IllegalArgumentException("File name contains extra whitespace")
        }
        if (trimmed == "." || fileName == "..") {
            throw IllegalArgumentException("File name must not be directory")
        }
        if (trimmed.contains('\\') || trimmed.contains('/')) {
            throw IllegalArgumentException("File name must not contain folder")
        }
        directory.mkdirs()
        val file = fileFor(fileName)
        try {
            source.use { input -> file.outputStream().use { output -> input.copyTo(output) } }
        } catch (e: IOException) {
            file.delete()
            throw e
        }
    }

    /**
     * Deletes the photo. Does nothing if there is no such photo, so repeating a delete is safe.
     *
     * @throws IOException if the photo exists but can't be deleted
     */
    fun delete(photoFileName: String) {
        val file = fileFor(photoFileName)
        Files.deleteIfExists(file.toPath())
    }
}
