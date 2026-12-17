package com.vabxsen.caden.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import com.vabxsen.caden.data.settings.ThemeMode

/**
 * Caden's look in the dark or the light token set, chosen by the Theme setting ([theme]; null until it is read,
 * which shows the default, dark). No dynamic colour.
 */
@Composable
fun CadenTheme(theme: ThemeMode?, content: @Composable () -> Unit) {
    val dark = isDarkTheme(theme)
    val colors = if (dark) CadenDarkPalette else CadenLightPalette
    CompositionLocalProvider(
        LocalCadenColors provides colors,
        LocalCadenTypography provides CadenTextStyles,
        LocalMinimumInteractiveComponentSize provides CadenDimens.MinTouchTarget,
    ) {
        MaterialTheme(
            colorScheme = colors.toMaterialColorScheme(dark),
            typography = CadenMaterialTypography,
            shapes = CadenMaterialShapes,
            content = content,
        )
    }
}

/** Whether [theme] means the dark set: System follows the device's dark theme, and the default is dark. */
@Composable
@ReadOnlyComposable
fun isDarkTheme(theme: ThemeMode?): Boolean = when (theme) {
    ThemeMode.LIGHT -> false
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.DARK, null -> true
}

/** Accessors for the design-system tokens, e.g. `CadenTheme.colors.pdf`. */
object CadenTheme {
    val colors: CadenColors
        @Composable @ReadOnlyComposable get() = LocalCadenColors.current

    val type: CadenTypography
        @Composable @ReadOnlyComposable get() = LocalCadenTypography.current
}
