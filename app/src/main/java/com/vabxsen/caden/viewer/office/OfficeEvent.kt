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
    CSV("sheet.html", "csv"),
}

/** Something the Word or Excel viewer reported, from the page or from the WebView itself. */
sealed interface OfficeEvent {
    /** The file is on screen. Word gives a page count; sheets give their tab names and the one showing. */
    data class Loaded(val pageCount: Int?, val sheets: List<String>, val activeSheet: Int) : OfficeEvent

    /** The page couldn't show the file. */
    data class Failed(val error: FileError) : OfficeEvent

    /** Word scrolled: [page] is under the middle of the screen, [topPage] + [fraction] is the exact spot. */
    data class Scrolled(val page: Int, val topPage: Int, val fraction: Float) : OfficeEvent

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

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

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
                )
                "error" -> Failed(errorFor(obj.string("reason")))
                "scroll" -> {
                    val page = obj.int("page") ?: return null
                    Scrolled(
                        page = page,
                        topPage = obj.int("top") ?: page,
                        fraction = (obj.float("fraction") ?: 0f).coerceIn(0f, 1f),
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
}
