package com.vabxsen.caden.ui.components

import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Snackbars in Caden's colours: a light bar with dark text. */
@Composable
fun CadenSnackbarHost(hostState: SnackbarHostState, modifier: Modifier = Modifier) {
    val colors = CadenTheme.colors
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        Snackbar(
            snackbarData = data,
            shape = CadenShapes.Field,
            containerColor = colors.textPrimary,
            contentColor = colors.background,
        )
    }
}

/** Shows [message], replacing any snackbar already on screen. */
fun SnackbarHostState.showReplacing(scope: CoroutineScope, message: String) {
    scope.launch {
        currentSnackbarData?.dismiss()
        showSnackbar(message)
    }
}
