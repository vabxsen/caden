package com.vabxsen.caden.data.files

/**
 * File types Caden can open. [TypeDetector] works out which one a file is.
 *
 * Room stores a kind by its name, so entries can be added but never renamed. Old PowerPoint (.ppt) is not a
 * kind: Caden can't open it, so it gets "Caden can't open this file yet" with "Open with another app".
 */
enum class FileKind(val mimeTypes: List<String>, val extensions: List<String>) {
    PDF(
        mimeTypes = listOf("application/pdf"),
        extensions = listOf("pdf"),
    ),
    DOCX(
        mimeTypes = listOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
        extensions = listOf("docx"),
    ),
    XLSX(
        mimeTypes = listOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
        extensions = listOf("xlsx"),
    ),
    CSV(
        mimeTypes = listOf("text/csv", "text/comma-separated-values"),
        extensions = listOf("csv"),
    ),
    TXT(
        mimeTypes = listOf("text/plain"),
        extensions = listOf("txt"),
    ),

    /** Word 97 to 2003. Shown as text only. */
    DOC(
        mimeTypes = listOf("application/msword"),
        extensions = listOf("doc"),
    ),

    /** Excel 97 to 2003 (and Excel 5/95), opened by the same sheet viewer as .xlsx. */
    XLS(
        mimeTypes = listOf("application/vnd.ms-excel"),
        extensions = listOf("xls"),
    ),
    PPTX(
        mimeTypes = listOf("application/vnd.openxmlformats-officedocument.presentationml.presentation"),
        extensions = listOf("pptx"),
    ),
    EPUB(
        mimeTypes = listOf("application/epub+zip"),
        extensions = listOf("epub"),
    ),
    ;

    /**
     * The kind this one is listed and coloured with: old Word files sit with Word (tile, type list, search group),
     * old Excel files with Excel.
     */
    val group: FileKind
        get() = when (this) {
            DOC -> DOCX
            XLS -> XLSX
            else -> this
        }

    /** The kinds listed under this one ([group] is this kind). */
    val members: List<FileKind> get() = entries.filter { it.group == this }

    companion object {
        /** Every MIME type Caden supports, for the "Open file" picker and source chips. */
        val allMimeTypes: List<String> = entries.flatMap { it.mimeTypes }.distinct()

        /** Kinds that have their own tile and type list on Home. */
        val tileKinds: List<FileKind> = listOf(PDF, DOCX, XLSX)

        /**
         * Kinds offered in Settings, "Make Caden the default viewer". Only the main three: Android shows its "Open
         * with" box once or twice for every kind.
         */
        val defaultViewerKinds: List<FileKind> = listOf(PDF, DOCX, XLSX)

        fun fromNameOrNull(name: String): FileKind? = entries.firstOrNull { it.name == name }
    }
}
