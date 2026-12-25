package com.vabxsen.caden.viewer

import android.os.Bundle
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.vabxsen.caden.data.defaults.DefaultViewerRepository
import com.vabxsen.caden.data.settings.SettingsRepository
import com.vabxsen.caden.ui.theme.CadenScreenTheme
import com.vabxsen.caden.ui.theme.applyCadenSystemBars
import com.vabxsen.caden.ui.theme.holdFirstFrameUntil
import com.vabxsen.caden.ui.theme.isNightModeActive
import com.vabxsen.caden.viewer.office.startWebViewEarly
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Entry point for every viewer: "Open with" (VIEW), "Share" (SEND) and files opened inside Caden.
 * Full screen. Back closes it and returns to wherever the file came from.
 */
@AndroidEntryPoint
class ViewerActivity : ComponentActivity() {
    /** WebView started early for the file (see [warmUpWebView]), until the viewer's own one has drawn it. */
    private var earlyWebView: WebView? = null

    private val viewModel: ViewerViewModel by viewModels()

    @Inject
    lateinit var defaultViewers: DefaultViewerRepository

    @Inject
    lateinit var settings: SettingsRepository

    private var themeShown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        // Transparent, edge-to-edge bars; their icons follow the theme once it is known.
        applyCadenSystemBars(dark = isNightModeActive())
        super.onCreate(savedInstanceState)
        // Settings' "Make Caden the default" opens a sample file only so Android shows "Open with". Picking
        // Caden there lands here: there is nothing to show, and it must not reach Recents.
        val data = intent.data
        if (DefaultViewerRepository.isSetupUri(this, data)) {
            defaultViewers.onSampleOpened(data!!)
            finish()
            return
        }
        viewModel.open(ViewerIntents.target(intent))
        if (ViewerIntents.likelyWebView(intent)) warmUpWebView()
        setContent {
            val theme by settings.theme.collectAsStateWithLifecycle(initialValue = null)
            CadenScreenTheme(theme, onThemeShown = { themeShown = true }) {
                ViewerScreen(viewModel = viewModel, onBack = ::finish)
            }
        }
        holdFirstFrameUntil { themeShown }
    }

    /**
     * Word, Excel, CSV, PowerPoint or EPUB: WebView starts now, while the file is read and the first frame waits for
     * the theme (see [startWebViewEarly]). The early view is kept until the viewer's own WebView has drawn the file,
     * so the page process it started stays up, or goes at once if the file turns out not to need one.
     */
    private fun warmUpWebView() {
        earlyWebView = startWebViewEarly(this) ?: return
        lifecycleScope.launch {
            viewModel.uiState.map { it.content }.first { content ->
                content !is ViewerContent.Loading && !(content is ViewerContent.Office && !content.ready)
            }
            releaseEarlyWebView()
        }
    }

    private fun releaseEarlyWebView() {
        earlyWebView?.destroy()
        earlyWebView = null
    }

    override fun onDestroy() {
        releaseEarlyWebView()
        super.onDestroy()
    }

    override fun onStop() {
        super.onStop()
        // Leaving the screen (Home, another app, closing): save the page now rather than in 500 ms.
        viewModel.flushProgress()
    }
}
