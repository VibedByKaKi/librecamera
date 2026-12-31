package com.iakmds.librecamera

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class PhotoProcessorTest {
    private val cacheDir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
    private val directory = File(cacheDir, "photo-test")

    // Quadrants as seen once upright: top left, top right, bottom left, bottom right.
    // The raw image is red, green, blue, white.
    private val upright = mapOf(
        ExifInterface.ORIENTATION_NORMAL to listOf(Color.RED, Color.GREEN, Color.BLUE, Color.WHITE),
        ExifInterface.ORIENTATION_ROTATE_180 to listOf(Color.WHITE, Color.BLUE, Color.GREEN, Color.RED),
        ExifInterface.ORIENTATION_ROTATE_90 to listOf(Color.BLUE, Color.RED, Color.WHITE, Color.GREEN),
        ExifInterface.ORIENTATION_ROTATE_270 to listOf(Color.GREEN, Color.WHITE, Color.RED, Color.BLUE),
    )

    @Before
    fun setUp() {
        directory.mkdirs()
    }

    @After
    fun tearDown() {
        directory.deleteRecursively()
    }

    @Test
    fun matrixOfSettings() {
        for (orientation in upright.keys) {
            val source = photo(orientation)
            for (format in listOf("jpeg", "webp", "png")) {
                for (compress in listOf(true, false)) {
                    for (keepExif in listOf(true, false)) {
                        for (flip in listOf(true, false)) {
                            // Without compression the app always saves JPEG.
                            if (!compress && format != "jpeg") continue
                            val case = "orientation=$orientation format=$format compress=$compress " +
                                "keepExif=$keepExif flip=$flip"
                            val output = save(source, format, compress, keepExif, flip)
                            checkFormat(case, output, format)
                            checkExif(case, output, keepExif)
                            if (!compress && !flip) {
                                checkUntouched(case, source, output, orientation)
                            } else {
                                checkUpright(case, output, orientation, flip)
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun keepingEverythingCopiesTheFile() {
        val source = photo(ExifInterface.ORIENTATION_ROTATE_90)
        val output = save(source, "jpeg", compress = false, keepExif = true, flip = false)
        assertTrue(source.readBytes().contentEquals(output.readBytes()))
    }

    @Test
    fun heic() {
        val source = photo(ExifInterface.ORIENTATION_ROTATE_90)
        val output = save(source, "heic", compress = true, keepExif = false, flip = false)
        checkUpright("heic", output, ExifInterface.ORIENTATION_ROTATE_90, flip = false)
    }

    private fun save(source: File, format: String, compress: Boolean, keepExif: Boolean, flip: Boolean): File {
        val output = File(directory, "output.$format")
        output.delete()
        PhotoProcessor.save(source, output, format, 90, compress, keepExif, flip, cacheDir)
        return output
    }

    private fun photo(orientation: Int): File {
        val bitmap = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        listOf(Color.RED, Color.GREEN, Color.BLUE, Color.WHITE).forEachIndexed { index, color ->
            val left = (index % 2) * 320f
            val top = (index / 2) * 240f
            canvas.drawRect(left, top, left + 320f, top + 240f, Paint().apply { this.color = color })
        }
        val file = File(directory, "source-$orientation.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            setAttribute(ExifInterface.TAG_MAKE, "Test maker")
            setLatLong(48.85, 2.35)
            saveAttributes()
        }
        return file
    }

    // A missing tag reads as undefined, which viewers show like normal.
    private fun orientationOf(file: File): Int {
        val orientation = ExifInterface(file).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)
        return if (orientation == ExifInterface.ORIENTATION_UNDEFINED) {
            ExifInterface.ORIENTATION_NORMAL
        } else {
            orientation
        }
    }

    private fun checkFormat(case: String, output: File, format: String) {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(output.path, options)
        assertEquals(case, "image/$format", options.outMimeType)
    }

    private fun checkExif(case: String, output: File, keepExif: Boolean) {
        val exif = ExifInterface(output)
        if (keepExif) {
            assertEquals(case, "Test maker", exif.getAttribute(ExifInterface.TAG_MAKE))
            assertEquals(case, 48.85, exif.latLong!![0], 0.001)
        } else {
            assertNull(case, exif.getAttribute(ExifInterface.TAG_MAKE))
            assertNull(case, exif.latLong)
        }
    }

    private fun checkUntouched(case: String, source: File, output: File, orientation: Int) {
        assertEquals(case, orientation, orientationOf(output))
        assertTrue(case, BitmapFactory.decodeFile(source.path).sameAs(BitmapFactory.decodeFile(output.path)))
    }

    private fun checkUpright(case: String, output: File, orientation: Int, flip: Boolean) {
        assertEquals(case, ExifInterface.ORIENTATION_NORMAL, orientationOf(output))
        val bitmap = BitmapFactory.decodeFile(output.path)
        val portrait = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270
        assertEquals(case, if (portrait) 480 else 640, bitmap.width)
        assertEquals(case, if (portrait) 640 else 480, bitmap.height)

        val (topLeft, topRight, bottomLeft, bottomRight) = upright.getValue(orientation)
        val expected = if (flip) {
            listOf(topRight, topLeft, bottomRight, bottomLeft)
        } else {
            listOf(topLeft, topRight, bottomLeft, bottomRight)
        }
        expected.forEachIndexed { index, color ->
            val x = bitmap.width / 4 + (index % 2) * bitmap.width / 2
            val y = bitmap.height / 4 + (index / 2) * bitmap.height / 2
            val actual = bitmap.getPixel(x, y)
            val close = abs(Color.red(actual) - Color.red(color)) < 40 &&
                abs(Color.green(actual) - Color.green(color)) < 40 &&
                abs(Color.blue(actual) - Color.blue(color)) < 40
            assertTrue("$case quadrant $index: ${Integer.toHexString(actual)}", close)
        }
    }
}
