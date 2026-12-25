package com.vabxsen.caden.viewer

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import com.vabxsen.caden.data.files.FileKind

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

    /**
     * Opens [uri] in Caden's viewer, passing on Caden's read access. [kind] is what Caden already knows the file
     * is (library files), so the viewer can get ready for it early; the file's own bytes still decide.
     */
    fun open(context: Context, uri: Uri, mimeType: String? = null, kind: FileKind? = null) {
        val intent = Intent(context, ViewerActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setDataAndType(uri, mimeType)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        kind?.let { intent.putExtra(EXTRA_KIND, it.name) }
        try {
            context.startActivity(intent)
        } catch (_: SecurityException) {
            // Caden lost access to the file (All files access turned off, say), so it has none to pass on. The
            // viewer opens anyway: it says so, and offers to remove the file from Recents.
            context.startActivity(intent.setFlags(0))
        }
    }

    /**
     * The file will most likely open in the web view (Word, Excel, CSV, PowerPoint, EPUB), going by the kind Caden
     * gave it or the type the sending app put on the intent. Only a hint for getting ready early.
     */
    fun likelyWebView(intent: Intent): Boolean = likelyWebView(intent.getStringExtra(EXTRA_KIND), intent.type)

    /** As above, from the kind Caden gave the file (a [FileKind] name) and the type the sending app put on it. */
    internal fun likelyWebView(kindName: String?, mimeType: String?): Boolean {
        val type = mimeType?.substringBefore(';')?.trim()?.lowercase()
        val kind = kindName?.let(FileKind::fromNameOrNull)
            ?: type?.let { FileKind.entries.firstOrNull { candidate -> type in candidate.mimeTypes } }
        return kind in WEB_VIEW_KINDS
    }

    private const val EXTRA_KIND = "com.vabxsen.caden.extra.KIND"

    /** The kinds the viewer shows in its WebView (see `ViewerViewModel.contentFor`). */
    private val WEB_VIEW_KINDS =
        setOf(FileKind.DOCX, FileKind.XLSX, FileKind.XLS, FileKind.CSV, FileKind.PPTX, FileKind.EPUB)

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

    /** True for the links Caden will hand on: web pages, email addresses and phone numbers. */
    fun canOpenLink(uri: Uri): Boolean = uri.scheme?.lowercase() in LINK_SCHEMES

    /**
     * Hands a link from a document to the app that handles it (a browser, email or the dialler). Caden itself never
     * goes online. Returns false for other kinds of link, or if no app can take it.
     */
    fun openLink(context: Context, uri: Uri): Boolean {
        val intent = when (uri.scheme?.lowercase()) {
            "http", "https" -> Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
            "mailto" -> Intent(Intent.ACTION_SENDTO, uri)
            "tel" -> Intent(Intent.ACTION_DIAL, uri)
            else -> return false
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    /** Puts [text] on the clipboard, labelled with the file it came from. */
    fun copyText(context: Context, label: String, text: String) {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private val LINK_SCHEMES = setOf("http", "https", "mailto", "tel")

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
