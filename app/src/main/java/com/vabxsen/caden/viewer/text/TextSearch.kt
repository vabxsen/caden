package com.vabxsen.caden.viewer.text

import androidx.compose.runtime.Immutable

/** One match: the display line it is on and where it starts in that line. */
@Immutable
data class TextMatch(val line: Int, val start: Int)

/** Every match of a query in a [TextDocument], in reading order. */
@Immutable
class TextMatches(
    val queryLength: Int,
    val matches: List<TextMatch>,
    /** True if the search stopped at [TextSearch.MAX_MATCHES]. */
    val capped: Boolean,
) {
    /** For each line with matches, the indices (into [matches]) of the matches on it. */
    val byLine: Map<Int, List<Int>> by lazy {
        matches.indices.groupBy { matches[it].line }
    }
}

/** Case-insensitive search through a text file's lines. Pure Kotlin, so it is unit-tested on the JVM. */
object TextSearch {
    /** Searching stops here; the count then shows "10000+". */
    const val MAX_MATCHES = 10_000

    /**
     * Finds [query] in [lines], without overlapping matches. A match that would cross the point where a
     * long line was split for display is not found (see [TextDocument.MAX_LINE_CHARS]).
     */
    fun find(lines: List<String>, query: String): TextMatches {
        if (query.isEmpty()) return TextMatches(0, emptyList(), capped = false)
        val matches = ArrayList<TextMatch>()
        for ((index, line) in lines.withIndex()) {
            if (line.length < query.length) continue
            var from = 0
            while (true) {
                val at = line.indexOf(query, from, ignoreCase = true)
                if (at < 0) break
                if (matches.size == MAX_MATCHES) return TextMatches(query.length, matches, capped = true)
                matches += TextMatch(index, at)
                from = at + query.length
            }
        }
        return TextMatches(query.length, matches, capped = false)
    }
}
