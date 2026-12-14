package com.ryanthink.closbotkt.data.menu

import java.io.IOException

/** For ViewModel tests: "encodes" a photo to the bytes of its source text, and can be told to fail. */
class FakeMenuPhotoEncoder : MenuPhotoEncoder {
    val encoded = mutableListOf<String>()

    /** When set, encoding throws it. */
    var failure: IOException? = null

    override suspend fun encode(source: String): ByteArray {
        encoded += source
        failure?.let { throw it }
        return source.toByteArray()
    }
}
