package com.vabxsen.caden.viewer.office

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.StrictMode
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.graphics.toArgb
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewAssetLoader
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.vabxsen.caden.BuildConfig
import com.vabxsen.caden.data.files.FileError
import com.vabxsen.caden.data.files.FileResult
import com.vabxsen.caden.ui.theme.CadenColors
import com.vabxsen.caden.viewer.ViewerPrint
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayInputStream
import java.io.InputStream

/** The made-up origin the viewer pages load from. Nothing on it ever reaches the network. */
internal const val VIEWER_ORIGIN = "https://appassets.androidplatform.net"

/** The object the pages post messages to (`cadenHost.postMessage`). */
private const val HOST_OBJECT = "cadenHost"

/** Where the pages fetch the open file: `/doc/current`. */
private const val DOCUMENT_PREFIX = "/doc/"
private const val DOCUMENT_NAME = "current"

private const val TAG = "CadenOffice"

/** The page for [format], with its [config] (JSON) in the URL fragment so it is there on first run. */
internal fun officePageUrl(format: OfficeFormat, config: String): String =
    "$VIEWER_ORIGIN/assets/viewer/${format.page}#${Uri.encode(config)}"

/**
 * Builds the locked-down WebView for Word, Excel, CSV, PowerPoint and EPUB files (see "Word and Excel viewer" in the spec):
 * - Pages and scripts come from the APK's `assets/viewer` through [WebViewAssetLoader]; the file comes from
 *   [openDocument] at `/doc/current`. Every other request gets an empty 403. No file or content access,
 *   no network, no storage, no navigation away.
 * - The page reports back through a message listener that only accepts the viewer origin.
 *
 * Returns null if the device has no usable Android System WebView.
 */
@SuppressLint("SetJavaScriptEnabled")
internal fun createOfficeWebView(
    context: Context,
    backgroundColor: Int,
    mimeType: String,
    openDocument: () -> FileResult<InputStream>,
    onEvent: (OfficeEvent) -> Unit,
): WebView? {
    // Creating the first WebView loads its provider from disk. That is unavoidable on the main thread
    // (WebViews must be made there), so it is allowed here rather than reported by StrictMode.
    val oldPolicy = StrictMode.allowThreadDiskWrites()
    val webView = try {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) WebView(context) else null
    } catch (e: RuntimeException) {
        // No WebView package installed, or it failed to load.
        Log.w(TAG, "WebView unavailable", e)
        null
    } finally {
        StrictMode.setThreadPolicy(oldPolicy)
    } ?: return null

    webView.settings.apply {
        javaScriptEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        blockNetworkLoads = true
        domStorageEnabled = false
        cacheMode = WebSettings.LOAD_NO_CACHE
        javaScriptCanOpenWindowsAutomatically = false
        setSupportMultipleWindows(false)
        setGeolocationEnabled(false)
        safeBrowsingEnabled = false
        // The page sizes itself; the system font-size setting must not rescale it.
        textZoom = 100
        // Pinch zoom, limited by each page's viewport tag. No on-screen zoom buttons.
        useWideViewPort = true
        loadWithOverviewMode = false
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
    }
    if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
        // Documents keep their own colours on white paper.
        WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, false)
    }
    webView.setBackgroundColor(backgroundColor)

    val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        .addPathHandler(DOCUMENT_PREFIX, DocumentPathHandler(mimeType, openDocument))
        .build()
    webView.webViewClient = OfficeWebViewClient(assetLoader, onEvent)

    // Checked again here (it was checked before the WebView was made) so the call sits inside the check.
    if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
        WebViewCompat.addWebMessageListener(webView, HOST_OBJECT, setOf(VIEWER_ORIGIN)) { _, message, origin, isMainFrame, _ ->
            if (isMainFrame && origin.toString() == VIEWER_ORIGIN) {
                message.data?.let(OfficeEvent::parse)?.let(onEvent)
            }
        }
    } else {
        webView.destroy()
        return null
    }
    // Word search uses the WebView's own find-in-page.
    webView.setFindListener { activeMatch, matches, doneCounting ->
        if (doneCounting) onEvent(OfficeEvent.SearchResult(if (matches == 0) -1 else activeMatch, matches, capped = false))
    }

    if (BuildConfig.DEBUG) {
        // Debug builds only: page errors in logcat, and chrome://inspect on the computer.
        WebView.setWebContentsDebuggingEnabled(true)
        webView.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                Log.d(TAG, "${message.messageLevel()}: ${message.message()} (${message.sourceId()}:${message.lineNumber()})")
                return true
            }
        }
    }
    return webView
}

/**
 * Starts Android System WebView while the viewer is still getting ready, for a file that will most likely need it.
 * Loading WebView's code (about 150 ms on the main thread, once per process) and starting its page process
 * (about 250 ms more, off the main thread) then overlap with reading the file's details and the first frame,
 * instead of coming after them, and the viewer's own WebView is quick to make and load. The caller destroys the
 * returned view once the viewer's own WebView has drawn the file; null if this phone has no usable WebView (the
 * viewer finds that out itself, and says so).
 */
