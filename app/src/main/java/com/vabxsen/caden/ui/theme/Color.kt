package com.vabxsen.caden.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.vabxsen.caden.data.db.MarkColor

/**
 * Design-system colour tokens (black and orange, Jan 2027), in a dark set (the default) and a light set with the same
 * names. Orange is the only colour of the app's own controls. Screens read these, never raw hex values.
 */
@Immutable
data class CadenColors(
    val background: Color,
    val surface: Color,
    /** Buttons and tiles that sit on a [surface] panel. */
    val raised: Color,
    /** Dropdown menus, which float over cards and panels. */
    val menu: Color,
    val border: Color,
    val borderDashed: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    /**
     * The bright orange: the logo dot, icons, the page slider, the current item, focus and the cursor. Never behind
     * white text, which needs the deeper [ink].
     */
    val accent: Color,
    /**
     * "Ink" controls (the chosen tab, Open file, Save copy, the chosen tool), type badges and switches: this deeper
     * orange, filled, with [onInk] on top. Too dark for small text on the dark background, which uses [accent].
     */
    val ink: Color,
    val onInk: Color,
    /** Spreadsheet "paper" from the spec: white cells, light header cells and a 1 px grid. */
    val paper: Color,
    val paperHeader: Color,
    val paperGrid: Color,
    /** Text on paper (cell values, row numbers and column letters), and the ink of a drawn signature. */
    val onPaper: Color,
    /**
     * The four highlight colours. They belong to the document, not to the app's look:
     * the same in both themes, and written into saved copies.
     */
    val highlightYellow: Color,
    val highlightOrange: Color,
    val highlightBlue: Color,
    val highlightGreen: Color,
    /** Behind the owl where a screen shows the app icon: the launcher icon's background (values/colors.xml). */
    val appIcon: Color,
) {
    /** Search matches: a translucent orange box, stronger for the current match. */
    val searchHit: Color get() = accent.copy(alpha = 0.35f)
    val searchHitCurrent: Color get() = accent.copy(alpha = 0.75f)

    /** Selected PDF text: a lighter orange wash than a search match, so the text stays readable. */
    val selection: Color get() = accent.copy(alpha = 0.28f)

    /** A highlight's colour. The names PDF, WORD and EXCEL are from when file types had these colours. */
    fun highlight(color: MarkColor): Color = when (color) {
        MarkColor.YELLOW -> highlightYellow
        MarkColor.PDF -> highlightOrange
        MarkColor.WORD -> highlightBlue
        MarkColor.EXCEL -> highlightGreen
    }

    /** A highlight drawn over the page: a wash, so the text under it stays readable. */
    fun highlightWash(color: MarkColor): Color = highlight(color).copy(alpha = 0.4f)

    /** PDF form fields that can be filled in: a faint blue wash over the paper, as most PDF apps show them. */
    val formField: Color get() = highlightBlue.copy(alpha = 0.16f)

    /** The same, stronger, while the Mark up panel's Fill form tool is chosen. */
    val formFieldStrong: Color get() = highlightBlue.copy(alpha = 0.32f)

    /** Over the part of a picture that cropping leaves out. The same in both themes, like the picture. */
    val cropShade: Color get() = CadenDarkPalette.background.copy(alpha = 0.6f)

    /**
     * "Dark page" is a reading mode, not part of the app's look: its page and ink keep the dark set's colours
     * in both themes.
     */
    val darkPage: CadenColors get() = CadenDarkPalette

    /** A file preview's paper while its page is drawn, and behind drawn cards. */
    val previewPaper: Color get() = paper
}

/** The dark set, Caden's default: black and dark greys, white text and orange (approved 2027-01-02). */
val CadenDarkPalette = CadenColors(
    background = Color(0xFF0B0B0C),
    surface = Color(0xFF1A1A1C),
    raised = Color(0xFF28282C),
    menu = Color(0xFF242428),
    border = Color(0xFF3A3A40),
    borderDashed = Color(0xFF5A5A62),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFFA8A8AD),
    accent = Color(0xFFFF5A1F),
    ink = Color(0xFFDB3700),
    onInk = Color(0xFFFFFFFF),
    paper = Color(0xFFFFFFFF),
    paperHeader = Color(0xFFE3E7EF),
    paperGrid = Color(0xFFDCDFE6),
    onPaper = Color(0xFF121316),
    highlightYellow = Color(0xFFFFD43B),
    highlightOrange = Color(0xFFFF7A59),
    highlightBlue = Color(0xFF6C95FF),
    highlightGreen = Color(0xFF47DE9C),
    appIcon = Color(0xFFED3901),
)

/**
 * The light set (Settings, Theme, Light): the same roles on a light background, with the same orange [CadenColors.ink].
 * The accent is a deeper orange so it reads as small text on white. Paper and highlights are unchanged.
 */
val CadenLightPalette = CadenColors(
    background = Color(0xFFEEF0F4),
    surface = Color(0xFFFFFFFF),
    raised = Color(0xFFEEF0F4),
    menu = Color(0xFFFFFFFF),
    border = Color(0xFFDADDE3),
    borderDashed = Color(0xFFB3B8C2),
    textPrimary = Color(0xFF121316),
    textSecondary = Color(0xFF5A606C),
    accent = Color(0xFFCC2F00),
    ink = CadenDarkPalette.ink,
    onInk = CadenDarkPalette.onInk,
    paper = CadenDarkPalette.paper,
    paperHeader = CadenDarkPalette.paperHeader,
    paperGrid = CadenDarkPalette.paperGrid,
    onPaper = CadenDarkPalette.onPaper,
    highlightYellow = CadenDarkPalette.highlightYellow,
    highlightOrange = CadenDarkPalette.highlightOrange,
    highlightBlue = CadenDarkPalette.highlightBlue,
    highlightGreen = CadenDarkPalette.highlightGreen,
    appIcon = CadenDarkPalette.appIcon,
)

internal val LocalCadenColors = staticCompositionLocalOf { CadenDarkPalette }

/** Material 3 scheme built only from Caden tokens, so no default M3 colour leaks into components. */
internal fun CadenColors.toMaterialColorScheme(dark: Boolean): ColorScheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
    primary = accent,
    onPrimary = background,
    primaryContainer = ink,
    onPrimaryContainer = onInk,
    inversePrimary = accent,
    secondary = accent,
    onSecondary = background,
    secondaryContainer = surface,
    onSecondaryContainer = textPrimary,
    tertiary = accent,
    onTertiary = background,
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
    error = accent,
    onError = background,
    errorContainer = surface,
    onErrorContainer = accent,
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
