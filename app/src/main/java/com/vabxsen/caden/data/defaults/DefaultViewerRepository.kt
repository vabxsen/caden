package com.vabxsen.caden.data.defaults

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.StaticLayout
import android.text.TextPaint
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.FileKind
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Make Caden the default viewer". Android has no way for an app to make itself the default for a file type.
 * What it does offer is its "Open with" box, where the user picks an app and "Always". So this checks which app
 * opens each type now, and builds the intent that brings up that box for one type.
 */
@Singleton
class DefaultViewerRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val authority: String get() = authorityFor(context)

    /** File name of the last sample Caden itself was picked for in "Open with". */
    private val openedByCaden = AtomicReference<String?>(null)

    /** Which app opens each type now, in [FileKind] order. Asks the package manager, so runs off the main thread. */
    suspend fun current(): Map<FileKind, DefaultApp> = withContext(Dispatchers.IO) {
        FileKind.defaultViewerKinds.associateWith(::currentFor)
    }

    /**
     * A VIEW intent for a small sample of [kind]. With no default set, Android answers it with "Open with";
     * if the user picks Caden, [isSetupUri] tells the viewer to close at once.
     */
    suspend fun setupIntent(kind: FileKind): Intent = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, DefaultViewerSamples.FOLDER).apply { mkdirs() }
        val file = File(folder, DefaultViewerSamples.fileName(kind))
        val text = context.getString(R.string.default_sample_text)
        file.writeBytes(if (kind == FileKind.PDF) pdfSample(text) else DefaultViewerSamples.bytes(kind, text))
        viewIntent(kind, FileProvider.getUriForFile(context, authority, file))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** The viewer calls this when the user picked Caden for a sample, with "Always" or "Just once". */
    fun onSampleOpened(uri: Uri) {
        openedByCaden.set(uri.lastPathSegment)
    }

    /** True if Caden was picked for [kind]'s sample since the last call. */
    fun takeSampleOpened(kind: FileKind): Boolean =
        openedByCaden.getAndSet(null) == DefaultViewerSamples.fileName(kind)

    /** The system "App info" page of [packageName], where its "Open by default" choices can be cleared. */
    fun appSettingsIntent(packageName: String): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))

    /**
     * The name of the one other app that opens [kind], or null if there are several. Used when "Open with" keeps
     * putting another app first: with a single other app, that is the one it remembers.
     */
    suspend fun onlyOtherApp(kind: FileKind): String? = withContext(Dispatchers.IO) {
        val packageManager = context.packageManager
        packageManager.handlers(viewIntent(kind, statusUri(kind)))
            .mapNotNull { it.activityInfo }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
            .singleOrNull()
            ?.applicationInfo
            ?.loadLabel(packageManager)
            ?.toString()
    }

    private fun currentFor(kind: FileKind): DefaultApp {
        val intent = viewIntent(kind, statusUri(kind))
        val packageManager = context.packageManager
        val resolved = packageManager.resolveDefault(intent)
        return classifyDefault(
            resolved = resolved?.activityInfo?.key(),
            candidates = packageManager.handlers(intent).mapNotNull { it.activityInfo?.key() },
            ownPackage = context.packageName,
            // The app's name ("Drive"), as its App info page shows it, not the screen's ("Drive PDF Viewer").
            label = { resolved?.activityInfo?.applicationInfo?.loadLabel(packageManager)?.toString().orEmpty() },
        )
    }

    /** Where [kind]'s sample would be. Only used to ask Android about the type, so the file need not exist. */
    private fun statusUri(kind: FileKind): Uri = Uri.Builder()
        .scheme(ContentResolver.SCHEME_CONTENT)
        .authority(authority)
        .appendPath(DefaultViewerSamples.FOLDER)
        .appendPath(DefaultViewerSamples.fileName(kind))
        .build()

    /**
     * The type a file manager on this phone gives [kind]'s files, which is the one "Always" is remembered for.
     * CSV is `text/csv` on most phones and `text/comma-separated-values` on some.
     */
    private fun mimeType(kind: FileKind): String {
        val system = MimeTypeMap.getSingleton().getMimeTypeFromExtension(kind.extensions.first())
        return system?.takeIf { it in kind.mimeTypes } ?: kind.mimeTypes.first()
    }

    private fun viewIntent(kind: FileKind, uri: Uri): Intent =
        Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeType(kind))

    /** A one-page PDF with the note, drawn with Android's own PDF writer. */
    private fun pdfSample(text: String): ByteArray {
        val document = PdfDocument()
        try {
            val page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, 1).create())
            // Document content, not app UI: black text on the page's white.
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = PDF_TEXT_SIZE
            }
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, PAGE_WIDTH - 2 * PAGE_MARGIN).build()
            page.canvas.translate(PAGE_MARGIN.toFloat(), PAGE_MARGIN.toFloat())
            layout.draw(page.canvas)
            document.finishPage(page)
            return ByteArrayOutputStream().also(document::writeTo).toByteArray()
        } finally {
            document.close()
        }
    }

    companion object {
        // A4 in PDF points.
        private const val PAGE_WIDTH = 595
        private const val PAGE_HEIGHT = 842
        private const val PAGE_MARGIN = 56
        private const val PDF_TEXT_SIZE = 16f

        private fun authorityFor(context: Context) = "${context.packageName}.files"

        /** True for the sample files opened by "Make Caden the default": the viewer has nothing to show. */
        fun isSetupUri(context: Context, uri: Uri?): Boolean =
            uri != null &&
                uri.scheme == ContentResolver.SCHEME_CONTENT &&
                uri.authority == authorityFor(context) &&
                uri.pathSegments.firstOrNull() == DefaultViewerSamples.FOLDER
    }
}

private fun ActivityInfo.key() = ActivityKey(packageName, name)

private fun PackageManager.resolveDefault(intent: Intent): ResolveInfo? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
    } else {
        @Suppress("DEPRECATION")
        resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
    }

private fun PackageManager.handlers(intent: Intent): List<ResolveInfo> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
    } else {
        @Suppress("DEPRECATION")
        queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
    }
