package com.vabxsen.caden.data.make

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Both ways of reading a picture: Android 9 and later, and Android 8's, which also runs on newer versions. */
@RunWith(AndroidJUnit4::class)
class PictureDecoderTest {

    private lateinit var dir: File
    private val ways: List<(File, Int) -> Bitmap?> = listOf(PictureDecoder::decode, PictureDecoder::decodeLegacy)

    @Before
    fun setUp() {
        dir = File(ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir, "decoder-test").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    /** 400 × 200: red, green (top left, top right), blue, white (bottom left, bottom right). */
    private fun quarters(): Bitmap = createBitmap(400, 200).also { bitmap ->
        val canvas = Canvas(bitmap)
        listOf(Color.RED, Color.GREEN, Color.BLUE, Color.WHITE).forEachIndexed { index, color ->
            val x = index % 2 * 200f
            val y = index / 2 * 100f
            canvas.drawRect(x, y, x + 200, y + 100, Paint().apply { this.color = color })
        }
    }

    private fun jpeg(orientation: Int): File = File(dir, "o$orientation.jpg").also { file ->
        file.outputStream().use { quarters().compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString())
            saveAttributes()
        }
    }

    private fun Bitmap.corners(): List<Int> = listOf(
        getPixel(width / 4, height / 4),
        getPixel(width * 3 / 4, height / 4),
        getPixel(width / 4, height * 3 / 4),
        getPixel(width * 3 / 4, height * 3 / 4),
    )

    private fun assertColours(expected: List<Int>, actual: Bitmap, what: String) {
        expected.zip(actual.corners()).forEachIndexed { index, (want, got) ->
            val far = maxOf(
                abs(Color.red(want) - Color.red(got)),
                abs(Color.green(want) - Color.green(got)),
                abs(Color.blue(want) - Color.blue(got)),
            )
            assertTrue("$what, corner $index: ${Integer.toHexString(got)}", far < 40)
        }
    }

    @Test
    fun photosStandTheRightWayUp() {
        val r = Color.RED
        val g = Color.GREEN
        val b = Color.BLUE
        val w = Color.WHITE
        val upright = mapOf(
            1 to listOf(r, g, b, w),
            2 to listOf(g, r, w, b),
            3 to listOf(w, b, g, r),
            4 to listOf(b, w, r, g),
            5 to listOf(r, b, g, w),
            6 to listOf(b, r, w, g),
            7 to listOf(w, g, b, r),
            8 to listOf(g, w, r, b),
        )
        for ((orientation, colours) in upright) {
            ways.forEachIndexed { way, decode ->
                val bitmap = checkNotNull(decode(jpeg(orientation), 1000))
                val expected = if (orientation >= 5) 200 to 400 else 400 to 200
                assertEquals("way $way, orientation $orientation", expected, bitmap.width to bitmap.height)
                assertColours(colours, bitmap, "way $way, orientation $orientation")
            }
        }
    }

    @Test
    fun largePicturesShrinkAndSmallOnesDoNotGrow() {
        ways.forEach { decode ->
            assertEquals(150 to 75, checkNotNull(decode(jpeg(1), 150)).let { it.width to it.height })
            assertEquals(75 to 150, checkNotNull(decode(jpeg(6), 150)).let { it.width to it.height })
            assertEquals(400 to 200, checkNotNull(decode(jpeg(1), 5000)).let { it.width to it.height })
        }
    }

    @Test
    fun seeThroughPartsBecomeWhite() {
        val file = File(dir, "clear.png")
        file.outputStream().use { createBitmap(50, 50).compress(Bitmap.CompressFormat.PNG, 100, it) }
        ways.forEach { decode ->
            val bitmap = checkNotNull(decode(file, 1000))
            assertEquals(Color.WHITE, bitmap.getPixel(25, 25))
        }
    }

    @Test
    fun damagedFilesAreNoPicture() {
        val text = File(dir, "text.jpg").apply { writeText("not a picture") }
        val empty = File(dir, "empty.jpg").apply { writeBytes(ByteArray(0)) }
        val missing = File(dir, "missing.jpg")
        assertFalse(missing.exists())
        ways.forEach { decode -> listOf(text, empty, missing).forEach { assertNull(decode(it, 1000)) } }
        val half = File(dir, "half.jpg").apply { writeBytes(jpeg(1).readBytes().let { it.copyOf(it.size / 2) }) }
        assertNull(PictureDecoder.decode(half, 1000))
    }
}
