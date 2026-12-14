package com.vabxsen.caden.viewer

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.vabxsen.caden.data.defaults.DefaultViewerRepository
import com.vabxsen.caden.ui.theme.CadenTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Entry point for every viewer: "Open with" (VIEW), "Share" (SEND) and files opened inside Caden.
 * Full screen, without the floating nav. Back closes it and returns to wherever the file came from.
 */
@AndroidEntryPoint
class ViewerActivity : ComponentActivity() {

    private val viewModel: ViewerViewModel by viewModels()

    @Inject
    lateinit var defaultViewers: DefaultViewerRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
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
        setContent {
            CadenTheme {
                ViewerScreen(viewModel = viewModel, onBack = ::finish)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Leaving the screen (Home, another app, closing): save the page now rather than in 500 ms.
        viewModel.flushProgress()
    }
}
