package com.vabxsen.caden.data.defaults

import com.vabxsen.caden.data.files.FileKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class DefaultViewerTest {

    private val caden = ActivityKey("com.vabxsen.caden", "com.vabxsen.caden.viewer.ViewerActivity")
    private val drive = ActivityKey("com.google.android.apps.docs", "PdfViewerActivity")
    private val chooser = ActivityKey("com.android.intentresolver", "ResolverActivity")

    private fun classify(resolved: ActivityKey?, vararg candidates: ActivityKey) =
        classifyDefault(resolved, candidates.toList(), "com.vabxsen.caden") { "Drive" }

    @Test
    fun cadenResolved_isCaden() {
        assertEquals(DefaultApp.Caden, classify(caden, caden, drive))
        // Caden is the only app for the type: Android opens it without asking.
        assertEquals(DefaultApp.Caden, classify(caden, caden))
    }

    @Test
    fun otherAppResolved_isThatApp() {
        assertEquals(DefaultApp.OtherApp("com.google.android.apps.docs", "Drive"), classify(drive, caden, drive))
    }

    @Test
    fun chooserOrNothing_asksEveryTime() {
        assertEquals(DefaultApp.AskEveryTime, classify(chooser, caden, drive))
        assertEquals(DefaultApp.AskEveryTime, classify(null, caden, drive))
    }

    @Test
    fun wordSample_isAZipWithTheNote() {
        val entries = unzip(DefaultViewerSamples.bytes(FileKind.DOCX, "A & B <ok>"))
        assertEquals(setOf("[Content_Types].xml", "_rels/.rels", "word/document.xml"), entries.keys)
        assertTrue(entries.getValue("word/document.xml").contains("<w:t>A &amp; B &lt;ok&gt;</w:t>"))
    }

    @Test
    fun sheetSample_isAZipWithTheNoteInA1() {
        val entries = unzip(DefaultViewerSamples.bytes(FileKind.XLSX, "Note"))
        assertEquals(
            setOf(
                "[Content_Types].xml",
                "_rels/.rels",
                "xl/workbook.xml",
                "xl/_rels/workbook.xml.rels",
                "xl/worksheets/sheet1.xml",
            ),
            entries.keys,
        )
        assertTrue(entries.getValue("xl/worksheets/sheet1.xml").contains("""<c r="A1" t="inlineStr"><is><t>Note</t>"""))
    }

    @Test
    fun textSamples() {
        assertEquals("Hi\n", DefaultViewerSamples.bytes(FileKind.TXT, "Hi").toString(Charsets.UTF_8))
        assertEquals("\"Say \"\"hi\"\", Caden\"\n", DefaultViewerSamples.bytes(FileKind.CSV, "Say \"hi\", Caden").toString(Charsets.UTF_8))
        assertEquals("caden-sample.xlsx", DefaultViewerSamples.fileName(FileKind.XLSX))
    }

    private fun unzip(bytes: ByteArray): Map<String, String> {
        val out = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                out[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
            }
        }
        return out
    }
}
