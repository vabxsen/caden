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

    // Type tiles: three across on Home (PDFs, Word, Excel). They grow with large fonts instead of cutting text.
    val TileHeight = 64.dp
    val TileRadius = 18.dp
    val TileHorizontalPadding = 14.dp
    val TileVerticalPadding = 12.dp
    val TileGap = 10.dp
    val TileIcon = 18.dp
    val TileIconGap = 8.dp

    /** Dialogs keep the rounder corner of the earlier, larger tiles. */
    val DialogRadius = 22.dp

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

    // Library tabs (Recent / Starred / Folders): a white track with the chosen tab filled in ink.
    val TabRowHeight = 44.dp
    val TabInset = 4.dp
    val TabGap = 4.dp
    val TabRowTopGap = 16.dp

    // Open file button: bottom-right on Home, above the system navigation bar.
    val FabHeight = 56.dp
    val FabStartPadding = 16.dp
    val FabEndPadding = 20.dp
    val FabIcon = 20.dp
    val FabIconGap = 10.dp
    val FabEdgeOffset = 20.dp
    val FabBottomOffset = 28.dp
    val FabElevation = 6.dp
    /** Material's own space beside a menu item's text, for the heading inside the Open file menu. */
    val MenuItemPadding = 12.dp
    /** The least space between the Open file button and the system navigation bar. */
    val FabNavBarGap = 8.dp
    /** Space between a snackbar and the Open file button under it. */
    val SnackbarGap = 12.dp

    /** Space to leave under scrolling content so the Open file button never covers the last item. */
    val FabClearance = FabHeight + FabBottomOffset + 16.dp

    // File grid (Recent, Starred, type lists): preview cards, two columns on a phone, more where there's room.
    val GridMinCellWidth = 160.dp
    val GridColumnGap = 12.dp
    val GridRowGap = 16.dp
    val PreviewHeight = 150.dp
    val PreviewRadius = 16.dp
    val CardElevation = 1.dp
    val PreviewToName = 8.dp
    val NameToDetail = 2.dp
    val BadgeHeight = 20.dp
    val BadgeHorizontalPadding = 7.dp
    val BadgeRadius = 6.dp
    val BadgeInset = 10.dp
    val ProgressBarHeight = 4.dp

    // Drawn previews (files with no picture of their own): page lines, a sheet grid or a book cover.
    /** Space between the type badge and the drawing under it (the drawing starts 34 dp down at 100% text). */
    val PreviewBadgeGap = 4.dp
    val PreviewDocSide = 22.dp
    val PreviewSheetSide = 14.dp
    val PreviewTitleLine = 6.dp
    val PreviewLine = 4.dp
    val PreviewLineGap = 6.dp
    val PreviewSheetHeader = 14.dp
    val PreviewSheetCellWidth = 34.dp
    val PreviewSheetCellHeight = 16.dp
    val PreviewGridLine = 1.dp
    val PreviewCoverPadding = 16.dp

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
    /** The type badge before the file name. */
    val ViewerBadgeGap = 8.dp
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

    // Viewer panels (direction C): the PDF and book controls, the Mark up panel, placing a signature
    /** A panel on `surface` along the foot of the viewer, its top corners rounded. */
    val PanelRadius = 28.dp
    val PanelElevation = 8.dp
    val PanelVerticalPadding = 16.dp
    /** Between a panel's rows. */
    val PanelGap = 12.dp
    /** A labelled tile: at least this wide (wider with larger text; a row that doesn't fit wraps). */
    val PanelTileMinWidth = 56.dp
    val PanelTileHeight = 64.dp
    val PanelTileGap = 8.dp
    val PanelTilePadding = 4.dp
    val PanelTileIcon = 22.dp
    val PanelTileIconGap = 6.dp
    /** The Mark up panel's colours: a dot this size in a [MinTouchTarget] circle, ringed when chosen. */
    val PanelSwatch = 30.dp
    val PanelSwatchGap = 6.dp
    /** Undo and Done. */
    val PanelButtonHeight = 48.dp
    /** In a window lower than this (a phone on its side) the Mark up panel is compact, so the page still shows. */
    val ShortWindowHeight = 480.dp
    val PanelCompactPadding = 8.dp
    /** The compact panel is a single row where each tile and Done get at least this much; else it takes two. */
    val PanelCompactTileWidth = 72.dp
    val PanelCompactDoneWidth = 96.dp
    val SliderPageLabelWidth = 36.dp
    /** Above and below the rows in the contents, highlight and choice sheets. */
    val ControlsVerticalPadding = 8.dp
    /** The ink "Save copy" button in the viewer's top bar. */
    val InkButtonPadding = 16.dp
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

    // Check for updates: Caden's icon in a progress ring
    val UpdateRing = 128.dp
    val UpdateRingStroke = 6.dp
    val UpdateIcon = 96.dp

    // Making a PDF
    /** A page in the grid: at least this wide, so three across on a phone. */
    val MakePageMinWidth = 96.dp
    /** Width to height of upright A4 paper. */
    const val A4_RATIO = 210f / 297f
    /** Dragging a page past the edge scrolls the grid by up to this much a frame. */
    val MakeDragScrollStep = 12.dp
    /** Cropping: the frame, and the dot on each corner (its touch area is [MinTouchTarget]). */
    val CropLine = 2.dp
    val CropHandle = 20.dp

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

    /** Check for updates: the icon shrinks this much and back, each way this long, while there is work going on. */
    const val BREATHE_MS = 900
    const val BREATHE_SCALE = 0.92f
    const val PRESSED_SCALE = 0.97f

    /** Making a PDF: a page picked up to be moved is drawn a little larger. */
    const val LIFTED_SCALE = 1.05f

    /** Material "standard" easing curve. */
    val StandardEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}
