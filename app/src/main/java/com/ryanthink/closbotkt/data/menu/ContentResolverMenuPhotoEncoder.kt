package com.ryanthink.closbotkt.data.menu

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Decodes the photo with `BitmapFactory` (reading it through the [android.content.ContentResolver], like
 * [com.ryanthink.closbotkt.data.notes.ContentResolverPhotoImporter]), shrinks it, and compresses it as a JPEG.
 *
 * The photo's bytes are read once and kept in memory, so that the three things done with them (measuring, decoding, and
 * reading the orientation) all see the same data without reopening the URI. The original is a few megabytes; the
 * decoded bitmap is what would be expensive, and that is decoded at a reduced size.
 */
class ContentResolverMenuPhotoEncoder @Inject constructor(@ApplicationContext private val context: Context) :
    MenuPhotoEncoder {

    // Reading, decoding and compressing all block their thread, so none of it may run on the main thread. withContext
    // moves the block to a background thread, suspends the caller until it finishes, and hands back its last value.
    override suspend fun encode(source: String): ByteArray =
        withContext(Dispatchers.IO) {
            val bytes =
                context.contentResolver.openInputStream(source.toUri())?.use { it.readBytes() }
                    ?: throw IOException("Could not open $source")

            val original = measure(bytes) ?: throw IOException("$source is not an image")

            // Let the decoder shrink by a power of two to save memory, then scale to the exact size.
            val options = BitmapFactory.Options().apply { inSampleSize = original.sampleSizeFor(MAX_EDGE) }
            val decoded =
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                    ?: throw IOException("$source could not be decoded")
            val upright = decoded.scaledTo(original.fitWithin(MAX_EDGE)).rotatedBy(rotationDegrees(bytes))

            val output = ByteArrayOutputStream()
            upright.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
            upright.recycle()
            output.toByteArray()
        }

    /** The size of the image in [bytes], read from its header without decoding any pixels, or null if it isn't one. */
    private fun measure(bytes: ByteArray): ImageSize? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        // The decoder reports -1 for something that isn't an image it understands.
        return if (bounds.outWidth > 0 && bounds.outHeight > 0) ImageSize(bounds.outWidth, bounds.outHeight) else null
    }

    /**
     * How far the camera says the picture must be turned clockwise to be upright. Phones often store a portrait photo
     * as a landscape one plus this note, and `BitmapFactory` ignores the note. Mirrored orientations are not handled:
     * cameras do not record them.
     */
    private fun rotationDegrees(bytes: ByteArray): Float {
        val orientation =
            ExifInterface(ByteArrayInputStream(bytes))
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        return when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    }

    /** This bitmap at [size], freeing it if a new one had to be made. */
    private fun Bitmap.scaledTo(size: ImageSize): Bitmap {
        val scaled = Bitmap.createScaledBitmap(this, size.width, size.height, true)
        if (scaled !== this) recycle()
        return scaled
    }

    /** This bitmap turned clockwise by [degrees], freeing it if a new one had to be made. */
    private fun Bitmap.rotatedBy(degrees: Float): Bitmap {
        if (degrees == 0f) return this
        val matrix = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
        recycle()
        return rotated
    }

    companion object {
        /** The longest side, in pixels, of the photo that is sent. */
        const val MAX_EDGE = 2048

        /** JPEG quality, 0 to 100. */
        const val JPEG_QUALITY = 85
    }
}
