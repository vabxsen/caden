package com.vabxsen.caden.ui.theme

import android.app.UiModeManager
import android.content.Context
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.graphics.drawable.toDrawable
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
 * start-up), so no frame shows in the wrong theme: the window background, or the splash screen, stays until then.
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
 * Tells Android which theme Caden uses (Android 12+), so the splash screen and window background of the next
 * start come from the matching resources. Android keeps it for the app; a value that hasn't changed does nothing.
 */
fun Context.syncAppNightMode(theme: ThemeMode) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val uiModeManager = getSystemService(UiModeManager::class.java) ?: return
    uiModeManager.setApplicationNightMode(
        when (theme) {
            ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
            ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
            // Follow the phone's dark theme.
            ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
        },
    )
}

/**
 * [CadenTheme] for a whole screen: keeps the system bars' icons and the window background in step with the
 * theme, and tells Android the theme for the next splash. [onThemeShown] runs once the screen has been composed
 * with the setting (see [holdFirstFrameUntil]).
 */
@Composable
fun CadenScreenTheme(theme: ThemeMode?, onThemeShown: () -> Unit, content: @Composable () -> Unit) {
    val dark = isDarkTheme(theme)
    val activity = LocalActivity.current as? ComponentActivity
    val background = (if (dark) CadenDarkPalette else CadenLightPalette).background.toArgb()
    // Also after every configuration change: enableEdgeToEdge keeps the first style it was ever given and applies that
    // one again on each change. A new theme causes one itself (syncAppNightMode), which would put the icons back to
    // the colour they had when the screen opened.
    val configuration = LocalConfiguration.current
    DisposableEffect(activity, dark, configuration) {
        activity?.applyCadenSystemBars(dark)
        onDispose {}
    }
    DisposableEffect(activity, background) {
        activity?.window?.setBackgroundDrawable(background.toDrawable())
        onDispose {}
    }
    LaunchedEffect(activity, theme) {
        if (theme != null) activity?.applicationContext?.syncAppNightMode(theme)
    }
    if (theme != null) SideEffect(onThemeShown)
    CadenTheme(theme, content)
}

/** Whether the window is in night mode now: the starting guess for the system bars, before the setting is read. */
fun Context.isNightModeActive(): Boolean =
    (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
        android.content.res.Configuration.UI_MODE_NIGHT_YES

private const val MAX_THEME_WAIT_NANOS = 1_000_000_000L

private val NavigationScrim = CadenLightPalette.textPrimary.copy(alpha = 0.5f).toArgb()
