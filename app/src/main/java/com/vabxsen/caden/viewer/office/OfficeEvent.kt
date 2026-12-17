package com.vabxsen.caden.viewer.office

import com.vabxsen.caden.data.files.FileError
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/** Which page shows a file, and how it reads it. */
enum class OfficeFormat(
    /** The page under `assets/viewer/`. */
    val page: String,
    /** `format` in the page's config. */
    val configName: String,
) {
    DOCX("docx.html", "docx"),
    XLSX("sheet.html", "xlsx"),
    XLS("sheet.html", "xls"),
    CSV("sheet.html", "csv"),
    PPTX("slides.html", "pptx"),
    EPUB("epub.html", "epub"),
    ;

    /** Pages stacked down the screen, with the page pill; a tap shows or hides the bars. */
    val paged: Boolean get() = this == DOCX || this == PPTX

    /** Spreadsheets: the sheet between the top bar and the sheet tabs. */
    val sheet: Boolean get() = this == XLSX || this == XLS || this == CSV
}

/** One entry in an EPUB's table of contents or a Word document's headings. [level] is 0 at the top and goes up with nesting. */
data class Chapter(val label: String, val level: Int)

/** Something a viewer page reported, from the page or from the WebView itself. */
sealed interface OfficeEvent {
    /**
     * The file is on screen. Word and PowerPoint give a page (slide) count; sheets give their tab names and the
     * one showing; an EPUB gives its chapters and Word its headings.
     */
    data class Loaded(
        val pageCount: Int?,
        val sheets: List<String>,
        val activeSheet: Int,
        val chapters: List<Chapter> = emptyList(),
    ) : OfficeEvent

    /**
     * An EPUB turned a page: [position] is an EPUB CFI, [fraction] how far through the book (0 to 1), and
     * [chapter] the index in the chapter list (-1 before the first). [turned] when the reader turned the page
     * (a swipe or an edge tap), rather than the book moving by itself (opening, rotating).
     */
    data class Located(val position: String, val fraction: Float, val chapter: Int, val turned: Boolean = false) : OfficeEvent

    /** The page couldn't show the file. */
    data class Failed(val error: FileError) : OfficeEvent

    /**
     * Word scrolled: [page] is under the middle of the screen, [topPage] + [fraction] is the exact spot.
     * [heading] is the heading being read (-1 before the first), sent only when it changes.
     */
    data class Scrolled(val page: Int, val topPage: Int, val fraction: Float, val heading: Int? = null) : OfficeEvent

    /** A tap on a Word page (shows or hides the top bar). */
    data object Tapped : OfficeEvent

    /** The spreadsheet switched tabs by itself (to show a search match). */
    data class SheetShown(val index: Int) : OfficeEvent

    /** Search results: [current] is 0-based, or -1 when there are no matches. */
    data class SearchResult(val current: Int, val total: Int, val capped: Boolean) : OfficeEvent

    /** The WebView's renderer stopped: it crashed, or Android killed it to free memory. */
    data class RendererGone(val crashed: Boolean) : OfficeEvent

    /** No usable Android System WebView on this device. */
    data object WebViewUnavailable : OfficeEvent

    /** Printing didn't start: the sheet is too big to print ([tooLarge]), or the print service refused. */
    data class PrintFailed(val tooLarge: Boolean) : OfficeEvent

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Longer chapter titles are cut; deeper nesting is shown at this depth. */
        private const val MAX_CHAPTER_LABEL = 200
        private const val MAX_CHAPTER_LEVEL = 4

        /** A CFI is short; anything this long isn't one (and won't be stored). */
        private const val MAX_POSITION_LENGTH = 2_000

        /**
         * Parses a message the page posted (a JSON object with a `type`). Returns null for anything it
         * doesn't recognise, so a bad message is ignored rather than crashing the viewer.
         */
        fun parse(message: String): OfficeEvent? {
            val obj = try {
                json.parseToJsonElement(message).jsonObject
            } catch (_: SerializationException) {
                return null
            } catch (_: IllegalArgumentException) {
                return null
            }
            return when (obj.string("type")) {
                "loaded" -> Loaded(
                    pageCount = obj.int("pages")?.takeIf { it > 0 },
                    sheets = (obj["sheets"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }.orEmpty(),
                    activeSheet = obj.int("active") ?: 0,
                    chapters = (obj["chapters"] as? JsonArray)?.mapNotNull { item ->
                        val chapter = item as? JsonObject ?: return@mapNotNull null
                        val label = chapter.string("label")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        Chapter(label.take(MAX_CHAPTER_LABEL), (chapter.int("level") ?: 0).coerceIn(0, MAX_CHAPTER_LEVEL))
                    }.orEmpty(),
                )
                "location" -> Located(
                    position = obj.string("cfi")?.takeIf { it.length <= MAX_POSITION_LENGTH } ?: return null,
                    fraction = (obj.float("fraction") ?: 0f).coerceIn(0f, 1f),
                    chapter = obj.int("chapter") ?: -1,
                    turned = obj.bool("turned") ?: false,
                )
                "error" -> Failed(errorFor(obj.string("reason")))
                "scroll" -> {
                    val page = obj.int("page") ?: return null
                    Scrolled(
                        page = page,
                        topPage = obj.int("top") ?: page,
                        fraction = (obj.float("fraction") ?: 0f).coerceIn(0f, 1f),
                        heading = obj.int("heading"),
                    )
                }
                "tap" -> Tapped
                "sheet" -> obj.int("index")?.let { SheetShown(it) }
                "search" -> SearchResult(
                    current = obj.int("current") ?: -1,
                    total = obj.int("total") ?: 0,
                    capped = obj.bool("capped") ?: false,
                )
                else -> null
            }
        }

        /** The page's reasons, as the errors the viewer already knows how to show. */
        internal fun errorFor(reason: String?): FileError = when (reason) {
            "notfound" -> FileError.NotFound
            "permission" -> FileError.PermissionLost
            "corrupt" -> FileError.Corrupt
            "password" -> FileError.PasswordProtected
            "unsupported" -> FileError.Unsupported
            "toolarge" -> FileError.TooLarge
            else -> FileError.DisplayFailed
        }

        private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull
        private fun JsonObject.float(key: String): Float? = (this[key] as? JsonPrimitive)?.floatOrNull
        private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
    }
}

/** Something the viewer asks the page to do. */
sealed interface OfficeCommand {
    /** Shows tab [index] of a spreadsheet. */
    data class ShowSheet(val index: Int) : OfficeCommand

    /** Searches for [query]; an empty query clears the search. */
    data class Search(val query: String) : OfficeCommand

    /** Moves to the next (or previous) match. */
    data class Step(val forward: Boolean) : OfficeCommand

    /** EPUB: opens chapter [index] of the chapter list. Word: scrolls to heading [index]. */
    data class GoToChapter(val index: Int) : OfficeCommand

    /** Word and sheets: prints the document (a sheet prints its active tab) as [jobName]. */
    data class Print(val jobName: String) : OfficeCommand
}
