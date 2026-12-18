package com.vabxsen.caden.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.ui.unit.dp

/** Spacing and size tokens from the design system. */
object CadenDimens {
    // Screen
    val ScreenHorizontal = 20.dp
    val ScreenTop = 24.dp
    val SectionGap = 20.dp
    val LabelGap = 8.dp

    // Touch
    val MinTouchTarget = 44.dp

    // File-type tiles
    val TileHeight = 120.dp
    val TileRadius = 22.dp
    val TilePadding = 16.dp
    val TileGap = 12.dp
    val TileIcon = 26.dp
    val DashedBorderWidth = 1.5.dp
    val DashLength = 5.dp
    val DashGap = 4.dp

    // Source chips (40dp visual, centred in a 44dp touch target)
    val ChipHeight = 40.dp
    val ChipHorizontalPadding = 14.dp
    val ChipVerticalPadding = 6.dp
    val ChipGap = 8.dp

    // File rows
    val RowHeight = 60.dp
    val RowGap = 6.dp
    val RowBarWidth = 10.dp
    val RowBarHeight = 40.dp
    val RowBarToText = 14.dp

    // Icon buttons
    val IconButtonSize = 44.dp
    val IconButtonIcon = 20.dp

    // Floating nav pill
    val NavHeight = 64.dp
    val NavBottomOffset = 24.dp
    val NavBorderWidth = 1.dp
    val NavInnerPadding = 8.dp
    val NavItemWidth = 64.dp
    val NavItemHeight = 48.dp
    val NavItemGap = 4.dp
    val NavIcon = 22.dp

    /** Space to leave under scrolling content so the floating nav never covers it. */
    val NavClearance = NavHeight + NavBottomOffset + 16.dp

    // Misc
    val TypeDot = 8.dp
    val SearchFieldHeight = 48.dp
    val SearchFieldIcon = 18.dp
    val SearchFieldIconGap = 10.dp
    /** Search screen: space between the back button and the field. */
    val SearchBackGap = 12.dp
    val FieldHorizontalPadding = 14.dp
    val FieldBorderWidth = 1.dp
    /** Above and below the text in a field of several lines. */
    val FieldVerticalPadding = 12.dp

    // Viewers
    val ViewerBarHeight = 60.dp
    val ViewerBarTitleGap = 14.dp
    val ViewerBarActionGap = 8.dp
    val PageGap = 12.dp

    /** PDF pages can be shown in pairs in landscape, or on windows at least this wide. */
    val TwoPagesMinWidth = 600.dp
    val PagePillMargin = 12.dp
    val PagePillHorizontalPadding = 12.dp
    val PagePillVerticalPadding = 6.dp
    val MessageIcon = 40.dp
    val MessageGap = 16.dp
    val Spinner = 36.dp

    /** Viewer search bar: space between the field, the match count and the up/down buttons. */
    val SearchBarGap = 8.dp

    /** Sheet tabs: the chip row under a spreadsheet. Long sheet names end in "…" at this width. */
    val SheetTabsVerticalPadding = 6.dp
    val SheetTabMaxWidth = 200.dp

    /** Text viewer: space between the screen edges and the text. */
    val TextSidePadding = 20.dp

    /** Bottom sheets: space under the last row. */
    val SheetBottomPadding = 24.dp
    val SheetRowHeight = 52.dp

    // Settings and dialogs
    /** Two-choice pills (Normal / Dark page): the light "selected" pill sits this far inside the track. */
    val ChoiceInset = 4.dp
    val DialogPadding = 20.dp
    val DialogMaxWidth = 400.dp
    /** Space between a dialog's buttons. */
    val DialogButtonGap = 8.dp
    val LicenceTextPadding = 16.dp

    // PDF viewer controls
    /** Bottom controls: page slider row, then the button row. */
    val ControlsVerticalPadding = 8.dp
    val ControlsGap = 4.dp
    val SliderPageLabelWidth = 36.dp
    /** Thumbnails sheet: 3 columns, this far apart, with a 2 dp orange outline on the current page. */
    val ThumbnailGap = 12.dp

    /** EPUB chapter list: each level of nesting is indented this much more. */
    val ChapterIndent = 16.dp
    val ThumbnailOutline = 2.dp
    val ThumbnailLabelGap = 4.dp

    // PDF text selection and links
    /** The drop drawn under each end of a selection (its touch area is [MinTouchTarget]). */
    val SelectionHandle = 22.dp
    /** The Copy bar: this far from the selected text, with this much room either side of its label. */
    val SelectionToolbarGap = 8.dp
    val SelectionToolbarPadding = 18.dp
    /** A tap this close to a link (on screen) still opens it. */
    val LinkTouchSlop = 8.dp

    // PDF mark-up
    /** A highlight colour in the selection bar and the highlight sheet (its touch area is [MinTouchTarget]). */
    val MarkSwatch = 22.dp
    /** The ring around the chosen colour. */
    val MarkSwatchRing = 2.dp
    val MarkSwatchRingGap = 3.dp
    /** The note mark at the end of a highlight that has a note, the same size on screen at any zoom. */
    val NoteBadge = 18.dp
    /** The thin divider between groups in the selection bar. */
    val ToolbarDivider = 1.dp
    val ToolbarDividerHeight = 20.dp
    /** The colour bar beside a quoted highlight. */
    val QuoteBarWidth = 4.dp
    val QuoteGap = 12.dp
    /** Drawing a signature: the pad's height, the pen's width and the line to sign on. */
    val SignaturePadHeight = 200.dp
    val SignaturePen = 3.dp
    val SignatureLine = 1.dp
    /** Placing a signature: its frame, and the corner handle that resizes it (touch area [MinTouchTarget]). */
    val SignatureFrame = 1.5.dp
    val SignatureHandle = 16.dp

    // Browse
    val FolderIcon = 22.dp
}

/** Motion tokens: quick (150–250 ms) with standard easing. */
object CadenMotion {
    const val FAST_MS = 150
    const val STANDARD_MS = 200
    const val SLOW_MS = 250

    /** The PDF page pill fades out this long after scrolling stops. */
    const val PAGE_PILL_HIDE_MS = 1500L

    /** A spinner only appears if opening takes longer than this (no flash on fast opens). */
    const val SPINNER_DELAY_MS = 400L

    /** Searching inside a file waits this long after the last keystroke. */
    const val SEARCH_DEBOUNCE_MS = 250L

    /** Settings, "Make Caden the default": pause between one "Open with" box and the next. */
    const val NEXT_STEP_PAUSE_MS = 400L
    const val PRESSED_SCALE = 0.97f

    /** Material "standard" easing curve. */
    val StandardEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}
