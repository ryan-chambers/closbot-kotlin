package com.ryanthink.closbotkt.data.backup

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Runs on a device because it needs a real [android.content.ContentResolver]. */
class ContentResolverBackupFilesTest {

    @get:Rule val temporaryFolder = TemporaryFolder()

    private val files by lazy { ContentResolverBackupFiles(InstrumentationRegistry.getInstrumentation().targetContext) }

    @Test
    fun writesToTheChosenFile() {
        val target = temporaryFolder.newFile("backup.zip")

        files.openForWriting(Uri.fromFile(target).toString()).use { it.write(byteArrayOf(1, 2, 3)) }

        assertArrayEquals(byteArrayOf(1, 2, 3), target.readBytes())
    }

    @Test
    fun savingOverAnOlderBackupDoesNotLeaveItsTail() {
        val target = temporaryFolder.newFile("backup.zip").apply { writeBytes(ByteArray(100) { 7 }) }

        files.openForWriting(Uri.fromFile(target).toString()).use { it.write(byteArrayOf(1, 2, 3)) }

        assertArrayEquals(byteArrayOf(1, 2, 3), target.readBytes())
    }

    @Test
    fun readsTheChosenFile() {
        val source = temporaryFolder.newFile("backup.zip").apply { writeBytes(byteArrayOf(4, 5, 6)) }

        val bytes = files.openForReading(Uri.fromFile(source).toString()).use { it.readBytes() }

        assertArrayEquals(byteArrayOf(4, 5, 6), bytes)
    }

    @Test
    fun failsWithAnIoExceptionWhenTheFileCannotBeOpened() {
        val missing = Uri.fromFile(temporaryFolder.root.resolve("gone.zip")).toString()

        assertThrows(IOException::class.java) { files.openForReading(missing) }
    }
}
