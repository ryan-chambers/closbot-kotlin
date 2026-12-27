package com.ryanthink.closbotkt.data.backup

import com.ryanthink.closbotkt.data.notes.FakeWineNoteDao
import com.ryanthink.closbotkt.data.notes.FixedClock
import com.ryanthink.closbotkt.data.notes.PhotoStorage
import com.ryanthink.closbotkt.data.notes.RoomWineNoteRepository
import com.ryanthink.closbotkt.data.notes.WineNote
import com.ryanthink.closbotkt.data.notes.WineNoteEntity
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Specifies [ZipBackupService]: every note and photo out of the app into one zip, and back in again. See
 * [BackupService] for the file's format.
 *
 * Each test builds a "device": a notes database, a photo folder and a service, like the app has. A backup is made on
 * one device and restored on another to see that it is complete.
 */
class ZipBackupServiceTest {

    @get:Rule val temporaryFolder = TemporaryFolder()

    private val clock = FixedClock(Instant.parse("2026-06-01T00:00:00Z"))

    /** A notes database, a photo folder and a service, like the app has. */
    private inner class Device(name: String) {
        val dao = FakeWineNoteDao()
        val folder: File = temporaryFolder.newFolder(name)
        val photos = PhotoStorage(File(folder, "photos"))
        private val repository = RoomWineNoteRepository(dao, clock, photos)
        val service = ZipBackupService(repository, photos)

        /** Puts a note straight into the database (and its photo on disk, unless [photo] is null). */
        suspend fun seed(
            details: String = "Chablis",
            labels: List<String> = emptyList(),
            createdAt: String = "2026-03-01T12:00:00Z",
            photo: ByteArray? = byteArrayOf(1, 2, 3),
        ): WineNote {
            val fileName = if (photo != null) photos.copyIn(photo.inputStream()) else "no-photo-${UUID.randomUUID()}"
            val id = dao.insert(WineNoteEntity(0, fileName, details, labels, Instant.parse(createdAt)))
            return WineNote(id, fileName, details, labels, Instant.parse(createdAt))
        }

        /** Every note, newest first. */
        suspend fun notes(): List<WineNote> = repository.observeNotes().first()

        fun photoBytes(photoFileName: String): ByteArray? =
            photos.fileFor(photoFileName).takeIf { it.exists() }?.readBytes()

        /** Every file under this device's folder, to see that nothing was written where it should not be. */
        fun allFiles(): List<String> = folder.walkTopDown().filter { it.isFile }.map { it.name }.toList()

        suspend fun export(): Pair<ByteArray, ExportSummary> {
            val bytes = ByteArrayOutputStream()
            val summary = service.export(bytes)
            return bytes.toByteArray() to summary
        }
    }

    private val device by lazy { Device("device") }

    // --- Helpers for reading and building zips ---

    private fun entriesOf(zip: ByteArray): List<Pair<String, ByteArray>> {
        val entries = mutableListOf<Pair<String, ByteArray>>()
        ZipInputStream(ByteArrayInputStream(zip)).use { input ->
            generateSequence { input.nextEntry }.forEach { entries += it.name to input.readBytes() }
        }
        return entries
    }

