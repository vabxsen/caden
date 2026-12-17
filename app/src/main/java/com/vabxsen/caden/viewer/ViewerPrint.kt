package com.vabxsen.caden.viewer

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.os.StrictMode
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.util.Log
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.vabxsen.caden.viewer.text.TextDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream

/**
 * Printing through Android's print service. It needs no permission: Caden hands the system a document and the
 * system's print screen does the rest (choosing a printer, or "Save as PDF").
 *
 * - PDFs are streamed to the print service as they are ([PdfPrintAdapter]). A PDF opened with its password is
 *   written out without it first, where Android can do that.
 * - Word and sheets print from their WebView (`WebView.createPrintDocumentAdapter`).
 * - Text prints from a WebView made for the job and thrown away afterwards.
 */
internal object ViewerPrint {

    private const val TAG = "CadenPrint"

    /** Text files longer than this (in characters, roughly 300 pages) are not printed. */
    const val MAX_TEXT_CHARS = 1_000_000

    /**
     * The print job's name for a file called [fileName]: without its extension, since "Save as PDF" offers the job
     * name as the new file's name and adds ".pdf" itself (so not "report.docx.pdf").
     */
    fun jobName(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) fileName.substring(0, dot) else fileName
    }

    /** Off-screen WebViews waiting for their page to load; held so they aren't collected before printing starts. */
    private val pending = mutableSetOf<WebView>()

    /**
     * Prints a PDF of [pageCount] pages; [write] copies it into the print service's file. False if printing
     * can't start (no print service, or not called from a screen).
     */
    fun printPdf(context: Context, jobName: String, pageCount: Int, write: suspend (ParcelFileDescriptor) -> Boolean): Boolean {
        val manager = context.printManager() ?: return false
        return start { manager.print(jobName, PdfPrintAdapter(jobName, pageCount, write), null) }
    }

    /**
     * Prints a Word or sheet page from its [webView]. Just before each drawing, the page hears the paper size
     * chosen (`Caden.setPrintPaper`) so it can fit itself to it. [onFinish] runs once the print screen has
     * closed.
     */
    fun printWebView(webView: WebView, jobName: String, onFinish: () -> Unit = {}): Boolean {
        val manager = webView.context.printManager() ?: return false
        val adapter = WebPrintAdapter(
            adapter = webView.createPrintDocumentAdapter(jobName),
            beforeWrite = { paper, write ->
                webView.evaluateJavascript(
                    "window.Caden && Caden.setPrintPaper && Caden.setPrintPaper(${paper.widthMils}, ${paper.heightMils})",
                ) { write() }
            },
            onFinish = onFinish,
        )
        return start { manager.print(jobName, adapter, null) }
    }

    /**
     * Prints [document] as plain text, in a monospace font if [monospace]. False if printing can't start, or the
     * text is longer than [MAX_TEXT_CHARS]. The page is laid out first, off screen; if that or the print screen
     * then fails, [onFailed] runs.
     */
    fun printText(
        context: Context,
        jobName: String,
        document: TextDocument,
        monospace: Boolean,
        onFailed: () -> Unit,
    ): Boolean {
        val manager = context.printManager() ?: return false
        if (document.charCount > MAX_TEXT_CHARS) return false
        val html = textPage(document.fullText(), monospace)
        // As for the viewers' WebViews, the first one loads its provider from disk.
        val oldPolicy = StrictMode.allowThreadDiskWrites()
        val webView = try {
            WebView(context)
        } catch (e: RuntimeException) {
            Log.w(TAG, "WebView unavailable", e)
            return false
        } finally {
            StrictMode.setThreadPolicy(oldPolicy)
        }
        webView.settings.apply {
            javaScriptEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            domStorageEnabled = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            safeBrowsingEnabled = false
        }
        webView.webViewClient = object : WebViewClient() {
            private var finished = false
            private var failed = false

            // The page itself is a data: URL, all inline; anything else it might ask for is refused.
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                if (request.isForMainFrame && request.url.scheme == "data") {
                    null
                } else {
                    WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", null, ByteArrayInputStream(ByteArray(0)))
                }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) failed = true
            }

            // The page's renderer died (low memory, or a crash): no print, and no crash for Caden. Once printing has
            // started, the print adapter's onFinish destroys the view.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                Log.w(TAG, "The text page's renderer went away")
                if (!finished) {
                    finished = true
                    pending.remove(view)
                    view.destroy()
                    onFailed()
                }
                return true
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (finished) return
                finished = true
                pending.remove(view)
                // Never print WebView's error page in place of the text.
                if (failed) {
                    Log.w(TAG, "The text page didn't load")
                    view.destroy()
                    onFailed()
                    return
                }
                val adapter = WebPrintAdapter(view.createPrintDocumentAdapter(jobName), onFinish = { view.destroy() })
                if (!start { manager.print(jobName, adapter, null) }) {
                    view.destroy()
                    onFailed()
                }
            }
        }
        pending += webView
        webView.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
        return true
    }

    /** Escaped text in a `<pre>` that wraps long lines, with print margins. */
    internal fun textPage(text: String, monospace: Boolean): String {
        val escaped = StringBuilder(text.length + text.length / 8)
        for (c in text) {
            when (c) {
                '&' -> escaped.append("&amp;")
                '<' -> escaped.append("&lt;")
                '>' -> escaped.append("&gt;")
                else -> escaped.append(c)
            }
        }
        val font = if (monospace) "monospace" else "sans-serif"
        return "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
            "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; style-src 'unsafe-inline'\">" +
            "<style>@page{margin:15mm}body{margin:0}" +
            "pre{margin:0;white-space:pre-wrap;overflow-wrap:anywhere;font-family:$font;font-size:10pt;line-height:1.4}" +
            "</style></head><body><pre>$escaped</pre></body></html>"
    }

    /** Starting a print job can fail on unusual devices (no print spooler); that is reported, not a crash. */
    private inline fun start(block: () -> Unit): Boolean = try {
        block()
        true
    } catch (e: RuntimeException) {
        Log.w(TAG, "Printing could not start", e)
        false
    }

    /** The print service only takes jobs from a screen, so this finds the activity behind [this]. */
    private fun Context.printManager(): PrintManager? {
        var context: Context? = this
        while (context != null && context !is Activity) context = (context as? ContextWrapper)?.baseContext
        return (context as? Activity)?.getSystemService(PrintManager::class.java)
    }
}

