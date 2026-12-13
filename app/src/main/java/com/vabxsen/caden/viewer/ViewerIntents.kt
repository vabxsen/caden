package com.vabxsen.caden.viewer

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat

/** The file a viewer intent asks for, and the MIME type the sender put on it. */
data class ViewerTarget(val uri: Uri?, val mimeHint: String?)

/** Building and reading the intents that open, share or hand off a file. */
object ViewerIntents {

    /** Reads the file out of a VIEW ("Open with"), SEND ("Share") or in-app intent. */
    fun target(intent: Intent): ViewerTarget {
        val uri = when (intent.action) {
            Intent.ACTION_SEND ->
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            else -> intent.data
        }
        return ViewerTarget(uri, intent.type)
    }

    /** Opens [uri] in Caden's viewer, passing on Caden's read access. */
    fun open(context: Context, uri: Uri, mimeType: String? = null) {
        val intent = Intent(context, ViewerActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setDataAndType(uri, mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(intent)
    }

    /** "Open with another app": a chooser that leaves Caden out. Returns false if nothing could start. */
    fun openWithAnotherApp(context: Context, uri: Uri, mimeType: String): Boolean {
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return startChooser(context, view, null)
    }

    /** "Share": the system share sheet with read access to the file, leaving Caden out. */
    fun share(context: Context, uri: Uri, mimeType: String, title: CharSequence?): Boolean {
        val send = Intent(Intent.ACTION_SEND)
            .setType(mimeType)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        return startChooser(context, send, title)
    }

    private fun startChooser(context: Context, target: Intent, title: CharSequence?): Boolean {
        val chooser = Intent.createChooser(target, title)
            .putExtra(
                Intent.EXTRA_EXCLUDE_COMPONENTS,
                arrayOf(ComponentName(context, ViewerActivity::class.java)),
            )
        return try {
            context.startActivity(chooser)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            // The grant could not be passed on.
            false
        }
    }
}
