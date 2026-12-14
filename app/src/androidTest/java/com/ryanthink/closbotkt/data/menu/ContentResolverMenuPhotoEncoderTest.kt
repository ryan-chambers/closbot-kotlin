package com.ryanthink.closbotkt.data.menu

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Runs on a device because it needs a real [android.content.ContentResolver] and `BitmapFactory`. */
class ContentResolverMenuPhotoEncoderTest {

    @get:Rule val temporaryFolder = TemporaryFolder()

    private val encoder by lazy {
        ContentResolverMenuPhotoEncoder(InstrumentationRegistry.getInstrumentation().targetContext)
    }

    /** Writes a plain JPEG [width] by [height] pixels and returns the file and its URI as text. */
    private fun photo(width: Int, height: Int): Pair<File, String> {
        val file = temporaryFolder.newFile()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        return file to Uri.fromFile(file).toString()
    }

    private fun sizeOf(jpeg: ByteArray): ImageSize {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
        return ImageSize(bounds.outWidth, bounds.outHeight)
    }

    @Test
    fun producesAJpeg() = runBlocking {
        val (_, source) = photo(800, 600)

        val bytes = encoder.encode(source)

        assertEquals(0xFF.toByte(), bytes[0])
        assertEquals(0xD8.toByte(), bytes[1])
    }

    @Test
    fun shrinksALargePhotoToTheLongestSideAllowed() = runBlocking {
        val (_, source) = photo(4000, 3000)

        val size = sizeOf(encoder.encode(source))

        // 3000 * 2048 / 4000 = 1536
        assertEquals(ImageSize(ContentResolverMenuPhotoEncoder.MAX_EDGE, 1536), size)
    }

    @Test
    fun shrinksATallPhotoByItsHeight() = runBlocking {
        val (_, source) = photo(3000, 4000)

        val size = sizeOf(encoder.encode(source))

        assertEquals(ImageSize(1536, ContentResolverMenuPhotoEncoder.MAX_EDGE), size)
    }

    @Test
    fun doesNotEnlargeASmallPhoto() = runBlocking {
        val (_, source) = photo(800, 600)

        assertEquals(ImageSize(800, 600), sizeOf(encoder.encode(source)))
    }

    // Phones usually store a portrait photo as a landscape one plus an "orientation" note. BitmapFactory ignores the
    // note, so without turning the picture upright the menu would be sent sideways and be hard to read.
    @Test
    fun turnsAPhotoTheCameraRecordedSidewaysUpright() = runBlocking {
        val (file, source) = photo(400, 200)
        ExifInterface(file.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }

        val size = sizeOf(encoder.encode(source))

        assertEquals(ImageSize(200, 400), size)
    }

    @Test
    fun failsWithAnIoExceptionWhenThePhotoCannotBeOpened() = runBlocking {
        val missing = Uri.fromFile(File(temporaryFolder.root, "gone.jpg")).toString()

        val failure = runCatching { encoder.encode(missing) }.exceptionOrNull()

        assertTrue(failure is IOException)
    }

    @Test
    fun failsWithAnIoExceptionWhenTheFileIsNotAnImage() = runBlocking {
        val file = temporaryFolder.newFile("notes.txt").apply { writeText("not a picture") }

        val failure = runCatching { encoder.encode(Uri.fromFile(file).toString()) }.exceptionOrNull()

        assertTrue(failure is IOException)
    }
}
