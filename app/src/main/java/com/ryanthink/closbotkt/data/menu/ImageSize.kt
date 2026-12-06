package com.ryanthink.closbotkt.data.menu

import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.roundToInt

/**
 * The size of an image in pixels, with the arithmetic for shrinking one to fit a limit. It is plain Kotlin, with no
 * Android types, so the sums can be tested on the JVM; [ContentResolverMenuPhotoEncoder] applies the answers to real
 * bitmaps.
 */
data class ImageSize(val width: Int, val height: Int) {

    /**
     * This size scaled down, keeping the shape, until its longer side is at most [maxEdge].
     * - An image that already fits is returned as it is: photos are never enlarged.
     * - The shorter side is rounded to the nearest pixel, and is never less than 1.
     */
    fun fitWithin(maxEdge: Int): ImageSize {
        val maxSize: Int;
        val minSize: Int;
        val isHeightMax: Boolean;
        if (this.height >= this.width) {
            maxSize = this.height
            minSize = this.width
            isHeightMax = true
        } else {
            maxSize = this.width
            minSize = this.height
            isHeightMax = false
        }

        if (maxSize <= maxEdge) {
            return this;
        } else {
            val ratio = maxSize.toFloat() / maxEdge.toFloat()
            val scaledMax = (maxSize / ratio).roundToInt()
            var scaledMin = (minSize / ratio).roundToInt()
            if (scaledMin == 0) {
                scaledMin = 1
            }

            return if (isHeightMax) {
                ImageSize(width = scaledMin, height = scaledMax)
            } else {
                ImageSize(width = scaledMax, height = scaledMin)
            }
        }
    }

    /**
     * How much `BitmapFactory` may shrink the image while decoding it (its `inSampleSize`): the largest power of two,
     * at least 1, that still leaves the longer side at or above [maxEdge].
     *
     * Decoding at a fraction of the size saves memory, but the decoder only accepts powers of two and the result is
     * only roughly the size asked for. Staying at or above [maxEdge] means the exact scaling done afterwards
     * ([fitWithin]) only ever shrinks, never enlarges.
     */
    fun sampleSizeFor(maxEdge: Int): Int {
        val maxSize = this.height.coerceAtLeast(this.width)
        if (maxEdge >= maxSize) {
            return 1
        }

        val ratio = maxSize.toFloat() / maxEdge.toFloat()
        val powerOfTwo = floor(log2(ratio)).toInt()
        return power(2, powerOfTwo)
    }

    fun power(baseVal: Int, exponentVal: Int): Int {
        return if (exponentVal != 0) {
            baseVal  * power(baseVal, exponentVal - 1)
        } else {
            1
        }
    }
}
