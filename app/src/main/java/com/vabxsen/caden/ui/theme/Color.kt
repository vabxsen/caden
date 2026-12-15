package com.vabxsen.caden.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Design-system colour tokens (direction C: Tiles). Screens read these, never raw hex values. */
@Immutable
data class CadenColors(
    val background: Color,
    val surface: Color,
    val border: Color,
    val borderDashed: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val pdf: Color,
    val onPdf: Color,
    val word: Color,
    val onWord: Color,
    val excel: Color,
    val onExcel: Color,
    /** PowerPoint and EPUB have no Home tile; these mark their rows and dots. */
    val powerpoint: Color,
    val onPowerpoint: Color,
    val epub: Color,
    val onEpub: Color,
    val other: Color,
    /** Spreadsheet "paper" from the spec: white cells, light header cells and a 1 px grid. */
    val paper: Color,
    val paperHeader: Color,
    val paperGrid: Color,
    /** Text on paper (cell values, row numbers and column letters). */
    val onPaper: Color,
) {
    /** The orange `pdf` colour doubles as the brand accent (logo dot, sliders, focus). */
    val accent: Color get() = pdf

    /** Search matches: a translucent orange box, stronger for the current match. */
    val searchHit: Color get() = accent.copy(alpha = 0.35f)
    val searchHitCurrent: Color get() = accent.copy(alpha = 0.75f)
}

val CadenPalette = CadenColors(
    background = Color(0xFF121316),
    surface = Color(0xFF1D1F24),
    border = Color(0xFF2A2D33),
    borderDashed = Color(0xFF3A3D45),
    textPrimary = Color(0xFFF5F6F8),
    textSecondary = Color(0xFFA3A8B4),
    pdf = Color(0xFFFF7A59),
    onPdf = Color(0xFF17100D),
    word = Color(0xFF6C95FF),
    onWord = Color(0xFF0C1222),
    excel = Color(0xFF47DE9C),
    onExcel = Color(0xFF08170F),
    powerpoint = Color(0xFFF5B547),
    onPowerpoint = Color(0xFF1A1306),
    epub = Color(0xFFB68CFF),
    onEpub = Color(0xFF150E24),
    other = Color(0xFFC9CDD6),
    paper = Color(0xFFFFFFFF),
    paperHeader = Color(0xFFE3E7EF),
    paperGrid = Color(0xFFDCDFE6),
    onPaper = Color(0xFF121316),
)

internal val LocalCadenColors = staticCompositionLocalOf { CadenPalette }

/** Material 3 scheme built only from Caden tokens, so no default M3 colour leaks into components. */
internal fun CadenColors.toMaterialColorScheme(): ColorScheme = darkColorScheme(
    primary = pdf,
    onPrimary = onPdf,
    primaryContainer = pdf,
    onPrimaryContainer = onPdf,
    inversePrimary = pdf,
    secondary = word,
    onSecondary = onWord,
    secondaryContainer = surface,
    onSecondaryContainer = textPrimary,
    tertiary = excel,
    onTertiary = onExcel,
    tertiaryContainer = surface,
    onTertiaryContainer = textPrimary,
    background = background,
    onBackground = textPrimary,
    surface = background,
    onSurface = textPrimary,
    surfaceVariant = surface,
    onSurfaceVariant = textSecondary,
    surfaceTint = background,
    inverseSurface = textPrimary,
    inverseOnSurface = background,
    error = pdf,
    onError = onPdf,
    errorContainer = surface,
    onErrorContainer = pdf,
    outline = border,
    outlineVariant = border,
    surfaceBright = border,
    surfaceDim = background,
    surfaceContainerLowest = background,
    surfaceContainerLow = surface,
    surfaceContainer = surface,
    surfaceContainerHigh = surface,
    surfaceContainerHighest = border,
)
