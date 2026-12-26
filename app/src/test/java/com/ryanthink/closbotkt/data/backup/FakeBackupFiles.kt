package com.ryanthink.closbotkt.data.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** For ViewModel tests: files held in memory, by location. */
class FakeBackupFiles : BackupFiles {

    /** What was written to each location, and whether it was closed afterwards. */
    class Written : ByteArrayOutputStream() {
        var closed = false
            private set

        override fun close() {
            closed = true
            super.close()
        }
    }

    class Read(bytes: ByteArray) : ByteArrayInputStream(bytes) {
        var closed = false
            private set

        override fun close() {
            closed = true
            super.close()
        }
    }

    val written = mutableMapOf<String, Written>()
    val read = mutableMapOf<String, Read>()

    /** What can be read, by location. */
    val contents = mutableMapOf<String, ByteArray>()

    /** When set, opening any location throws it. */
    var openFailure: IOException? = null

    override fun openForWriting(destination: String): OutputStream {
        openFailure?.let { throw it }
        return Written().also { written[destination] = it }
    }

    override fun openForReading(source: String): InputStream {
        openFailure?.let { throw it }
        val bytes = contents[source] ?: throw IOException("No such file: $source")
        return Read(bytes).also { read[source] = it }
    }
}
