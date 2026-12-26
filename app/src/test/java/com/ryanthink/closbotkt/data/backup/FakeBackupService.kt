package com.ryanthink.closbotkt.data.backup

import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.CompletableDeferred

/**
 * For ViewModel tests: writes [EXPORTED] to what it is given and remembers what it was asked to restore. Like the real
 * service it does not close the streams on failure, which is the ViewModel's job to cover.
 */
class FakeBackupService : BackupService {
    var exportSummary = ExportSummary(notes = 0, photos = 0, missingPhotos = 0)
    var restoreSummary = RestoreSummary(restored = 0, alreadyPresent = 0, missingPhotos = 0, rejected = 0)

    /** When set, both operations throw it. */
    var failure: Exception? = null

    /** When set, both operations suspend until it completes, to test what happens mid-way. */
    var gate: CompletableDeferred<Unit>? = null

    var exports = 0
    val restoredFrom = mutableListOf<String>()

    override suspend fun export(output: OutputStream): ExportSummary {
        gate?.await()
        failure?.let { throw it }
        exports++
        output.write(EXPORTED)
        return exportSummary
    }

    override suspend fun restore(input: InputStream): RestoreSummary {
        gate?.await()
        failure?.let { throw it }
        restoredFrom += input.readBytes().decodeToString()
        return restoreSummary
    }

    companion object {
        val EXPORTED = "exported".toByteArray()
    }
}
