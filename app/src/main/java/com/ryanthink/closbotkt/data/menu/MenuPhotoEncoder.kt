package com.ryanthink.closbotkt.data.menu

import java.io.IOException

/**
 * Turns a photo the user chose into the bytes sent to the assistant. A phone photo is several megabytes; the assistant
 * needs only enough pixels to read the writing, so the photo is shrunk and re-encoded as a JPEG first.
 */
interface MenuPhotoEncoder {

    /**
     * Reads the photo at [source] and returns it as JPEG bytes, shrunk so its longer side is no more than
     * [ContentResolverMenuPhotoEncoder.MAX_EDGE] pixels and turned upright if the camera recorded it sideways.
     *
     * [source] is a content URI as text, for the same reason as [com.ryanthink.closbotkt.data.notes.PhotoImporter]: so
     * ViewModels that use this can be tested on the JVM.
     *
     * @throws IOException if the photo can't be read or isn't an image
     */
    suspend fun encode(source: String): ByteArray
}
