package com.vabxsen.caden.data.files

import android.net.Uri
import androidx.compose.runtime.Immutable

/** What Caden knows about a file it was asked to open. */
@Immutable
data class OpenedFile(
    val uri: Uri,
    /** From `OpenableColumns.DISPLAY_NAME`, or the last path segment. */
    val displayName: String,
    /** From `OpenableColumns.SIZE`; null if the provider doesn't say. */
    val sizeBytes: Long?,
    /** The best MIME type known, used when handing the file to other apps. */
    val mimeType: String?,
    /** Null if Caden can't open this type. */
    val kind: FileKind?,
) {
    /** MIME type for "Open with" and "Share": the detected kind's type if the provider gave none. */
    val shareMimeType: String
        get() = mimeType?.takeIf { it.contains('/') && it != "application/octet-stream" }
            ?: kind?.mimeTypes?.first()
            ?: "application/octet-stream"
}
