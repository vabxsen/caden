package com.vabxsen.caden

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.vabxsen.caden.data.make.PdfDraftRepository
import com.vabxsen.caden.data.settings.SettingsRepository
import com.vabxsen.caden.data.thumbs.ThumbnailRepository
import com.vabxsen.caden.ui.library.LocalThumbnails
import com.vabxsen.caden.ui.navigation.CadenNavHost
import com.vabxsen.caden.ui.theme.CadenScreenTheme
import com.vabxsen.caden.ui.theme.applyCadenSystemBars
import com.vabxsen.caden.ui.theme.holdFirstFrameUntil
import com.vabxsen.caden.ui.theme.isNightModeActive
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var settings: SettingsRepository

    @Inject
    lateinit var thumbnails: ThumbnailRepository

    @Inject
    lateinit var pdfDrafts: PdfDraftRepository

    private var themeShown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        // Transparent, edge-to-edge bars; their icons follow the theme once it is known.
        applyCadenSystemBars(dark = isNightModeActive())
        super.onCreate(savedInstanceState)
        setContent {
            val theme by settings.theme.collectAsStateWithLifecycle(initialValue = null)
            CadenScreenTheme(theme, onThemeShown = { themeShown = true }) {
                CompositionLocalProvider(LocalThumbnails provides thumbnails) {
                    CadenNavHost()
                }
            }
        }
        holdFirstFrameUntil { themeShown }
        if (savedInstanceState == null) lifecycleScope.launch { pdfDrafts.clearOld() }
    }
}
