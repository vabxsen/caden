package com.vabxsen.caden.ui.theme

import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/** Caden is dark-only: there is no light scheme and no dynamic colour. */
@Composable
fun CadenTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalCadenColors provides CadenPalette,
        LocalCadenTypography provides CadenTextStyles,
        LocalMinimumInteractiveComponentSize provides CadenDimens.MinTouchTarget,
    ) {
        MaterialTheme(
            colorScheme = CadenPalette.toMaterialColorScheme(),
            typography = CadenMaterialTypography,
            shapes = CadenMaterialShapes,
            content = content,
        )
    }
}

/** Accessors for the design-system tokens, e.g. `CadenTheme.colors.pdf`. */
object CadenTheme {
    val colors: CadenColors
        @Composable @ReadOnlyComposable get() = LocalCadenColors.current

    val type: CadenTypography
        @Composable @ReadOnlyComposable get() = LocalCadenTypography.current
}
