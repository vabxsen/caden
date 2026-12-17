package com.vabxsen.caden.data.files.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.Deflater
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class PdfOutlineTest {

    // ---- A small PDF writer for the tests ----

    private class TestPdf {
        val objects = sortedMapOf<Int, ByteArray>()

        fun obj(num: Int, body: String) {
            objects[num] = body.toByteArray(Charsets.ISO_8859_1)
        }

        fun stream(num: Int, dict: String, data: ByteArray) {
            objects[num] = "$dict\nstream\n".toByteArray(Charsets.ISO_8859_1) + data +
                "\nendstream".toByteArray(Charsets.ISO_8859_1)
        }

        /** A classic file: objects, a cross-reference table and a trailer. */
        fun build(trailerExtra: String = "", startxrefOverride: Long? = null): ByteArray {
            val out = ByteArrayOutputStream()
            out.write("%PDF-1.7\n%âãÏÓ\n".toByteArray(Charsets.ISO_8859_1))
            val offsets = HashMap<Int, Int>()
            for ((num, body) in objects) {
                offsets[num] = out.size()
                out.write("$num 0 obj\n".toByteArray(Charsets.ISO_8859_1))
                out.write(body)
                out.write("\nendobj\n".toByteArray(Charsets.ISO_8859_1))
            }
            val size = objects.lastKey() + 1
            val xref = out.size()
            val table = StringBuilder("xref\n0 $size\n0000000000 65535 f \n")
            for (num in 1 until size) {
                val offset = offsets[num]
                table.append(if (offset == null) "0000000000 65535 f \n" else "%010d 00000 n \n".format(offset))
            }
            table.append("trailer\n<< /Size $size /Root 1 0 R $trailerExtra >>\nstartxref\n${startxrefOverride ?: xref}\n%%EOF\n")
            out.write(table.toString().toByteArray(Charsets.ISO_8859_1))
            return out.toByteArray()
        }

        /**
         * PDF 1.5 style: [packed] objects go into one object stream, and the cross-reference is a stream with a PNG
         * "Up" predictor.
         */
        fun buildWithStreams(packed: Set<Int>): ByteArray {
            val out = ByteArrayOutputStream()
            out.write("%PDF-1.5\n".toByteArray(Charsets.ISO_8859_1))
            val objStmNum = objects.lastKey() + 1
            val xrefNum = objStmNum + 1
            val header = StringBuilder()
            val body = ByteArrayOutputStream()
            val packedList = packed.sorted()
            for (num in packedList) {
                header.append("$num ${body.size()} ")
                body.write(objects.getValue(num))
                body.write(' '.code)
            }
            val headerBytes = header.toString().toByteArray(Charsets.ISO_8859_1)
            val objStm = deflate(headerBytes + body.toByteArray())
            val offsets = HashMap<Int, Int>()
            fun write(num: Int, bytes: ByteArray) {
                offsets[num] = out.size()
                out.write("$num 0 obj\n".toByteArray(Charsets.ISO_8859_1))
                out.write(bytes)
                out.write("\nendobj\n".toByteArray(Charsets.ISO_8859_1))
            }
            for ((num, bytes) in objects) if (num !in packed) write(num, bytes)
            write(
                objStmNum,
                "<< /Type /ObjStm /N ${packedList.size} /First ${headerBytes.size} /Filter /FlateDecode /Length ${objStm.size} >>\nstream\n"
                    .toByteArray(Charsets.ISO_8859_1) + objStm + "\nendstream".toByteArray(Charsets.ISO_8859_1),
            )
            val xrefOffset = out.size()
            // Rows of [type(1) field2(4) field3(2)], each prefixed with PNG filter 2 (Up).
            val rows = ArrayList<ByteArray>()
            for (num in 0..xrefNum) {
                val row = ByteArray(7)
                when {
                    num == xrefNum -> fill(row, 1, xrefOffset.toLong(), 0)
                    num in packed -> fill(row, 2, objStmNum.toLong(), packedList.indexOf(num))
                    offsets[num] != null -> fill(row, 1, offsets.getValue(num).toLong(), 0)
                    else -> fill(row, 0, 0, 0)
                }
                rows += row
            }
            val predicted = ByteArrayOutputStream()
            var previous = ByteArray(7)
            for (row in rows) {
                predicted.write(2)
                for (i in row.indices) predicted.write((row[i] - previous[i]) and 0xFF)
                previous = row
            }
            val xrefData = deflate(predicted.toByteArray())
            out.write("$xrefNum 0 obj\n".toByteArray(Charsets.ISO_8859_1))
            out.write(
                ("<< /Type /XRef /Size ${xrefNum + 1} /W [1 4 2] /Root 1 0 R /Filter /FlateDecode " +
                    "/DecodeParms << /Predictor 12 /Columns 7 >> /Length ${xrefData.size} >>\nstream\n")
                    .toByteArray(Charsets.ISO_8859_1),
            )
            out.write(xrefData)
            out.write("\nendstream\nendobj\nstartxref\n$xrefOffset\n%%EOF\n".toByteArray(Charsets.ISO_8859_1))
            return out.toByteArray()
        }

        private fun fill(row: ByteArray, type: Int, second: Long, third: Int) {
            row[0] = type.toByte()
            for (i in 0 until 4) row[1 + i] = (second shr (8 * (3 - i))).toByte()
            row[5] = (third shr 8).toByte()
            row[6] = third.toByte()
        }
    }

    /** Catalog 1, page tree 2 (with a nested /Pages node 3) and pages 4, 5 and 6. */
    private fun TestPdf.addPages(outlines: String? = "/Outlines 10 0 R", extra: String = "") {
        obj(1, "<< /Type /Catalog /Pages 2 0 R ${outlines.orEmpty()} $extra >>")
        obj(2, "<< /Type /Pages /Kids [4 0 R 3 0 R] /Count 3 >>")
        obj(3, "<< /Type /Pages /Parent 2 0 R /Kids [5 0 R 6 0 R] /Count 2 >>")
        obj(4, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] >>")
        obj(5, "<< /Type /Page /Parent 3 0 R /MediaBox [0 0 612 792] >>")
        obj(6, "<< /Type /Page /Parent 3 0 R /MediaBox [0 0 612 792] >>")
    }

    /** Intro (page 1), Part one (page 2) holding Section 1.1 (page 3, by GoTo action), and a web link. */
    private fun TestPdf.addOutline(title: (Int, String) -> String = { _, text -> "($text)" }) {
        obj(10, "<< /Type /Outlines /First 11 0 R /Last 14 0 R /Count 4 >>")
        obj(11, "<< /Title ${title(11, "Intro")} /Parent 10 0 R /Next 12 0 R /Dest [4 0 R /XYZ 0 792 0] >>")
        obj(12, "<< /Title ${title(12, "Part one")} /Parent 10 0 R /Prev 11 0 R /Next 14 0 R /First 13 0 R /Last 13 0 R /Count 1 /Dest [5 0 R /Fit] >>")
        obj(13, "<< /Title ${title(13, "Section 1.1")} /Parent 12 0 R /A << /S /GoTo /D [6 0 R /FitH 700] >> >>")
        obj(14, "<< /Title ${title(14, "Website")} /Parent 10 0 R /Prev 12 0 R /A << /S /URI /URI (https://example.com) >> >>")
    }

    private val expected = listOf(
        PdfOutlineEntry("Intro", 0, 0),
        PdfOutlineEntry("Part one", 0, 1),
        // /FitH 700 on a 792-point page: 92 points down.
        PdfOutlineEntry("Section 1.1", 1, 2, 92f),
        PdfOutlineEntry("Website", 0, -1),
    )

    private fun read(bytes: ByteArray, password: String? = null, pageCount: Int = 3) =
        PdfOutline.read(ByteBuffer.wrap(bytes), password, pageCount)

    // ---- Structure ----

    @Test
    fun readsNestedOutlineWithExplicitDestinationsAndActions() {
        val pdf = TestPdf().apply {
            addPages()
            addOutline()
        }
        assertEquals(expected, read(pdf.build()))
    }

    @Test
    fun noOutlineGivesNothing() {
        val pdf = TestPdf().apply { addPages(outlines = null) }
        assertEquals(emptyList<PdfOutlineEntry>(), read(pdf.build()))
    }

    @Test
    fun notAPdfGivesNothing() {
        assertEquals(emptyList<PdfOutlineEntry>(), read("Just some text, not a PDF.".toByteArray()))
        assertEquals(emptyList<PdfOutlineEntry>(), read(ByteArray(0)))
    }

    @Test
    fun pagesPastTheDocumentGoNowhere() {
        val pdf = TestPdf().apply {
            addPages()
            addOutline()
        }
        assertEquals(listOf(0, -1, -1, -1), read(pdf.build(), pageCount = 1).map { it.page })
    }

    @Test
    fun readsNamedDestinationsFromTheNameTreeAndTheOldDictionary() {
        val pdf = TestPdf().apply {
            addPages(extra = "/Names << /Dests 20 0 R >> /Dests 23 0 R")
            obj(10, "<< /First 11 0 R >>")
            obj(11, "<< /Title (By string) /Next 12 0 R /Dest (chapter-two) >>")
            obj(12, "<< /Title (By action) /Next 13 0 R /A << /S /GoTo /D (chapter-three) >> >>")
            obj(13, "<< /Title (By name) /Dest /Old >>")
            // A name tree with two leaves, the second holding a dictionary with /D.
            obj(20, "<< /Kids [21 0 R 22 0 R] >>")
            obj(21, "<< /Limits [(a) (chapter-two)] /Names [(a) [4 0 R /Fit] (chapter-two) [5 0 R /Fit]] >>")
            obj(22, "<< /Limits [(chapter-three) (z)] /Names [(chapter-three) << /D [6 0 R /Fit] >>] >>")
            obj(23, "<< /Old [6 0 R /XYZ null null null] >>")
        }
        assertEquals(
            listOf(PdfOutlineEntry("By string", 0, 1), PdfOutlineEntry("By action", 0, 2), PdfOutlineEntry("By name", 0, 2)),
            read(pdf.build()),
        )
    }

    @Test
    fun readsCrossReferenceStreamsAndObjectStreams() {
        val pdf = TestPdf().apply {
            addPages()
            addOutline()
        }
        assertEquals(expected, read(pdf.buildWithStreams(packed = setOf(2, 3, 5, 10, 11, 12, 13))))
    }

    @Test
    fun theNewestIncrementalUpdateWins() {
        val pdf = TestPdf().apply {
            addPages()
            addOutline()
        }
        val original = pdf.build()
        val originalXref = String(original, Charsets.ISO_8859_1).lastIndexOf("xref\n0 ")
        // Append an update that renames "Intro" (object 11).
        val update = ByteArrayOutputStream()
        update.write(original)
        val offset = update.size()
        update.write("11 0 obj\n<< /Title (Welcome) /Next 12 0 R /Dest [4 0 R /Fit] >>\nendobj\n".toByteArray())
        val xref = update.size()
        update.write(
            ("xref\n11 1\n%010d 00000 n \ntrailer\n<< /Size 15 /Root 1 0 R /Prev $originalXref >>\nstartxref\n$xref\n%%%%EOF\n")
                .format(offset).toByteArray(),
        )
        assertEquals(listOf("Welcome", "Part one", "Section 1.1", "Website"), read(update.toByteArray()).map { it.title })
    }

    @Test
    fun findsObjectsWhenTheCrossReferenceIsBroken() {
        val pdf = TestPdf().apply {
            addPages()
            addOutline()
        }
        assertEquals(expected, read(pdf.build(startxrefOverride = 999_999)))
        // Offsets that point at the wrong place are caught too.
        val shifted = "  ".toByteArray() + pdf.build()
        assertEquals(expected, read(shifted))
    }

    @Test
    fun stopsAtLoops() {
        val pdf = TestPdf().apply {
            addPages()
            obj(10, "<< /First 11 0 R >>")
            obj(11, "<< /Title (One) /Next 12 0 R /First 11 0 R /Dest [4 0 R /Fit] >>")
            obj(12, "<< /Title (Two) /Next 11 0 R /Dest [5 0 R /Fit] >>")
        }
        assertEquals(listOf(PdfOutlineEntry("One", 0, 0), PdfOutlineEntry("Two", 0, 1)), read(pdf.build()))
    }

    @Test
    fun itemsWithoutTitlesHandTheirChildrenUp() {
        val pdf = TestPdf().apply {
            addPages()
            obj(10, "<< /First 11 0 R >>")
            obj(11, "<< /Title () /First 12 0 R /Dest [4 0 R /Fit] >>")
            obj(12, "<< /Title (Child) /Dest [5 0 R /Fit] >>")
        }
        assertEquals(listOf(PdfOutlineEntry("Child", 0, 1)), read(pdf.build()))
    }

    // ---- Links ----

    @Test
    fun readsLinkAnnotations() {
        val pdf = TestPdf().apply {
            obj(1, "<< /Type /Catalog /Pages 2 0 R /Dests << /Old [6 0 R /XYZ 0 500 0] >> >>")
            obj(2, "<< /Type /Pages /Kids [4 0 R 3 0 R] /Count 3 >>")
            // Page 2 and 3 inherit their MediaBox and rotation from this node.
            obj(3, "<< /Type /Pages /Parent 2 0 R /Kids [5 0 R 6 0 R] /Count 2 /MediaBox [0 0 612 792] /Rotate 90 >>")
            obj(4, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Annots [10 0 R 11 0 R 12 0 R 13 0 R 14 0 R] >>")
            obj(5, "<< /Type /Page /Parent 3 0 R /CropBox [10 20 610 790] /Annots [15 0 R] >>")
            obj(6, "<< /Type /Page /Parent 3 0 R /Rotate 0 >>")
            obj(10, "<< /Type /Annot /Subtype /Link /Rect [100 700 200 712] /Dest /Old >>")
            obj(11, "<< /Type /Annot /Subtype /Link /Rect [50 20 10 10] /A << /S /URI /URI (https://example.com/a) >> >>")
            obj(
                12,
                "<< /Type /Annot /Subtype /Link /Rect [0 0 1 1] /A << /S /GoTo /D [5 0 R /FitH 400] >> " +
                    "/QuadPoints [100 600 200 600 100 588 200 588 50 576 150 576 50 564 150 564] >>",
            )
            obj(13, "<< /Type /Annot /Subtype /Text /Rect [0 0 10 10] /Contents (A note) >>")
            obj(14, "<< /Type /Annot /Subtype /Link /Rect [0 0 10 10] /A << /S /JavaScript /JS (app.alert(1)) >> >>")
            obj(15, "<< /Type /Annot /Subtype /Link /Rect [100 700 200 712] /Dest [4 0 R /Fit] >>")
        }
        val navigation = PdfNavigation.open(ByteBuffer.wrap(pdf.build()), pageCount = 3)!!
        assertEquals(
            listOf(
                PdfPageLink(listOf(PdfBox(100f, 80f, 200f, 92f)), PdfLinkDestination.Page(2, 292f)),
                // A Rect may list its corners either way round.
                PdfPageLink(listOf(PdfBox(10f, 772f, 50f, 782f)), PdfLinkDestination.Address("https://example.com/a")),
                // One box per line, from QuadPoints. Page 2 is turned 90°, so /FitH says nothing about how far down.
                PdfPageLink(
                    listOf(PdfBox(100f, 192f, 200f, 204f), PdfBox(50f, 216f, 150f, 228f)),
                    PdfLinkDestination.Page(1, null),
                ),
            ),
            navigation.links(0),
        )
        // Turned 90° clockwise inside a crop box: the shown page is 770 wide, the box's left edge is the old bottom.
        assertEquals(
            listOf(PdfPageLink(listOf(PdfBox(680f, 90f, 692f, 190f)), PdfLinkDestination.Page(0, null))),
            navigation.links(1),
        )
        assertEquals(emptyList<PdfPageLink>(), navigation.links(2))
        assertEquals(emptyList<PdfPageLink>(), navigation.links(7))
    }

    // ---- Text ----

    @Test
    fun decodesTitleEncodings() {
        fun decode(bytes: ByteArray) = PdfOutline.decodeText(PdfString(bytes))
        assertEquals("Évian ☃", decode(byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + "Évian ☃".toByteArray(Charsets.UTF_16BE)))
        assertEquals("Ünïcode", decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Ünïcode".toByteArray()))
        // PDFDocEncoding: 0x80 is a bullet, 0x92 the trademark sign, 0xA0 the euro sign.
        assertEquals("• Brand™ €5", decode(byteArrayOf(0x80.toByte(), 0x20, 0x42, 0x72, 0x61, 0x6E, 0x64, 0x92.toByte(), 0x20, 0xA0.toByte(), 0x35)))
        assertEquals("Line one Line two", decode("  Line one\r\n\tLine   two ".toByteArray()))
        // A language tag (ESC lang ESC) inside UTF-16 is not text.
        assertEquals("Hello", decode(byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + "\u001Ben\u001BHello".toByteArray(Charsets.UTF_16BE)))
    }

    @Test
    fun readsEscapesInLiteralStrings() {
        val pdf = TestPdf().apply {
            addPages()
            obj(10, "<< /First 11 0 R >>")
            obj(11, "<< /Title (A \\(nested\\) \\101\\102 (pair) wrapped\\\nline) /Dest [4 0 R /Fit] >>")
        }
        assertEquals("A (nested) AB (pair) wrappedline", read(pdf.build()).single().title)
    }

    // ---- Encryption ----

    private val fileId = ByteArray(16) { (it * 7 + 3).toByte() }
    private val idEntry = "/ID [<${hex(fileId)}> <${hex(fileId)}>]"

    @Test
    fun readsRc4WithTheEmptyUserPassword() {
        // Revision 3, 128-bit RC4: the usual "can't print or copy" PDF.
        val params = rc4Params(revision = 3, length = 16, userPassword = "", ownerPassword = "owner")
        val key = PdfCrypt.fileKey(params, PdfCrypt.padPassword(""))
        val pdf = TestPdf().apply {
            addPages()
            addOutline { num, text -> "<${hex(PdfCrypt.rc4(PdfCrypt.objectKey(key, num, 0, aes = false), text.toByteArray()))}>" }
            obj(
                30,
                "<< /Filter /Standard /V 2 /R 3 /Length 128 /P ${params.permissions} " +
                    "/O <${hex(params.owner)}> /U <${hex(params.user)}> >>",
            )
        }
        assertEquals(expected, read(pdf.build("/Encrypt 30 0 R $idEntry")))
    }

    @Test
    fun readsAes128WithTheUserOrOwnerPassword() {
        val params = rc4Params(revision = 4, length = 16, userPassword = "secret", ownerPassword = "boss")
        val key = PdfCrypt.fileKey(params, PdfCrypt.padPassword("secret"))
        val pdf = TestPdf().apply {
            addPages()
            addOutline { num, text -> "<${hex(aesEncrypt(PdfCrypt.objectKey(key, num, 0, aes = true), text.toByteArray()))}>" }
            obj(
                30,
                "<< /Filter /Standard /V 4 /R 4 /Length 128 /CF << /StdCF << /CFM /AESV2 /Length 16 >> >> " +
                    "/StmF /StdCF /StrF /StdCF /P ${params.permissions} /O <${hex(params.owner)}> /U <${hex(params.user)}> >>",
            )
        }
        val bytes = pdf.build("/Encrypt 30 0 R $idEntry")
        assertEquals(expected, read(bytes, password = "secret"))
        assertEquals(expected, read(bytes, password = "boss"))
        assertEquals(emptyList<PdfOutlineEntry>(), read(bytes, password = "wrong"))
        assertEquals(emptyList<PdfOutlineEntry>(), read(bytes))
    }

    @Test
    fun readsAes256Revision6() {
        val fileKey = ByteArray(32) { (it * 13 + 5).toByte() }
        val userSalts = ByteArray(16) { (it + 40).toByte() }
        val ownerSalts = ByteArray(16) { (it + 90).toByte() }
        val pw = "pässword".toByteArray(Charsets.UTF_8)
        val validation = userSalts.copyOf(8)
        val keySalt = userSalts.copyOfRange(8, 16)
        val u = PdfCrypt.hashR6(6, pw, validation, ByteArray(0)) + validation + keySalt
        val ue = PdfCrypt.aesCbc(Cipher.ENCRYPT_MODE, PdfCrypt.hashR6(6, pw, keySalt, ByteArray(0)), ByteArray(16), fileKey)
        val opw = "owner".toByteArray()
        val o = PdfCrypt.hashR6(6, opw, ownerSalts.copyOf(8), u) + ownerSalts
        val oe = PdfCrypt.aesCbc(Cipher.ENCRYPT_MODE, PdfCrypt.hashR6(6, opw, ownerSalts.copyOfRange(8, 16), u), ByteArray(16), fileKey)
        val pdf = TestPdf().apply {
            addPages()
            addOutline { _, text -> "<${hex(aesEncrypt(fileKey, text.toByteArray()))}>" }
            obj(
                30,
                "<< /Filter /Standard /V 5 /R 6 /Length 256 /CF << /StdCF << /CFM /AESV3 /Length 32 >> >> " +
                    "/StmF /StdCF /StrF /StdCF /P -4 /O <${hex(o)}> /U <${hex(u)}> /OE <${hex(oe)}> /UE <${hex(ue)}> >>",
            )
        }
        val bytes = pdf.build("/Encrypt 30 0 R $idEntry")
        assertEquals(expected, read(bytes, password = "pässword"))
        assertEquals(expected, read(bytes, password = "owner"))
        assertTrue(read(bytes, password = "nope").isEmpty())
    }

    private fun rc4Params(revision: Int, length: Int, userPassword: String, ownerPassword: String): PdfCrypt.Rc4Params {
        // Algorithm 3: /O is the padded user password encrypted with a key made from the owner password.
        val ownerKey = PdfCrypt.ownerRc4Key(revision, length, PdfCrypt.padPassword(ownerPassword))
        var owner = PdfCrypt.rc4(ownerKey, PdfCrypt.padPassword(userPassword))
        for (i in 1..19) owner = PdfCrypt.rc4(ByteArray(ownerKey.size) { (ownerKey[it].toInt() xor i).toByte() }, owner)
        val draft = PdfCrypt.Rc4Params(revision, length, owner, ByteArray(32), -1084, fileId, encryptMetadata = true)
        val key = PdfCrypt.fileKey(draft, PdfCrypt.padPassword(userPassword))
        return PdfCrypt.Rc4Params(revision, length, owner, PdfCrypt.userValue(revision, key, fileId), -1084, fileId, true)
    }

    private fun aesEncrypt(key: ByteArray, data: ByteArray): ByteArray {
        val iv = ByteArray(16) { (it * 3).toByte() }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return iv + cipher.doFinal(data)
    }

    private companion object {
        fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }

        fun deflate(data: ByteArray): ByteArray {
            val deflater = Deflater()
            deflater.setInput(data)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val chunk = ByteArray(4096)
            while (!deflater.finished()) out.write(chunk, 0, deflater.deflate(chunk))
            deflater.end()
            return out.toByteArray()
        }
    }
}