    private fun notesJsonOf(zip: ByteArray): JsonObject =
        Json.parseToJsonElement(String(entriesOf(zip).first { it.first == "notes.json" }.second)).jsonObject

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            entries.forEach { (name, data) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun noteJson(
        photoFileName: String,
        details: String = "Chablis",
        labels: List<String> = emptyList(),
        createdAt: String = "2026-03-01T12:00:00Z",
    ): String =
        JsonObject(
                mapOf(
                    "photoFileName" to JsonPrimitive(photoFileName),
                    "details" to JsonPrimitive(details),
                    "labels" to JsonArray(labels.map(::JsonPrimitive)),
                    "createdAt" to JsonPrimitive(createdAt),
                )
            )
            .toString()

    private fun notesJson(vararg notes: String, format: Int = 1): Pair<String, ByteArray> =
        "notes.json" to """{"format":$format,"notes":[${notes.joinToString(",")}]}""".toByteArray()

    private suspend fun Device.restore(zip: ByteArray): RestoreSummary = service.restore(ByteArrayInputStream(zip))

    /** The backup is refused, and nothing in the app has changed. */
    private suspend fun Device.assertRefused(zip: ByteArray): InvalidBackupException {
        val error = assertThrows(InvalidBackupException::class.java) { kotlinx.coroutines.runBlocking { restore(zip) } }
        assertTrue("No notes should have been added", notes().isEmpty())
        assertTrue("No files should have been written", allFiles().isEmpty())
        return error
    }

    // --- Making a backup ---

    @Test
    fun `notes_json is the first entry, and says which format it is`() = runTest {
        device.seed()

        val (zip, _) = device.export()

        assertEquals("notes.json", entriesOf(zip).first().first)
        assertEquals(1, notesJsonOf(zip).getValue("format").jsonPrimitive.int)
    }

    @Test
    fun `every note's details, labels and time are in notes_json`() = runTest {
        // Quotes, a new line, accents and an emoji, to be sure none of it is mangled on the way through.
        val details = "Chablis \"Les Clos\"\nTart, steely — très bien 🍷"
        val note =
            device.seed(
                details = details,
                labels = listOf("white", "Burgundy, 2019"),
                createdAt = "2026-03-01T12:34:56Z",
            )

        val (zip, _) = device.export()

        val saved = notesJsonOf(zip).getValue("notes").jsonArray.single().jsonObject
        assertEquals(note.photoFileName, saved.getValue("photoFileName").jsonPrimitive.content)
        assertEquals(details, saved.getValue("details").jsonPrimitive.content)
        assertEquals(
            listOf("white", "Burgundy, 2019"),
            saved.getValue("labels").jsonArray.map { it.jsonPrimitive.content },
        )
        assertEquals("2026-03-01T12:34:56Z", saved.getValue("createdAt").jsonPrimitive.content)
    }

    @Test
    fun `notes are listed oldest first`() = runTest {
        device.seed(details = "second", createdAt = "2026-03-02T00:00:00Z")
        device.seed(details = "third", createdAt = "2026-03-03T00:00:00Z")
        device.seed(details = "first", createdAt = "2026-03-01T00:00:00Z")

        val (zip, _) = device.export()

        val details =
            notesJsonOf(zip).getValue("notes").jsonArray.map { it.jsonObject.getValue("details").jsonPrimitive.content }
        assertEquals(listOf("first", "second", "third"), details)
    }

    @Test
    fun `each photo is stored under photos with its bytes unchanged`() = runTest {
        val bytes = ByteArray(256) { it.toByte() } // every byte value, so nothing is treated as text
        val note = device.seed(photo = bytes)

        val (zip, _) = device.export()

        val photo = entriesOf(zip).single { it.first == "photos/${note.photoFileName}" }
        assertArrayEquals(bytes, photo.second)
    }

    @Test
    fun `a note whose photo file is missing is still exported`() = runTest {
        val withPhoto = device.seed(details = "has a photo")
        val withoutPhoto = device.seed(details = "no photo", photo = null)

        val (zip, summary) = device.export()

        val names =
            notesJsonOf(zip).getValue("notes").jsonArray.map {
                it.jsonObject.getValue("photoFileName").jsonPrimitive.content
            }
        assertEquals(setOf(withPhoto.photoFileName, withoutPhoto.photoFileName), names.toSet())
        assertEquals(listOf("notes.json", "photos/${withPhoto.photoFileName}"), entriesOf(zip).map { it.first })
        assertEquals(ExportSummary(notes = 2, photos = 1, missingPhotos = 1), summary)
    }

    @Test
    fun `with no notes the backup is valid and empty`() = runTest {
        val (zip, summary) = device.export()

        assertEquals(0, notesJsonOf(zip).getValue("notes").jsonArray.size)
        assertEquals(listOf("notes.json"), entriesOf(zip).map { it.first })
        assertEquals(ExportSummary(0, 0, 0), summary)
    }

    @Test
    fun `the summary counts the notes and photos`() = runTest {
        repeat(5) { device.seed(details = "note $it") }

        val (_, summary) = device.export()

        assertEquals(ExportSummary(notes = 5, photos = 5, missingPhotos = 0), summary)
    }

    @Test
    fun `the output stream is closed`() = runTest {
        var closed = false
        val output =
            object : ByteArrayOutputStream() {
                override fun close() {
                    closed = true
                    super.close()
                }
            }

        device.service.export(output)

        assertTrue(closed)
    }

    @Test
    fun `a failing output stream passes the error on`() = runTest {
        device.seed()
        val failing =
            object : OutputStream() {
                override fun write(b: Int): Unit = throw IOException("disk full")
            }

        val error =
            assertThrows(IOException::class.java) { kotlinx.coroutines.runBlocking { device.service.export(failing) } }

        assertEquals("disk full", error.message)
    }

    @Test
    fun `making a backup changes nothing in the app`() = runTest {
        val note = device.seed(photo = byteArrayOf(9, 8, 7))

        device.export()

        assertEquals(listOf(note), device.notes())
        assertArrayEquals(byteArrayOf(9, 8, 7), device.photoBytes(note.photoFileName))
    }

    // --- Restoring a backup ---

    @Test
    fun `a backup made on one device restores all its notes and photos on another`() = runTest {
        val original = Device("original")
        val first =
            original.seed(
                details = "Chablis \"Les Clos\" 🍷",
                labels = listOf("white"),
                photo = ByteArray(300) { it.toByte() },
            )
        val second = original.seed(details = "Pommard", createdAt = "2026-04-01T08:00:00Z", photo = byteArrayOf(5, 6))
        val (zip, _) = original.export()
        val fresh = Device("fresh")

        val summary = fresh.restore(zip)

        assertEquals(RestoreSummary(restored = 2, alreadyPresent = 0, missingPhotos = 0, rejected = 0), summary)
        // Ids are the database's own, so they are left out of the comparison.
        fun WineNote.withoutId() = copy(id = 0)
        assertEquals(listOf(second.withoutId(), first.withoutId()), fresh.notes().map { it.withoutId() })
        assertArrayEquals(ByteArray(300) { it.toByte() }, fresh.photoBytes(first.photoFileName))
        assertArrayEquals(byteArrayOf(5, 6), fresh.photoBytes(second.photoFileName))
    }

    @Test
    fun `restored notes keep the time they were made, not the time of the restore`() = runTest {
        val zip = zipOf(notesJson(noteJson("a", createdAt = "2024-01-15T10:20:30Z")), "photos/a" to byteArrayOf(1))

        device.restore(zip)

        assertEquals(Instant.parse("2024-01-15T10:20:30Z"), device.notes().single().createdAt)
    }

    @Test
    fun `notes the app already has are left as they are, and the rest are added`() = runTest {
        val existing = device.seed(details = "edited since the backup", photo = byteArrayOf(1))
        val zip =
            zipOf(
                notesJson(
                    noteJson(existing.photoFileName, details = "as it was in the backup"),
                    noteJson("new-one", details = "only in the backup"),
                ),
                "photos/${existing.photoFileName}" to byteArrayOf(99),
                "photos/new-one" to byteArrayOf(2),
            )

        val summary = device.restore(zip)

        assertEquals(RestoreSummary(restored = 1, alreadyPresent = 1, missingPhotos = 0, rejected = 0), summary)
        assertEquals(setOf("edited since the backup", "only in the backup"), device.notes().map { it.details }.toSet())
        assertArrayEquals(
            "An existing photo must not be replaced",
            byteArrayOf(1),
            device.photoBytes(existing.photoFileName),
        )
        assertArrayEquals(byteArrayOf(2), device.photoBytes("new-one"))
    }

    // Android's Auto Backup brings back the database but not the photos (see data_extraction_rules.xml).

    @Test
    fun `notes that are here without their photos get them back, and are otherwise left alone`() = runTest {
        val original = device.seed(details = "as backed up", photo = byteArrayOf(4, 5, 6))
        val (zip, _) = device.export()
        device.photos.delete(original.photoFileName)

        val summary = device.restore(zip)

        assertEquals(RestoreSummary(restored = 0, alreadyPresent = 1, 0, 0, recoveredPhotos = 1), summary)
        assertArrayEquals(byteArrayOf(4, 5, 6), device.photoBytes(original.photoFileName))
        assertEquals(listOf(original), device.notes())
    }

    @Test
    fun `a photo missing from both the app and the backup is not counted as recovered`() = runTest {
        val note = device.seed(photo = null)

        val summary = device.restore(zipOf(notesJson(noteJson(note.photoFileName))))

        assertEquals(RestoreSummary(restored = 0, alreadyPresent = 1, 0, 0, recoveredPhotos = 0), summary)
        assertNull(device.photoBytes(note.photoFileName))
    }

    @Test
    fun `restoring the same backup again adds nothing`() = runTest {
        val zip =
            zipOf(notesJson(noteJson("a"), noteJson("b")), "photos/a" to byteArrayOf(1), "photos/b" to byteArrayOf(2))
        device.restore(zip)

        val again = device.restore(zip)

        assertEquals(RestoreSummary(restored = 0, alreadyPresent = 2, missingPhotos = 0, rejected = 0), again)
        assertEquals(2, device.notes().size)
    }

    @Test
    fun `two notes with the same photo in one backup are restored once`() = runTest {
        val zip =
            zipOf(
                notesJson(noteJson("a", details = "one"), noteJson("a", details = "two")),
                "photos/a" to byteArrayOf(1),
            )

        val summary = device.restore(zip)

        assertEquals(RestoreSummary(restored = 1, alreadyPresent = 1, missingPhotos = 0, rejected = 0), summary)
        assertEquals(1, device.notes().size)
    }

    @Test
    fun `a note whose photo is not in the backup is still restored, and counted`() = runTest {
        val zip =
            zipOf(
                notesJson(noteJson("has-photo"), noteJson("no-photo", details = "words only")),
                "photos/has-photo" to byteArrayOf(1),
            )

        val summary = device.restore(zip)

        assertEquals(RestoreSummary(restored = 2, alreadyPresent = 0, missingPhotos = 1, rejected = 0), summary)
        assertEquals("words only", device.notes().single { it.photoFileName == "no-photo" }.details)
        assertNull(device.photoBytes("no-photo"))
    }

    @Test
    fun `photos that no note refers to are not restored`() = runTest {
        val zip = zipOf(notesJson(noteJson("a")), "photos/a" to byteArrayOf(1), "photos/stray" to byteArrayOf(2))

        device.restore(zip)

        assertNull(device.photoBytes("stray"))
        assertEquals(listOf("a"), device.allFiles())
    }

    @Test
    fun `a photo name that would leave the photo folder is rejected, and the rest is restored`() = runTest {
        val zip =
            zipOf(
                notesJson(
                    noteJson("../evil"),
                    noteJson("sub/evil"),
                    noteJson("..\\evil"),
                    noteJson(".."),
                    noteJson(""),
                    noteJson("good"),
                ),
                "photos/../evil" to byteArrayOf(6),
                "photos/sub/evil" to byteArrayOf(6),
                "photos/good" to byteArrayOf(1),
            )

        val summary = device.restore(zip)

        assertEquals(RestoreSummary(restored = 1, alreadyPresent = 0, missingPhotos = 0, rejected = 5), summary)
        assertEquals(listOf("good"), device.notes().map { it.photoFileName })
        assertEquals("Only the good photo may have been written", listOf("good"), device.allFiles())
    }

    @Test
    fun `an empty backup restores nothing`() = runTest {
        val summary = device.restore(zipOf(notesJson()))

        assertEquals(RestoreSummary(0, 0, 0, 0), summary)
        assertTrue(device.notes().isEmpty())
    }

    @Test
    fun `something that is not a zip is refused`() = runTest {
        device.assertRefused("this is not a backup".toByteArray())
    }

    @Test
    fun `a zip with no notes_json is refused`() = runTest {
        device.assertRefused(zipOf("photos/a" to byteArrayOf(1), "readme.txt" to "hello".toByteArray()))
    }

    @Test
    fun `a zip that does not start with notes_json is refused`() = runTest {
        // The notes have to come first, so that a restore knows about them before the photos stream past.
        device.assertRefused(zipOf("photos/a" to byteArrayOf(1), notesJson(noteJson("a"))))
    }

    @Test
    fun `notes_json that is damaged is refused`() = runTest {
        device.assertRefused(zipOf("notes.json" to """{"format":1,"notes":[{"photoFileName":"a",""".toByteArray()))
    }

    @Test
    fun `notes_json with notes that are missing fields is refused`() = runTest {
        device.assertRefused(
            zipOf("notes.json" to """{"format":1,"notes":[{"details":"no photo name"}]}""".toByteArray())
        )
    }

    @Test
    fun `a backup made by a newer version of the app is refused, and says so`() = runTest {
        val error = device.assertRefused(zipOf(notesJson(noteJson("a"), format = 2), "photos/a" to byteArrayOf(1)))

        assertTrue(error.message, error.message!!.contains("newer", ignoreCase = true))
    }

    @Test
    fun `the input stream is closed`() = runTest {
        var closed = false
        val input =
            object : ByteArrayInputStream(zipOf(notesJson())) {
                override fun close() {
                    closed = true
                    super.close()
                }
            }

        device.service.restore(input)

        assertTrue(closed)
    }

    @Test
    fun `an input stream that fails passes the error on`() = runTest {
        val failing =
            object : InputStream() {
                override fun read(): Int = throw IOException("card removed")
            }

        val error =
            assertThrows(Throwable::class.java) { kotlinx.coroutines.runBlocking { device.service.restore(failing) } }

        // Whether it is reported as an unreadable file or as the failure underneath, it must not be a crash or a
        // success.
        assertTrue(error is IOException || error is InvalidBackupException)
        assertFalse(device.notes().isNotEmpty())
    }
}
