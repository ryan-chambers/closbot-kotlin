package com.ryanthink.closbotkt.data.notes

import java.io.File
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PhotoStorageTest {

    @get:Rule val temporaryFolder = TemporaryFolder()

    // A folder that doesn't exist yet, like the photo directory on first use.
    private val directory by lazy { File(temporaryFolder.root, "photos") }
    private val storage by lazy { PhotoStorage(directory) }

    @Test
    fun `fileFor puts the file name inside the photo directory`() {
        assertEquals(File(directory, "a"), storage.fileFor("a"))
    }

    @Test
    fun `copyIn writes the bytes to a file named by the result, creating the directory`() {
        val name = storage.copyIn(byteArrayOf(1, 2, 3).inputStream())

        assertEquals(listOf<Byte>(1, 2, 3), storage.fileFor(name).readBytes().toList())
    }

    @Test
    fun `each copy gets its own name`() {
        val first = storage.copyIn(byteArrayOf(1).inputStream())
        val second = storage.copyIn(byteArrayOf(1).inputStream())

        assertNotEquals(first, second)
    }

    @Test
    fun `a copy that fails leaves no partial file and passes the error on`() {
        val failing =
            object : InputStream() {
                override fun read(): Int = throw IOException("disk on fire")
            }

        try {
            storage.copyIn(failing)
            fail("expected an IOException")
        } catch (e: IOException) {
            assertEquals("disk on fire", e.message)
        }
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `copyIn closes the source`() {
        var closed = false
        val source =
            object : InputStream() {
                override fun read(): Int = -1

                override fun close() {
                    closed = true
                }
            }

        storage.copyIn(source)

        assertTrue(closed)
        assertFalse(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `delete removes stored file`() {
        val createdFile = storage.copyIn(byteArrayOf(1).inputStream())

        storage.delete(createdFile)

        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `delete only removes file specified`() {
        val file1 = storage.copyIn(byteArrayOf(1).inputStream())
        val file2 = storage.copyIn(byteArrayOf(1).inputStream())

        storage.delete(file1)

        assertEquals(1, directory.listFiles().orEmpty().size)
        val remainingFiles = directory.listFiles().orEmpty()
        assertFalse(remainingFiles.isEmpty())
        assertTrue(remainingFiles.get(0).name.contains(file2))
    }

    @Test
    fun `deleting file that does not exist does not throw exception`() {
        storage.delete("oops")
    }

    @Test
    fun `a photo that exists but cannot be deleted is reported`() {
        // A directory with something inside can't be deleted, which stands in for a file the system won't let go.
        val stuck = storage.fileFor("stuck")
        File(stuck, "inner").apply {
            parentFile.mkdirs()
            writeBytes(byteArrayOf(1))
        }

        assertThrows(IOException::class.java) { storage.delete("stuck") }
    }

    // --- Putting a photo back under a name it already has (restoring a backup) ---

    @Test
    fun `copyInAs writes the bytes under the given name, creating the directory`() {
        storage.copyInAs("restored-photo", byteArrayOf(4, 5, 6).inputStream())

        assertEquals(listOf<Byte>(4, 5, 6), storage.fileFor("restored-photo").readBytes().toList())
    }

    @Test
    fun `copyInAs replaces a photo that has the same name`() {
        storage.copyInAs("a", byteArrayOf(1).inputStream())

        storage.copyInAs("a", byteArrayOf(2, 2).inputStream())

        assertEquals(listOf<Byte>(2, 2), storage.fileFor("a").readBytes().toList())
    }

    @Test
    fun `copyInAs closes the source`() {
        var closed = false
        val source =
            object : java.io.ByteArrayInputStream(byteArrayOf(1)) {
                override fun close() {
                    closed = true
                    super.close()
                }
            }

        storage.copyInAs("a", source)

        assertTrue(closed)
    }

    @Test
    fun `copyInAs refuses a name that is not a plain file name, and writes nothing`() {
        listOf("", ".", "..", "../evil", "a/b", "/abs", "a\\b", "..\\evil").forEach { name ->
            assertThrows("\"$name\" should be refused", IllegalArgumentException::class.java) {
                storage.copyInAs(name, byteArrayOf(1).inputStream())
            }
        }

        assertEquals(
            "Nothing may be written anywhere",
            emptyList<String>(),
            temporaryFolder.root.walkTopDown().filter { it.isFile }.map { it.name }.toList(),
        )
    }

    @Test
    fun `a copyInAs that fails leaves no partial file and passes the error on`() {
        val failing =
            object : InputStream() {
                override fun read(): Int = throw IOException("disk on fire")
            }

        assertThrows(IOException::class.java) { storage.copyInAs("a", failing) }

        assertFalse(storage.fileFor("a").exists())
    }
}
