package com.vabxsen.caden.data.files

/** File types Caden can open. Type detection from URIs and magic bytes arrives in Phase 2. */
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
    ;

    companion object {
        /** Every MIME type Caden supports, for the "Open file" picker and source chips. */
        val allMimeTypes: List<String> = entries.flatMap { it.mimeTypes }.distinct()

        /** Kinds that have their own tile and type list on Home. */
        val tileKinds: List<FileKind> = listOf(PDF, DOCX, XLSX)

        fun fromNameOrNull(name: String): FileKind? = entries.firstOrNull { it.name == name }
    }
}
