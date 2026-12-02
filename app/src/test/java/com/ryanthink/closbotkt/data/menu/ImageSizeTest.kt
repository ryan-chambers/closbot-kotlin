package com.ryanthink.closbotkt.data.menu

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Specifies [ImageSize]: the sums for shrinking a photo before it is sent. They are kept apart from the Android code so
 * they can be checked here, quickly, without a device.
 */
class ImageSizeTest {

    // --- fitWithin: the exact size to scale to ---

    @Test
    fun `a wide image is scaled so its width fits`() {
        assertEquals(ImageSize(2000, 1500), ImageSize(4000, 3000).fitWithin(2000))
    }

    @Test
    fun `a tall image is scaled so its height fits`() {
        assertEquals(ImageSize(1500, 2000), ImageSize(3000, 4000).fitWithin(2000))
    }

    @Test
    fun `an image that already fits is left alone`() {
        assertEquals(ImageSize(800, 600), ImageSize(800, 600).fitWithin(2000))
    }

    @Test
    fun `an image exactly at the limit is left alone`() {
        assertEquals(ImageSize(2000, 1000), ImageSize(2000, 1000).fitWithin(2000))
    }

    @Test
    fun `the shorter side is rounded to the nearest pixel`() {
        // 200 * 100 / 300 = 66.67
        assertEquals(ImageSize(100, 67), ImageSize(300, 200).fitWithin(100))
        // 200 * 100 / 400 = 50 exactly, and 201 * 100 / 400 = 50.25
        assertEquals(ImageSize(100, 50), ImageSize(400, 201).fitWithin(100))
    }

    @Test
    fun `a very thin image keeps at least one pixel`() {
        assertEquals(ImageSize(100, 1), ImageSize(4000, 1).fitWithin(100))
    }

    @Test
    fun `a square image scales both sides`() {
        assertEquals(ImageSize(500, 500), ImageSize(1000, 1000).fitWithin(500))
    }

    // --- sampleSizeFor: how much the decoder may shrink it on the way in ---

    @Test
    fun `an image smaller than the limit is decoded in full`() {
        assertEquals(1, ImageSize(800, 600).sampleSizeFor(2000))
    }

    @Test
    fun `an image exactly at the limit is decoded in full`() {
        assertEquals(1, ImageSize(2000, 1000).sampleSizeFor(2000))
    }

    @Test
    fun `halves while the longer side stays at or above the limit`() {
        assertEquals(2, ImageSize(4000, 3000).sampleSizeFor(2000))
        assertEquals(4, ImageSize(4000, 3000).sampleSizeFor(1000))
    }

    @Test
    fun `does not halve if that would drop below the limit`() {
        assertEquals(1, ImageSize(3999, 3000).sampleSizeFor(2000))
        assertEquals(2, ImageSize(4000, 3000).sampleSizeFor(1500))
    }

    @Test
    fun `a tall image is judged by its height`() {
        assertEquals(2, ImageSize(3000, 4000).sampleSizeFor(2000))
    }

    @Test
    fun `always a power of two`() {
        // 9000 / 4 = 2250 is still above 2000, but 9000 / 8 = 1125 is not, so 4 and not "about 4.5".
        assertEquals(4, ImageSize(9000, 6000).sampleSizeFor(2000))
    }
}
