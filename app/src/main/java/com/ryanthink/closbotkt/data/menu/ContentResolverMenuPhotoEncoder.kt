package com.ryanthink.closbotkt.data.menu

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * Decodes the photo with `BitmapFactory` (reading it through the [android.content.ContentResolver], like
 * [com.ryanthink.closbotkt.data.notes.ContentResolverPhotoImporter]), shrinks it, and compresses it as a JPEG.
 *
 * Decoding and compressing are heavy, so they belong on a background dispatcher.
 */
class ContentResolverMenuPhotoEncoder @Inject constructor(@ApplicationContext private val context: Context) :
    MenuPhotoEncoder {

    override suspend fun encode(source: String): ByteArray = TODO("Decode, orient, shrink and compress the photo")

    companion object {
        /** The longest side, in pixels, of the photo that is sent. */
        const val MAX_EDGE = 2048

        /** JPEG quality, 0 to 100. */
        const val JPEG_QUALITY = 85
    }
}
