package com.vabxsen.caden.data.files

/**
 * Places Caden can point the system picker at. Paths are on primary storage and become
 * `DocumentsContract.EXTRA_INITIAL_URI` hints in Phase 3 (the picker may ignore them).
 */
enum class Source(val initialPaths: List<String>) {
    DOWNLOADS(listOf("Download")),
    WHATSAPP(listOf("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents")),
    TELEGRAM(
        listOf(
            "Telegram/Telegram Documents",
            "Android/media/org.telegram.messenger/Telegram/Telegram Documents",
        ),
    ),

    /** No initial folder: the user picks Google Drive from the picker's side menu. */
    DRIVE(emptyList()),
}
