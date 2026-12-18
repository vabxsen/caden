package com.vabxsen.caden.ui.components

import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
            // The action reads like the message, in the button style, so it keeps the same contrast.
            actionColor = colors.background,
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

/** Shows [message] with an action ([actionLabel] runs [onAction]) for longer, replacing any snackbar on screen. */
fun SnackbarHostState.showReplacing(scope: CoroutineScope, message: String, actionLabel: String, onAction: () -> Unit) {
    scope.launch {
        currentSnackbarData?.dismiss()
        val result = showSnackbar(message, actionLabel = actionLabel, duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) onAction()
    }
}
