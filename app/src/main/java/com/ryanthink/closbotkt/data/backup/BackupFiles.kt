package com.ryanthink.closbotkt.data.backup

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Opens the file the user chose for a backup, in the Files app, Drive or wherever the file picker took them.
 *
 * Locations are content URIs as text, as with `PhotoImporter`: an `android.net.Uri` can't be built in a JVM unit test,
 * so ViewModels use this interface with plain strings.
 */
interface BackupFiles {

    /**
     * A stream that writes to [destination], replacing whatever the file held (a backup saved over an older one must
     * not keep the tail of the older one).
     *
     * @throws IOException if [destination] can't be opened
     */
    fun openForWriting(destination: String): OutputStream

    /** @throws IOException if [source] can't be opened */
    fun openForReading(source: String): InputStream
}
