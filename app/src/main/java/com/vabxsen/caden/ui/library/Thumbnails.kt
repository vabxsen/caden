package com.vabxsen.caden.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.vabxsen.caden.data.thumbs.ThumbnailRepository

/** Where file cards get their previews; none (drawn cards only) unless an activity provides it. */
val LocalThumbnails = staticCompositionLocalOf<ThumbnailRepository?> { null }

/**
 * [file]'s preview: at once if it is in memory, otherwise null until it has been read or made. Stays null for
 * types and files with no preview.
 */
@Composable
fun rememberThumbnail(file: LibraryFileUi): ImageBitmap? {
    val thumbnails = LocalThumbnails.current
    val initial = remember(thumbnails, file.uri, file.sizeBytes) { thumbnails?.cached(file.uri, file.sizeBytes) }
    val bitmap by produceState(initial, thumbnails, file.uri, file.sizeBytes, file.kind) {
        if (thumbnails != null) value = thumbnails.thumbnail(file.uri, file.kind, file.sizeBytes)
    }
    return remember(bitmap) { bitmap?.asImageBitmap() }
}
