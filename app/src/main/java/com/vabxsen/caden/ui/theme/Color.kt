package com.vabxsen.caden.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.vabxsen.caden.data.db.MarkColor

/**
 * Design-system colour tokens (direction C · Gallery), in a light set (the default) and a dark set with the same
 * names. Screens read these, never raw hex values.
 */
@Immutable
data class CadenColors(
    val background: Color,
    val surface: Color,
    val border: Color,
    val borderDashed: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    /** The brand accent: the logo dot, the current item, switches, focus and the cursor. */
    val accent: Color,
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
    /** Text on paper (cell values, row numbers and column letters), and the ink of a drawn signature. */
    val onPaper: Color,
    /** The yellow highlight beside the PDF, Word and Excel ones (approved 2026-12-17). */
    val highlightYellow: Color,
) {
    /** Search matches: a translucent orange box, stronger for the current match. */
    val searchHit: Color get() = accent.copy(alpha = 0.35f)
    val searchHitCurrent: Color get() = accent.copy(alpha = 0.75f)

    /** Selected PDF text: a lighter orange wash than a search match, so the text stays readable. */
    val selection: Color get() = accent.copy(alpha = 0.28f)

    /**
     * A highlight's colour. Highlights sit on paper, so they are the same in both themes: yellow and the dark set's
     * PDF, Word and Excel colours (the spec's own values). A saved copy writes them at full strength.
     */
    fun highlight(color: MarkColor): Color = when (color) {
        MarkColor.YELLOW -> highlightYellow
        MarkColor.PDF -> CadenDarkPalette.pdf
        MarkColor.WORD -> CadenDarkPalette.word
        MarkColor.EXCEL -> CadenDarkPalette.excel
    }

    /** A highlight drawn over the page: a wash, so the text under it stays readable. */
    fun highlightWash(color: MarkColor): Color = highlight(color).copy(alpha = 0.4f)

    /** PDF form fields that can be filled in: a faint blue wash over the paper, as most PDF apps show them. */
    val formField: Color get() = CadenDarkPalette.word.copy(alpha = 0.16f)

    /** The same, stronger, while the Mark up panel's Fill form tool is chosen. */
    val formFieldStrong: Color get() = CadenDarkPalette.word.copy(alpha = 0.32f)

    /** Over the part of a picture that cropping leaves out. The same in both themes, like the picture. */
    val cropShade: Color get() = CadenDarkPalette.background.copy(alpha = 0.6f)

    /**
     * "Dark page" is a reading mode, not part of the app's look: its page and ink keep the dark set's colours
     * in both themes.
     */
    val darkPage: CadenColors get() = CadenDarkPalette

    /**
     * The Home type tiles: the bright type colours with their dark text, the same in both themes (the C mockup's
     * tiles on the light background).
     */
    val tiles: CadenColors get() = CadenDarkPalette

    /** "Ink" controls (the chosen tab, Open file, Save copy, the chosen tool): [textPrimary] filled, this on top. */
    val onInk: Color get() = background

    /** A file preview's paper while its page is drawn, and behind drawn cards. */
    val previewPaper: Color get() = paper
}

/** The dark set (Settings, Theme, Dark). Its accent is the PDF orange. */
val CadenDarkPalette = CadenColors(
    background = Color(0xFF121316),
    surface = Color(0xFF1D1F24),
    border = Color(0xFF2A2D33),
    borderDashed = Color(0xFF3A3D45),
    textPrimary = Color(0xFFF5F6F8),
    textSecondary = Color(0xFFA3A8B4),
    accent = Color(0xFFFF7A59),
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
    highlightYellow = Color(0xFFFFD43B),
)

/**
 * The light set, Caden's default (approved 2026-12-15; background from direction C · Gallery, 2026-12-19): the
 * same roles on a light background. The accent is a deeper orange so it reads on white; the type colours are a
 * step deeper than the dark set's. On-colours and paper are unchanged.
 */
val CadenLightPalette = CadenColors(
    background = Color(0xFFEEF0F4),
    surface = Color(0xFFFFFFFF),
    border = Color(0xFFDADDE3),
    borderDashed = Color(0xFFB3B8C2),
    textPrimary = Color(0xFF121316),
    textSecondary = Color(0xFF5A606C),
    accent = Color(0xFFB8401A),
    pdf = Color(0xFFF0603A),
    onPdf = CadenDarkPalette.onPdf,
    word = Color(0xFF4F7BF5),
    onWord = CadenDarkPalette.onWord,
    excel = Color(0xFF17A56F),
    onExcel = CadenDarkPalette.onExcel,
    powerpoint = Color(0xFFC2820F),
    onPowerpoint = CadenDarkPalette.onPowerpoint,
    epub = Color(0xFF9A6BF0),
    onEpub = CadenDarkPalette.onEpub,
    other = Color(0xFF8A909C),
    paper = CadenDarkPalette.paper,
    paperHeader = CadenDarkPalette.paperHeader,
    paperGrid = CadenDarkPalette.paperGrid,
    onPaper = CadenDarkPalette.onPaper,
    highlightYellow = CadenDarkPalette.highlightYellow,
)

internal val LocalCadenColors = staticCompositionLocalOf { CadenLightPalette }

/** Material 3 scheme built only from Caden tokens, so no default M3 colour leaks into components. */
internal fun CadenColors.toMaterialColorScheme(dark: Boolean): ColorScheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
    primary = accent,
    onPrimary = onPdf,
    primaryContainer = accent,
    onPrimaryContainer = onPdf,
    inversePrimary = accent,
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
    error = accent,
    onError = onPdf,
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