/**
 * Hands a PDF to the print service unchanged: one layout (the page count is known) and one write of the whole
 * file, which the print service then takes the chosen pages from.
 */
private class PdfPrintAdapter(
    private val name: String,
    private val pageCount: Int,
    private val write: suspend (ParcelFileDescriptor) -> Boolean,
) : PrintDocumentAdapter() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal.isCanceled) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder(name)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(pageCount)
            .build()
        // Paper size and orientation don't change the file, so only the first layout is news.
        callback.onLayoutFinished(info, oldAttributes == null)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal,
        callback: WriteResultCallback,
    ) {
        val job = scope.launch {
            val written = try {
                write(destination)
            } catch (e: CancellationException) {
                callback.onWriteCancelled()
                throw e
            }
            when {
                cancellationSignal.isCanceled -> callback.onWriteCancelled()
                written -> callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                else -> callback.onWriteFailed(null)
            }
        }
        cancellationSignal.setOnCancelListener { job.cancel() }
    }

    override fun onFinish() {
        scope.cancel()
    }
}

/**
 * A WebView's print adapter, with two additions: [beforeWrite] gets the chosen paper before each drawing (and
 * must then call its second argument), and [onFinish] runs after the adapter's own once the print screen has
 * closed.
 */
private class WebPrintAdapter(
    private val adapter: PrintDocumentAdapter,
    private val beforeWrite: ((PrintAttributes.MediaSize, () -> Unit) -> Unit)? = null,
    private val onFinish: () -> Unit,
) : PrintDocumentAdapter() {

    /** The paper of the latest layout, in the orientation chosen. */
    private var paper: PrintAttributes.MediaSize? = null

    override fun onStart() = adapter.onStart()

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        paper = newAttributes.mediaSize
        adapter.onLayout(oldAttributes, newAttributes, cancellationSignal, callback, extras)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal,
        callback: WriteResultCallback,
    ) {
        val size = paper
        val prepare = beforeWrite
        if (size == null || prepare == null) {
            adapter.onWrite(pages, destination, cancellationSignal, callback)
            return
        }
        prepare(size) {
            if (cancellationSignal.isCanceled) {
                callback.onWriteCancelled()
            } else {
                adapter.onWrite(pages, destination, cancellationSignal, callback)
            }
        }
    }

    override fun onFinish() {
        adapter.onFinish()
        onFinish.invoke()
    }
}
