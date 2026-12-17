package com.vabxsen.caden.data.files.pdf

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/** One entry of a PDF's outline ("bookmarks"): its title, how deeply it is nested (0 = top) and its place. */
data class PdfOutlineEntry(
    val title: String,
    val level: Int,
    /** 0-based, or -1 when the entry goes nowhere in this file (a web link, another file, a broken target). */
    val page: Int,
    /** How far down that page it goes, in points from the top; null for the top of the page. */
    val y: Float? = null,
)

/** A box on a page, in points from the page's top-left corner as shown (after the page's own rotation). */
data class PdfBox(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** Where a link annotation goes. */
sealed interface PdfLinkDestination {
    /** Page [page] (0-based) of this file, [y] points from its top (null: the top). */
    data class Page(val page: Int, val y: Float?) : PdfLinkDestination

    /** An address (web, email, phone), exactly as the file gives it. */
    data class Address(val uri: String) : PdfLinkDestination
}

/** A link on a page: its boxes (one per line it spans) and where it goes. */
data class PdfPageLink(val boxes: List<PdfBox>, val destination: PdfLinkDestination)

/**
 * A PDF's outline and link annotations, read without a PDF library (the user's choice, Dec 15, 2026): Android's
 * `PdfRenderer` has no outline API, and its link API needs Android 15 (or the S extension 13) and misses links to
 * named destinations, which Chrome and Word write. Only the objects these need are read: the catalog, the page
 * tree, the outline items, a page's annotations and the named destinations.
 *
 * Not thread-safe on its own, so every call is synchronized. Any damage past what was read gives partial results.
 */
class PdfNavigation private constructor(private val file: PdfFile, private val pageCount: Int) {

    private val catalog = file.dict(file.trailer["Root"])

    /** The page tree: each page's object and the attributes it inherits, read the first time they are needed. */
    private val pageTree: PageTree by lazy { readPageTree() }

    /** Named destinations, from the /Dests name tree (PDF 1.2+) and the older /Dests dictionary. */
    private val namedDests: Map<String, Any?> by lazy { readNamedDests() }

    /** The outline; empty if the file has none. */
    @Synchronized
    fun outline(): List<PdfOutlineEntry> {
        val entries = ArrayList<PdfOutlineEntry>()
        guarded {
            val outlines = file.dict(catalog?.get("Outlines")) ?: return@guarded
            readItems(outlines["First"], 0, HashSet(), entries)
        }
        return entries
    }

    /** The link annotations on page [index] (0-based) that go somewhere: a page of this file or an address. */
    @Synchronized
    fun links(index: Int): List<PdfPageLink> {
        val links = ArrayList<PdfPageLink>()
        guarded {
            val ref = pageTree.refs.getOrNull(index) ?: return@guarded
            val page = file.dict(ref) ?: return@guarded
            val geometry = geometry(index, page)
            val annots = file.array(page["Annots"]) ?: return@guarded
            for (item in annots.take(MAX_ANNOTATIONS)) {
                val annot = file.dict(item) ?: continue
                if (file.name(annot["Subtype"]) != "Link") continue
                val destination = linkDestination(annot) ?: continue
                val boxes = quadBoxes(file.array(annot["QuadPoints"]), geometry)
                    ?: rectBox(file.array(annot["Rect"]), geometry)?.let { listOf(it) }
                    ?: continue
                links += PdfPageLink(boxes, destination)
            }
        }
        return links
    }

    /** Runs [block], keeping whatever it added before a damaged object or a hostile nesting stopped it. */
    private inline fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (_: RuntimeException) {
            // Damaged past this point: keep what was read.
        } catch (_: StackOverflowError) {
            // Only a hostile file nests this deep.
        }
    }

    private fun readItems(first: Any?, level: Int, visited: MutableSet<Int>, out: MutableList<PdfOutlineEntry>) {
        var node = first
        var steps = 0
        while (node != null && out.size < MAX_ENTRIES && steps++ < MAX_ENTRIES) {
            // Outline items always come by reference; one seen before means a loop.
            val ref = node as? PdfRef ?: break
            if (!visited.add(ref.num)) break
            val item = file.dict(ref) ?: break
            val title = PdfOutline.decodeText(file.resolve(item["Title"]))
            // An item without a title can't be shown; its children move up a level.
            var childLevel = level
            if (title.isNotEmpty()) {
                val place = itemDestination(item)
                out += PdfOutlineEntry(title, level, place?.page ?: -1, place?.y)
                childLevel = level + 1
            }
            if (childLevel < MAX_LEVEL) readItems(item["First"], childLevel, visited, out)
            node = item["Next"]
        }
    }

    /** Where an outline item goes: its /Dest, or the destination of its GoTo action. */
    private fun itemDestination(item: Map<String, Any?>): PdfLinkDestination.Page? {
        val destination = item["Dest"] ?: file.dict(item["A"])?.let { action ->
            if (file.name(action["S"]) == "GoTo") action["D"] else null
        }
        return destination(destination, 0)
    }

    /** Where a link annotation goes: /Dest, a GoTo action, or a URI action. Other actions are left out. */
    private fun linkDestination(annot: Map<String, Any?>): PdfLinkDestination? {
        annot["Dest"]?.let { return destination(it, 0) }
        val action = file.dict(annot["A"]) ?: return null
        return when (file.name(action["S"])) {
            "GoTo" -> destination(action["D"], 0)
            "URI" -> (file.resolve(action["URI"]) as? PdfString)?.let { uriText(it.bytes) }
                ?.takeIf { it.isNotEmpty() && it.length <= MAX_URI_LENGTH }
                ?.let { PdfLinkDestination.Address(it) }
            else -> null
        }
    }

    /** A destination: `[page /XYZ left top zoom]` and its kin, or a name or string looked up in the named ones. */
    private fun destination(value: Any?, depth: Int): PdfLinkDestination.Page? {
        if (depth > MAX_DEST_DEPTH) return null
        return when (val resolved = file.resolve(value)) {
            is List<*> -> explicitDestination(resolved)
            is PdfName -> destination(namedDests[resolved.name], depth + 1)
            is PdfString -> destination(namedDests[String(resolved.bytes, Charsets.ISO_8859_1)], depth + 1)
            // A named destination may be a dictionary holding the array as /D.
            is Map<*, *> -> destination(resolved["D"], depth + 1)
            else -> null
        }
    }

    private fun explicitDestination(array: List<*>): PdfLinkDestination.Page? {
        // Local files should name the page object; some name its number instead.
        val index = when (val target = array.firstOrNull()) {
            is PdfRef -> pageTree.indexOf[target.num]
            is Long -> target.toInt()
            else -> null
        }?.takeIf { it in 0 until minOf(pageCount, pageTree.refs.size) } ?: return null
        fun number(at: Int): Float? = number(file.resolve(array.getOrNull(at)))
        // left and top in the page's own space, per the destination's kind.
        val (left, top) = when (file.name(array.getOrNull(1))) {
            "XYZ" -> number(2) to number(3)
            "FitH", "FitBH" -> null to number(2)
            "FitV", "FitBV" -> number(2) to null
            "FitR" -> number(2) to number(5)
            else -> null to null
        }
        val y = file.dict(pageTree.refs[index])?.let { geometry(index, it).yOf(left, top) }
        return PdfLinkDestination.Page(index, y?.takeIf { it > 0f })
    }

    /** The page's visible box (CropBox within MediaBox) and rotation, inherited down the page tree. */
    private fun geometry(index: Int, page: Map<String, Any?>): Geometry {
        val inherited = pageTree.inherited.getOrNull(index)
        val media = numbers(file.array(page["MediaBox"]) ?: inherited?.mediaBox)?.takeIf { it.size == 4 }
            ?: DEFAULT_MEDIA_BOX
        val crop = numbers(file.array(page["CropBox"]) ?: inherited?.cropBox)?.takeIf { it.size == 4 }
        var (llx, lly, urx, ury) = normalized(media)
        if (crop != null) {
            val (cllx, clly, curx, cury) = normalized(crop)
            // A crop box outside the media box is ignored, as viewers do.
            if (cllx < urx && curx > llx && clly < ury && cury > lly) {
                llx = maxOf(llx, cllx)
                lly = maxOf(lly, clly)
                urx = minOf(urx, curx)
                ury = minOf(ury, cury)
            }
        }
        val rotate = (number(file.resolve(page["Rotate"] ?: inherited?.rotate))?.toInt() ?: 0)
        return Geometry(llx, lly, urx, ury, Math.floorMod(rotate / 90 * 90, 360))
    }

    private fun rectBox(rect: List<Any?>?, geometry: Geometry): PdfBox? {
        val values = numbers(rect)?.takeIf { it.size == 4 } ?: return null
        return geometry.box(values[0], values[1], values[2], values[3])
    }

    /** QuadPoints: each group of eight numbers is a quadrilateral; its bounding box is one line of the link. */
    private fun quadBoxes(quads: List<Any?>?, geometry: Geometry): List<PdfBox>? {
        val values = numbers(quads)?.takeIf { it.size >= 8 && it.size % 8 == 0 } ?: return null
        return (0 until values.size / 8).take(MAX_QUADS).map { quad ->
            val xs = (0 until 4).map { values[quad * 8 + it * 2] }
            val ys = (0 until 4).map { values[quad * 8 + it * 2 + 1] }
            geometry.box(xs.min(), ys.min(), xs.max(), ys.max())
        }.filter { it.right > it.left && it.bottom > it.top }.takeIf { it.isNotEmpty() }
    }

    private fun numbers(values: List<Any?>?): List<Float>? =
        values?.map { number(file.resolve(it)) ?: return null }

    private fun readPageTree(): PageTree {
        val refs = ArrayList<PdfRef?>()
        val inherited = ArrayList<Inherited?>()
        val indexOf = HashMap<Int, Int>()
        val seen = HashSet<Int>()
        fun walk(node: Any?, from: Inherited?, depth: Int) {
            if (depth > MAX_TREE_DEPTH || refs.size >= MAX_PAGES) return
            val ref = node as? PdfRef
            if (ref != null && !seen.add(ref.num)) return
            val dict = file.dict(node) ?: return
            val kids = file.array(dict["Kids"])
            val type = file.name(dict["Type"])
            if (type == "Pages" || (type != "Page" && kids != null)) {
                // Attributes set on a Pages node pass down to the pages under it.
                val passed = Inherited(
                    mediaBox = file.array(dict["MediaBox"]) ?: from?.mediaBox,
                    cropBox = file.array(dict["CropBox"]) ?: from?.cropBox,
                    rotate = dict["Rotate"] ?: from?.rotate,
                ).takeIf { it.mediaBox != null || it.cropBox != null || it.rotate != null }
                kids?.forEach { walk(it, passed, depth + 1) }
            } else {
                if (ref != null) indexOf[ref.num] = refs.size
                refs += ref
                inherited += from
            }
        }
        walk(catalog?.get("Pages"), null, 0)
        return PageTree(refs, inherited, indexOf)
    }

    private fun readNamedDests(): Map<String, Any?> {
        val map = HashMap<String, Any?>()
        // PDF 1.1: a dictionary of names.
        file.dict(catalog?.get("Dests"))?.forEach { (name, value) -> map[name] = value }
        // PDF 1.2 and later: a name tree keyed by strings.
        val tree = file.dict(file.dict(catalog?.get("Names"))?.get("Dests")) ?: return map
        val seen = HashSet<Int>()
        fun walk(node: Any?, depth: Int) {
            if (depth > MAX_TREE_DEPTH || map.size >= MAX_NAMED_DESTS) return
            val ref = node as? PdfRef
            if (ref != null && !seen.add(ref.num)) return
            val dict = file.dict(node) ?: return
            file.array(dict["Names"])?.let { names ->
                for (i in 0 until names.size / 2) {
                    val key = file.resolve(names[2 * i]) as? PdfString ?: continue
                    map.putIfAbsent(String(key.bytes, Charsets.ISO_8859_1), names[2 * i + 1])
                }
            }
            file.array(dict["Kids"])?.forEach { walk(it, depth + 1) }
        }
        walk(tree, 0)
        return map
    }

    /** Page attributes a Pages node passes down. */
    private class Inherited(val mediaBox: List<Any?>?, val cropBox: List<Any?>?, val rotate: Any?)

    /** Each page's object (in order), what it inherits, and object number to page index. */
    private class PageTree(val refs: List<PdfRef?>, val inherited: List<Inherited?>, val indexOf: Map<Int, Int>)

    /** A page's visible box in its own space (y up), and its rotation (clockwise, 0, 90, 180 or 270). */
    private class Geometry(val llx: Float, val lly: Float, val urx: Float, val ury: Float, val rotate: Int) {
        private val width get() = urx - llx
        private val height get() = ury - lly

        /** A point of the page's own space as shown: points from the top-left corner, after rotation. */
        private fun shown(x: Float, y: Float): Pair<Float, Float> {
            val u = x - llx
            val v = ury - y
            return when (rotate) {
                90 -> (height - v) to u
                180 -> (width - u) to (height - v)
                270 -> v to (width - u)
                else -> u to v
            }
        }

        fun box(x1: Float, y1: Float, x2: Float, y2: Float): PdfBox {
            val (ax, ay) = shown(x1, y1)
            val (bx, by) = shown(x2, y2)
            return PdfBox(minOf(ax, bx), minOf(ay, by), maxOf(ax, bx), maxOf(ay, by))
        }

        /** How far down the shown page a destination's [left] / [top] lands; null when it doesn't say. */
        fun yOf(left: Float?, top: Float?): Float? = when (rotate) {
            90 -> left?.let { it - llx }
            180 -> top?.let { it - lly }
            270 -> left?.let { width - (it - llx) }
            else -> top?.let { ury - it }
        }
    }

    companion object {
        /** Outlines longer than this are cut off. */
        const val MAX_ENTRIES = 5_000

        /** Entries nested deeper than this are left out. */
        const val MAX_LEVEL = 12

        /** Annotations read per page, and lines per link. */
        private const val MAX_ANNOTATIONS = 2_000
        private const val MAX_QUADS = 64
        private const val MAX_URI_LENGTH = 8_192
        private const val MAX_DEST_DEPTH = 4
        private const val MAX_TREE_DEPTH = 64
        private const val MAX_PAGES = 1_000_000
        private const val MAX_NAMED_DESTS = 200_000

        /** US Letter, for a page without a MediaBox (which a valid file can't have). */
        private val DEFAULT_MEDIA_BOX = listOf(0f, 0f, 612f, 792f)

        /**
         * Opens the PDF in [data], with [password] if it needs one. [pageCount] is the number of pages the renderer
         * found; destinations past it go nowhere. Null if the file can't be read or the password is wrong.
         */
        fun open(data: ByteBuffer, password: String? = null, pageCount: Int = Int.MAX_VALUE): PdfNavigation? = try {
            PdfFile.open(data, password)?.let { PdfNavigation(it, pageCount) }
        } catch (_: RuntimeException) {
            null
        } catch (_: StackOverflowError) {
            null
        }

        private fun number(value: Any?): Float? = when (value) {
            is Long -> value.toFloat()
            is Double -> value.toFloat().takeIf { it.isFinite() }
            else -> null
        }

        private fun normalized(box: List<Float>): List<Float> =
            listOf(minOf(box[0], box[2]), minOf(box[1], box[3]), maxOf(box[0], box[2]), maxOf(box[1], box[3]))

        /** URIs should be 7-bit ASCII; some files put UTF-8 there, and a few Latin-1. */
        private fun uriText(bytes: ByteArray): String {
            val text = try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
            } catch (_: CharacterCodingException) {
                String(bytes, Charsets.ISO_8859_1)
            }
            return text.trim().filter { it >= ' ' }
        }
    }
}