internal fun startWebViewEarly(context: Context): WebView? {
    val oldPolicy = StrictMode.allowThreadDiskWrites()
    return try {
        WebView(context).apply {
            // A blank page is enough to start the page process. Nothing else ever loads in this view, and it
            // has no script, files or network.
            settings.blockNetworkLoads = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            loadUrl("about:blank")
        }
    } catch (e: RuntimeException) {
        Log.w(TAG, "WebView unavailable", e)
        null
    } finally {
        StrictMode.setThreadPolicy(oldPolicy)
    }
}

/**
 * Runs [command] in the page (or, for Word search, through the WebView's find-in-page; for printing, through
 * Android's print service, on [colors]' paper). Problems come back through [onEvent].
 */
internal fun WebView.run(
    command: OfficeCommand,
    format: OfficeFormat,
    colors: () -> CadenColors,
    onEvent: (OfficeEvent) -> Unit,
) {
    when (command) {
        is OfficeCommand.Print -> print(command.jobName, format, colors, onEvent)
        is OfficeCommand.GoToChapter -> evaluateJavascript("Caden.goToChapter(${command.index})", null)
        is OfficeCommand.ShowSheet -> evaluateJavascript("Caden.showSheet(${command.index})", null)
        is OfficeCommand.Search -> when {
            format != OfficeFormat.DOCX ->
                evaluateJavascript("Caden.search(${JsonPrimitive(command.query)})", null)
            command.query.isEmpty() -> clearMatches()
            else -> findAllAsync(command.query)
        }
        is OfficeCommand.Step -> if (format == OfficeFormat.DOCX) {
            findNext(command.forward)
        } else {
            evaluateJavascript("Caden.searchStep(${command.forward})", null)
        }
    }
}

/**
 * Word prints its pages as laid out. A sheet first builds a print copy of its active tab (the screen shows only
 * the rows near where you are), which goes again once the print screen closes.
 *
 * While the print screen is open the view's own background is the paper colour: WebView paints it wherever the
 * page doesn't, which on paper includes the margins, and the theme background there would print grey or black.
 */
private fun WebView.print(
    jobName: String,
    format: OfficeFormat,
    colors: () -> CadenColors,
    onEvent: (OfficeEvent) -> Unit,
) {
    fun start(onFinish: () -> Unit): Boolean {
        setBackgroundColor(colors().paper.toArgb())
        val finish = {
            setBackgroundColor(colors().background.toArgb())
            onFinish()
        }
        return ViewerPrint.printWebView(this, jobName, finish).also { started -> if (!started) finish() }
    }
    when {
        format == OfficeFormat.DOCX -> if (!start {}) onEvent(OfficeEvent.PrintFailed(tooLarge = false))
        format.sheet -> evaluateJavascript("Caden.preparePrint()") { result ->
            when {
                result != "true" -> onEvent(OfficeEvent.PrintFailed(tooLarge = result == "false"))
                !start { evaluateJavascript("Caden.finishPrint()", null) } ->
                    onEvent(OfficeEvent.PrintFailed(tooLarge = false))
            }
        }
        // EPUB and PowerPoint don't offer Print.
        else -> Unit
    }
}

/** Answers only through the asset loader; everything else is refused, so nothing can leave the device. */
private class OfficeWebViewClient(
    private val assetLoader: WebViewAssetLoader,
    private val onEvent: (OfficeEvent) -> Unit,
) : WebViewClient() {

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse =
        assetLoader.shouldInterceptRequest(request.url) ?: emptyResponse(STATUS_FORBIDDEN, "Forbidden")

    /** Links in documents don't navigate the viewer away (in-page `#` links still scroll). */
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean = true

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        // Returning true keeps Caden running; the viewer drops this WebView and shows a message or reloads.
        onEvent(OfficeEvent.RendererGone(crashed = detail.didCrash()))
        return true
    }
}

/** Serves the open file at `/doc/current`, streamed straight from the content provider. */
private class DocumentPathHandler(
    private val mimeType: String,
    private val openDocument: () -> FileResult<InputStream>,
) : WebViewAssetLoader.PathHandler {

    // Called on the WebView's loader thread, so the blocking open is fine here.
    override fun handle(path: String): WebResourceResponse? {
        if (path != DOCUMENT_NAME) return null
        return when (val opened = openDocument()) {
            is FileResult.Success -> WebResourceResponse(mimeType, null, STATUS_OK, "OK", NO_STORE, opened.value)
            // The page turns these into "no longer available" and "no permission".
            is FileResult.Failure -> if (opened.error == FileError.PermissionLost) {
                emptyResponse(STATUS_FORBIDDEN, "Forbidden")
            } else {
                emptyResponse(STATUS_NOT_FOUND, "Not Found")
            }
        }
    }
}

private const val STATUS_OK = 200
private const val STATUS_FORBIDDEN = 403
private const val STATUS_NOT_FOUND = 404
private val NO_STORE = mapOf("Cache-Control" to "no-store")

private fun emptyResponse(status: Int, reason: String) =
    WebResourceResponse("text/plain", "utf-8", status, reason, NO_STORE, ByteArrayInputStream(ByteArray(0)))
