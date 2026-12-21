package com.ryanthink.closbotkt.data.backup

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import javax.inject.Inject

/**
 * Opens files through the [android.content.ContentResolver], which is how the system file picker hands them over: the
 * app gets the right to use one URI, not a file path.
 */
class ContentResolverBackupFiles @Inject constructor(@ApplicationContext private val context: Context) : BackupFiles {

    // "wt" is write and truncate. Plain "w" may leave the old contents' tail after a shorter write.
    override fun openForWriting(destination: String): OutputStream =
        context.contentResolver.openOutputStream(Uri.parse(destination), "wt")
            ?: throw IOException("Could not open $destination")

    override fun openForReading(source: String): InputStream =
        context.contentResolver.openInputStream(Uri.parse(source)) ?: throw IOException("Could not open $source")
}
