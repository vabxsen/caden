package com.vabxsen.caden.viewer

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.vabxsen.caden.ui.theme.CadenTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Entry point for every viewer: "Open with" (VIEW), "Share" (SEND) and files opened inside Caden.
 * Full screen, without the floating nav. Back closes it and returns to wherever the file came from.
 */
@AndroidEntryPoint
class ViewerActivity : ComponentActivity() {

    private val viewModel: ViewerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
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
