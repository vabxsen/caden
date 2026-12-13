package com.vabxsen.caden.data.files

/** Rules for `cacheDir/inbox`, the copies Caden keeps of files it could only borrow. Pure, so it's unit-tested. */
object InboxPolicy {
    /** The inbox never grows past this. */
    const val CAP_BYTES: Long = 1024L * 1024 * 1024

    /** Files over this are opened but not copied, so they can't stay in Recents. */
    const val MAX_COPY_BYTES: Long = 300L * 1024 * 1024

    /** What Recents knows about a copy: when it was last opened and whether it is starred. */
    data class Use(val lastOpenedAt: Long, val starred: Boolean)

    /** A copy in the inbox. [starred] copies go last. [lastUsed] is when it was last opened. */
    data class Entry(val key: String, val bytes: Long, val lastUsed: Long, val starred: Boolean)

    /**
     * Which copies to delete so the inbox fits in [capBytes]: unstarred before starred, oldest first.
     * Keys in [keep] (the file being opened) are never deleted.
     */
    fun evictions(entries: List<Entry>, capBytes: Long = CAP_BYTES, keep: Set<String> = emptySet()): List<String> {
        var total = entries.sumOf { it.bytes }
        if (total <= capBytes) return emptyList()
        val evicted = mutableListOf<String>()
        val candidates = entries
            .filter { it.key !in keep }
            .sortedWith(compareBy<Entry> { it.starred }.thenBy { it.lastUsed })
        for (entry in candidates) {
            if (total <= capBytes) break
            evicted += entry.key
            total -= entry.bytes
        }
        return evicted
    }

    /** A file name that is safe on disk and keeps the extension. */
    fun safeFileName(displayName: String, fallbackExtension: String): String {
        val cleaned = displayName
            .map { if (it in UNSAFE_CHARS || it.code < 0x20) '_' else it }
            .joinToString("")
            .trim()
            .trimStart('.')
        if (cleaned.isEmpty()) return "document.$fallbackExtension"
        if (cleaned.length <= MAX_NAME_LENGTH) return cleaned
        val dot = cleaned.lastIndexOf('.')
        val extension = if (dot > 0 && cleaned.length - dot <= 10) cleaned.substring(dot) else ""
        return cleaned.take(MAX_NAME_LENGTH - extension.length) + extension
    }

    private const val MAX_NAME_LENGTH = 120
    private val UNSAFE_CHARS = setOf('/', '\\', ':', '*', '?', '"', '<', '>', '|')
}
