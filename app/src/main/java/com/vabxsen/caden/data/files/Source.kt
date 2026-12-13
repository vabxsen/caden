package com.vabxsen.caden.data.files

import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract

/**
 * Places Caden can point the system picker at. Paths are on primary storage and become
 * `DocumentsContract.EXTRA_INITIAL_URI` hints (the picker may ignore them, which is fine).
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
    ;

    /**
     * The picker's starting folder. Caden can't check which folder exists without storage access, so
     * Telegram uses the path its current versions save to on Android 11+ and the older one before that.
     */
    fun initialUri(sdkInt: Int = Build.VERSION.SDK_INT): Uri? {
        val path = when {
            initialPaths.isEmpty() -> return null
            this == TELEGRAM && sdkInt >= Build.VERSION_CODES.R -> initialPaths.last()
            else -> initialPaths.first()
        }
        return DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, "primary:$path")
    }

    private companion object {
        const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
    }
}
