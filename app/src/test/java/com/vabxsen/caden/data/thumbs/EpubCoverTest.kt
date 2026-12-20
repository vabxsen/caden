package com.vabxsen.caden.data.thumbs

import com.vabxsen.caden.data.files.ZipArchive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubCoverTest {

    @Test
    fun packagePathFromContainer() {
        val container = """
            <?xml version="1.0"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <!-- <rootfile full-path="wrong.opf" media-type="application/oebps-package+xml"/> -->
                <rootfile full-path='OEBPS/content.opf' media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()
        assertEquals("OEBPS/content.opf", EpubCover.packagePath(container))
        assertNull(EpubCover.packagePath("<container><rootfiles/></container>"))
    }

    @Test
    fun epub3CoverImageProperty() {
        val opf = """
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
              <manifest>
                <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                <item id="img1" href="images/a.png" media-type="image/png"/>
                <item id="ci" href="images/Cover%20Art.jpg" media-type="image/jpeg" properties="svg cover-image"/>
              </manifest>
              <spine><itemref idref="nav"/></spine>
            </package>
        """.trimIndent()
        assertEquals("OEBPS/images/Cover Art.jpg", EpubCover.coverPath(opf, "OEBPS/content.opf"))
    }

    @Test
    fun epub2MetaCover() {
        val opf = """
            <opf:package xmlns:opf="http://www.idpf.org/2007/opf" version="2.0">
              <opf:metadata><opf:meta name="cover" content="my-cover"/></opf:metadata>
              <opf:manifest>
                <opf:item id="text" href="text.html" media-type="application/xhtml+xml"/>
                <opf:item href="../Images/front.jpeg" id="my-cover" media-type="image/jpeg"/>
              </opf:manifest>
            </opf:package>
        """.trimIndent()
        assertEquals("Images/front.jpeg", EpubCover.coverPath(opf, "Text/book.opf"))
    }

    @Test
    fun coverFoundByName() {
        val opf = """
            <package><manifest>
              <item id="cover" href="cover.xhtml" media-type="application/xhtml+xml"/>
              <item id="i1" href="img/cover.png" media-type="image/png"/>
            </manifest></package>
        """.trimIndent()
        assertEquals("img/cover.png", EpubCover.coverPath(opf, "content.opf"))
    }

    @Test
    fun noUsableCover() {
        // The meta names a page, not an image; nothing else says cover.
        val opf = """
            <package><metadata><meta name="cover" content="p"/></metadata><manifest>
              <item id="p" href="title.xhtml" media-type="application/xhtml+xml"/>
              <item id="i" href="figure.png" media-type="image/png"/>
            </manifest></package>
        """.trimIndent()
        assertNull(EpubCover.coverPath(opf, "content.opf"))
        assertNull(EpubCover.coverPath("<package/>", "content.opf"))
    }

    @Test
    fun entitiesAreDecoded() {
        val opf = """<package><manifest><item id="c" href="a&amp;b.jpg" media-type="image/jpeg" properties="cover-image"/></manifest></package>"""
        assertEquals("a&b.jpg", EpubCover.coverPath(opf, "content.opf"))
    }

    @Test
    fun pathsResolveInsideTheArchive() {
        assertEquals("OEBPS/img/c.jpg", EpubCover.resolve("OEBPS/content.opf", "./img/c.jpg#frag"))
        assertEquals("img/c.jpg", EpubCover.resolve("OEBPS/content.opf", "/img/c.jpg"))
        assertEquals("c.jpg", EpubCover.resolve("a/b/content.opf", "../../c.jpg"))
        assertNull(EpubCover.resolve("content.opf", "../c.jpg"))
        assertNull(EpubCover.resolve("content.opf", "http://example.com/c.jpg"))
        assertNull(EpubCover.resolve("content.opf", "bad%zzname.jpg"))
        assertEquals("é.jpg", EpubCover.resolve("content.opf", "%C3%A9.jpg"))
    }

    @Test
    fun coverReadFromABook() {
        val cover = ByteArray(3000) { (it % 251).toByte() }
        val book = zip(
            Triple("mimetype", "application/epub+zip".toByteArray(), true),
            Triple(
                "META-INF/container.xml",
                """<container><rootfiles><rootfile full-path="OPS/package.opf"/></rootfiles></container>""".toByteArray(),
                false,
            ),
            Triple(
                "OPS/package.opf",
                """<package><manifest><item id="c" href="images/cover.jpg" media-type="image/jpeg" properties="cover-image"/></manifest></package>""".toByteArray(),
                false,
            ),
            Triple("OPS/images/cover.jpg", cover, false),
        )
        val archive = ZipArchive.read(ByteBuffer.wrap(book))!!
        val container = archive.read(EpubCover.CONTAINER_PATH, 1 shl 16)!!.decodeToString()
        val packagePath = EpubCover.packagePath(container)!!
        val opf = archive.read(packagePath, 1 shl 16)!!.decodeToString()
        val coverPath = EpubCover.coverPath(opf, packagePath)!!
        assertArrayEquals(cover, archive.read(coverPath, 1 shl 20))
    }

    companion object {
        /** A zip of (name, bytes, stored) entries; the rest are deflated. */
        fun zip(vararg entries: Triple<String, ByteArray, Boolean>): ByteArray {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zip ->
                for ((name, bytes, stored) in entries) {
                    val entry = ZipEntry(name)
                    if (stored) {
                        entry.method = ZipEntry.STORED
                        entry.size = bytes.size.toLong()
                        entry.compressedSize = bytes.size.toLong()
                        entry.crc = CRC32().apply { update(bytes) }.value
                    }
                    zip.putNextEntry(entry)
                    zip.write(bytes)
                    zip.closeEntry()
                }
            }
            return out.toByteArray()
        }
    }
}
