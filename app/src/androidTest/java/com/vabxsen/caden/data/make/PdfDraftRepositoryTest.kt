package com.vabxsen.caden.data.make

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.vabxsen.caden.data.files.FileRepository
import java.io.File
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** From pictures to a finished PDF, which Android's own PDF reader then opens. */
@RunWith(AndroidJUnit4::class)
class PdfDraftRepositoryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val drafts = PdfDraftRepository(context, FileRepository(context))
    private lateinit var dir: File

    @Before
    fun setUp() {
        dir = File(context.cacheDir, "draft-test").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
        File(context.cacheDir, "pdf-draft").deleteRecursively()
    }

    /** 400 × 200: red and green on top, blue and black below. */
    private fun picture(): File = File(dir, "picture.png").also { file ->
        val bitmap = createBitmap(400, 200)
        val canvas = Canvas(bitmap)
        listOf(Color.RED, Color.GREEN, Color.BLUE, Color.BLACK).forEachIndexed { index, color ->
            val x = index % 2 * 200f
            val y = index / 2 * 100f
            canvas.drawRect(x, y, x + 200, y + 100, Paint().apply { this.color = color })
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun assertColour(expected: Int, page: Bitmap, x: Float, y: Float, what: String) {
        val got = page.getPixel((x * page.width).toInt(), (y * page.height).toInt())
        val far = maxOf(
            abs(Color.red(expected) - Color.red(got)),
            abs(Color.green(expected) - Color.green(got)),
            abs(Color.blue(expected) - Color.blue(got)),
        )
        assertTrue("$what: ${Integer.toHexString(got)}", far < 40)
    }

    @Test
    fun theFinishedPdfShowsEveryEdit() = runBlocking {
        val draft = drafts.start()
        val page = (drafts.add(draft, picture().toUri()) as AddResult.Added).page
        assertEquals(400 to 200, page.width to page.height)
        val pages = listOf(
            page,
            page.turnedOnce(),
            // The green quarter only, then turned: still all green, now upright.
            page.copy(crop = Crop(0.5f, 0f, 1f, 0.5f), turns = 1),
        )
        val target = File(dir, "out.pdf").apply { createNewFile() }
        val heard = mutableListOf<Int>()
        assertTrue(drafts.write(draft, pages, target.toUri()) { heard += it })
        assertEquals(listOf(1, 2, 3), heard)

        val shown = ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY).use { file ->
            PdfRenderer(file).use { pdf ->
                (0 until pdf.pageCount).map { index ->
                    pdf.openPage(index).use { opened ->
                        createBitmap(opened.width, opened.height).also {
                            it.eraseColor(Color.WHITE)
                            opened.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                }
            }
        }
        assertEquals(listOf(842 to 595, 595 to 842, 595 to 842), shown.map { it.width to it.height })
        assertColour(Color.RED, shown[0], 0.25f, 0.4f, "as it was, top left")
        assertColour(Color.BLACK, shown[0], 0.75f, 0.6f, "as it was, bottom right")
        assertColour(Color.WHITE, shown[0], 0.5f, 0.05f, "paper above")
        assertColour(Color.BLUE, shown[1], 0.4f, 0.25f, "turned, top left")
        assertColour(Color.RED, shown[1], 0.6f, 0.25f, "turned, top right")
        assertColour(Color.GREEN, shown[1], 0.6f, 0.75f, "turned, bottom right")
        for (y in listOf(0.05f, 0.5f, 0.95f)) assertColour(Color.GREEN, shown[2], 0.5f, y, "cropped")
    }

    @Test
    fun failuresAreReported() = runBlocking {
        val draft = drafts.start()
        val text = File(dir, "text.jpg").apply { writeText("not a picture") }
        assertEquals(AddResult.Unreadable, drafts.add(draft, text.toUri()))
        assertEquals(AddResult.Unreadable, drafts.add(draft, File(dir, "missing.jpg").toUri()))
        val page = (drafts.add(draft, picture().toUri()) as AddResult.Added).page
        assertFalse(drafts.write(draft, listOf(page), File(dir, "no/such/folder.pdf").toUri()) { })
        val gone = page.copy(file = "gone.jpg")
        assertFalse(drafts.write(draft, listOf(gone), File(dir, "gone.pdf").toUri()) { })
        assertNull(drafts.preview(draft, gone, 100))
        assertEquals(listOf(page), drafts.existing(draft, listOf(page, gone)))
    }

    @Test
    fun aDraftGoesAwayWhenDoneOrReplaced() = runBlocking {
        val first = drafts.start()
        val page = (drafts.add(first, picture().toUri()) as AddResult.Added).page
        drafts.clearOld()
        assertEquals(1, drafts.existing(first, listOf(page)).size)
        val second = drafts.start()
        assertEquals(0, drafts.existing(first, listOf(page)).size)
        drafts.discard(second)
        assertEquals(0, File(context.cacheDir, "pdf-draft").listFiles().orEmpty().size)
    }
}
