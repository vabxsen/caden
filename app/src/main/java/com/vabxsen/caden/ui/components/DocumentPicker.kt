package com.vabxsen.caden.ui.components

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/** Launches the system picker (`ACTION_OPEN_DOCUMENT`) for the given MIME types. */
class DocumentPicker internal constructor(
    private val launcher: ManagedActivityResultLauncher<Array<String>, Uri?>,
    private val onUnavailable: () -> Unit,
) {
    fun open(mimeTypes: List<String>) {
        try {
            launcher.launch(mimeTypes.toTypedArray())
        } catch (_: ActivityNotFoundException) {
            onUnavailable()
        }
    }
}

@Composable
fun rememberDocumentPicker(
    onPicked: (Uri) -> Unit,
    onUnavailable: () -> Unit,
): DocumentPicker {
    val currentOnPicked by rememberUpdatedState(onPicked)
    val currentOnUnavailable by rememberUpdatedState(onUnavailable)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) currentOnPicked(uri)
    }
    return remember(launcher) { DocumentPicker(launcher) { currentOnUnavailable() } }
}
