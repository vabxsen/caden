package com.vabxsen.caden.ui.theme

import android.graphics.Color
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import com.vabxsen.caden.data.settings.ThemeMode

/**
 * Transparent, edge-to-edge system bars with icons that suit the theme: light icons on the dark set, dark ones
 * on the light set. Android 8.0 can't draw dark navigation-bar icons, so there the light set's navigation bar
 * gets a dark scrim instead.
 */
fun ComponentActivity.applyCadenSystemBars(dark: Boolean) {
    if (dark) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
    } else {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, NavigationScrim),
        )
    }
}

/**
 * Doesn't draw the screen until [ready] (the Theme setting has been read and composed, a few milliseconds at
 * start-up), so no frame shows in the wrong theme: the dark window, or the splash screen, stays until then.
 * Call in onCreate.
 */
fun ComponentActivity.holdFirstFrameUntil(ready: () -> Boolean) {
    val content = findViewById<View>(android.R.id.content)
    val start = System.nanoTime()
    content.viewTreeObserver.addOnPreDrawListener(
        object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                // An unreadable setting falls back to the default, so the time limit is only a guard.
                if (!ready() && System.nanoTime() - start < MAX_THEME_WAIT_NANOS) return false
                content.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        },
    )
}

/**
 * [CadenTheme] for a whole screen: keeps the system bars' icons in step with the theme. [onThemeShown] runs once
 * the screen has been composed with the setting (see [holdFirstFrameUntil]).
 */
@Composable
fun CadenScreenTheme(theme: ThemeMode?, onThemeShown: () -> Unit, content: @Composable () -> Unit) {
    val dark = isDarkTheme(theme)
    val activity = LocalActivity.current as? ComponentActivity
    DisposableEffect(activity, dark) {
        activity?.applyCadenSystemBars(dark)
        onDispose {}
    }
    if (theme != null) SideEffect(onThemeShown)
    CadenTheme(theme, content)
}

private const val MAX_THEME_WAIT_NANOS = 1_000_000_000L

private val NavigationScrim = CadenLightPalette.textPrimary.copy(alpha = 0.5f).toArgb()
