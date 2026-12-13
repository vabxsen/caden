package com.vabxsen.caden.ui.components

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/** What to ask the picker for: these MIME types, starting in [initialUri] if the picker allows. */
data class PickRequest(val mimeTypes: List<String>, val initialUri: Uri? = null)

/** Launches the system picker (`ACTION_OPEN_DOCUMENT`). Its results can be kept for Recents. */
class DocumentPicker internal constructor(
    private val launcher: ManagedActivityResultLauncher<PickRequest, Uri?>,
    private val onUnavailable: () -> Unit,
) {
    fun open(mimeTypes: List<String>, initialUri: Uri? = null) {
        try {
            launcher.launch(PickRequest(mimeTypes, initialUri))
        } catch (_: ActivityNotFoundException) {
            onUnavailable()
        }
    }
}

/** `ACTION_OPEN_DOCUMENT` with an optional starting folder, which the picker treats as a hint. */
private class OpenDocumentAt : ActivityResultContract<PickRequest, Uri?>() {
    override fun createIntent(context: Context, input: PickRequest): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, input.mimeTypes.toTypedArray())
            .apply { input.initialUri?.let { putExtra(DocumentsContract.EXTRA_INITIAL_URI, it) } }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        intent.takeIf { resultCode == Activity.RESULT_OK }?.data
}

@Composable
fun rememberDocumentPicker(
    onPicked: (Uri) -> Unit,
    onUnavailable: () -> Unit,
): DocumentPicker {
    val currentOnPicked by rememberUpdatedState(onPicked)
    val currentOnUnavailable by rememberUpdatedState(onUnavailable)
    val launcher = rememberLauncherForActivityResult(OpenDocumentAt()) { uri ->
        if (uri != null) currentOnPicked(uri)
    }
    return remember(launcher) { DocumentPicker(launcher) { currentOnUnavailable() } }
}
