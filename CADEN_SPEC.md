# Caden build prompt

Dec 13, 2026 · Vaibhav Sen

## How to use this prompt

Save this doc as `CADEN_SPEC.md` in an empty project folder, start Claude Code there, and build one phase at a time. Everything from "Role and goal" down is written for Claude Code.

1. Export this doc as Markdown and save it as `CADEN_SPEC.md` in the empty folder.
2. Have Android Studio installed (with JDK 17+ and the Android SDK) and a phone with USB debugging on.
3. Start Claude Code in that folder and send: `Read CADEN_SPEC.md fully. Build Phase 1 only, then stop and tell me how to test it.`
4. Install the build on your phone and test it. Only then send: `Phase 1 works. Build Phase 2.` Repeat until done.
5. If something breaks, paste the exact error or describe what you saw, and ask Claude Code to fix it before moving on.

Keep this file in the repo. Claude Code should re-read it at the start of every new session.

## Role and goal

You are a senior Android engineer. Build **Caden**, a fast Android app that works fully offline and opens PDF, Word (.docx) and Excel (.xlsx) files. It is a personal app for one user, not for the Play Store, but build it to production quality.

What Caden must do:

- Open PDF, .docx, .xlsx, .csv and .txt files from the system "Open with" menu, from a file picker, and from common folders (Downloads, WhatsApp, Telegram).
- Show PDFs page by page with smooth scrolling, pinch zoom, page jump, thumbnails and a dark page mode.
- Show Word documents as readable pages and Excel files as scrollable tables with sheet tabs.
- Remember recent files, starred files and the last page read in each PDF.
- Make a PDF from photos and camera pictures (added Dec 31, 2026).
- Work with no internet at all, except to update itself when asked. Never upload or send a file anywhere.

Out of scope for v1: editing the text of documents, cloud sync, accounts, ads and analytics. (Annotations, forms, signing and more formats were added on Dec 13, 2026: see "Added features". Making PDFs from pictures was added on Dec 31, 2026: see "Making a PDF".)

Working rules for you:

- Build in the phases listed under "Build phases". Finish one phase, make sure `./gradlew assembleDebug` and `./gradlew lint` pass, then stop and tell me how to test it.
- If something in this spec is unclear or impossible, say so and propose an option. Do not silently change the design or the stack.
- Keep a short `NOTES.md` with decisions you made and known limitations.

## Tech stack and project setup

Use Kotlin and Jetpack Compose in a single-module Gradle project, with the latest stable versions of every library at the time you set it up.

| Area | Choice | Notes |
|---|---|---|
| Language | Kotlin | Coroutines + Flow for all async work |
| UI | Jetpack Compose, Material 3 | Customise M3 to match the design system below, do not use default M3 colours |
| Navigation | Navigation Compose | Type-safe routes |
| State | ViewModel + `StateFlow` | One `UiState` data class per screen |
| DI | Hilt | Keep modules small |
| Database | Room (with KSP) | Recents, starred, reading progress |
| Settings | DataStore Preferences | Viewer and app settings |
| PDF | Android `PdfRenderer` | Built in, no extra library |
| Word / Excel | `WebView` + bundled JS libraries | See "Word and Excel viewer" |
| Images | Coil | Only for cached thumbnails |
| Fonts | Space Grotesk + Inter | Bundle the font files in `res/font`, no downloadable fonts |

Project settings:

- App name `Caden`, package `com.vabxsen.caden`.
- `minSdk` 26, `targetSdk` and `compileSdk` = latest stable.
- Kotlin version catalog (`libs.versions.toml`) for all dependencies.
- Release build with R8 minify and resource shrinking on. Target APK size under 10 MB.
- Internet (changed Dec 26, 2026): the `INTERNET` and `REQUEST_INSTALL_PACKAGES` permissions are only for **Check for updates**. Caden goes online only when the user taps it, and only to GitHub over HTTPS. The viewers' `WebView` blocks the network.
- Storage permissions (changed Dec 25, 2026): `MANAGE_EXTERNAL_STORAGE` ("All files access"), and `READ_EXTERNAL_STORAGE` on Android 8 to 10 only, so the type lists and Search can show every file on the phone. Optional: Caden asks in those screens and works without it. It only reads with it, through `MediaStore` and `ContentResolver`. All other file access goes through the Storage Access Framework.

Package layout:

```
com.vabxsen.caden
├── ui/theme          colours, type, shapes
├── ui/components     tiles, chips, file rows, nav bar
├── ui/home           Home screen
├── ui/browse         Category and folder lists
├── ui/starred
├── ui/settings
├── ui/make           New PDF and page editor screens
├── viewer/pdf        PdfRenderer viewer
├── viewer/office     WebView viewer for docx/xlsx/csv
├── viewer/text       Plain text viewer
├── data/db           Room entities, DAOs
├── data/files        URI helpers, file type detection
├── data/make         Pictures to PDF
└── data/settings     DataStore
```

## Design system (direction C · Gallery)

Caden opens in a black theme with one colour, orange: white text, black type tiles with orange icons, and files shown as previews. Light stays in Settings › Theme (System / Dark / Light) with the same layout and the same orange. The layout is direction C · Gallery (December 2026); the black and orange colours replaced its light, colour-coded ones in January 2027 (see "Black and orange" in `NOTES.md`). Put every value below in `ui/theme` as named tokens and never hard-code colours in screens.

**Colours**

| Token | Dark (default) | Light | Used for |
|---|---|---|---|
| `background` | `#0B0B0C` | `#EEF0F4` | Screen background |
| `surface` | `#1A1A1C` | `#FFFFFF` | Type tiles, tab track, icon buttons, buttons, panels |
| `raised` | `#28282C` | `#EEF0F4` | Buttons and tiles on a panel |
| `menu` | `#242428` | `#FFFFFF` | Dropdown menus |
| `border` | `#3A3A40` | `#DADDE3` | Outlines, dividers, the slider's empty track |
| `borderDashed` | `#5A5A62` | `#B3B8C2` | Empty choices, switched-off tools |
| `textPrimary` | `#FFFFFF` | `#121316` | Main text, header and tool icons |
| `textSecondary` | `#A8A8AD` | `#5A606C` | Metadata, section labels, unselected tabs |
| `accent` | `#FF5A1F` | `#CC2F00` | Logo dot, file type and menu icons, page slider, reading progress, current item, focused states |
| `ink` / `onInk` | `#DB3700` / `#FFFFFF` | same | Filled controls, type badges, book covers, switches |
| `paper` / `paperHeader` / `paperGrid` | `#FFFFFF` / `#E3E7EF` / `#DCDFE6` | same | Preview cards, sheet grids |
| `highlightYellow` / `Orange` / `Blue` / `Green` | `#FFD43B` / `#FF7A59` / `#6C95FF` / `#47DE9C` | same | Highlights and notes on PDFs |

- There are two oranges because white text needs the deeper one (4.6:1 on `ink`), and small text on black needs the brighter one (6.3:1 for `accent`). Never put white text on `accent`, or small `ink` text on the background.
- "Ink" means an `ink` fill with `onInk` text: the chosen tab, the Open file button, Save copy, Save PDF and the chosen Mark up tool.
- File types have no colours of their own. Their icon, badge and label tell them apart.

**Typography**

- Headings, tile labels and the wordmark use **Space Grotesk** (600–700). Everything else uses **Inter** (400–600).
- Wordmark: `caden` in lowercase Space Grotesk 28 sp, bold, letter spacing −0.03 em, followed by an orange `.`
- Tile label 17 sp bold. Section title ("Opened lately") Space Grotesk 18 sp semibold. Book-cover title Space Grotesk 18 sp bold.
- Tab label Inter 14 sp semibold. Type badge Inter 10 sp bold, letter spacing 0.04 em. File name 15 sp semibold. Metadata 13 sp regular in `textSecondary`. Section labels (Settings) 13 sp semibold, all caps, letter spacing 0.06 em, `textSecondary`.

**Shapes and spacing**

- Screen padding 20 dp left/right, 24 dp top. Vertical gap between sections 20 dp.
- **Tabs**: a segmented row 16 dp under the header, 44 dp tall, on a `surface` track with 4 dp inset. The chosen tab is an ink pill with a 10 dp radius.
- **Type tiles**: three across, 64 dp tall, 18 dp radius, 14 dp horizontal and 12 dp vertical padding, 10 dp gap, on `surface`. Label on the left, 18 dp `accent` icon on the right. When the widest label doesn't fit a third of the width (large text, narrow screens), the tiles stack as full-width rows.
- **File grid**: adaptive columns at least 160 dp wide (two on a phone, more on tablets and in landscape), 12 dp across and 16 dp down. A card is a 150 dp preview (16 dp radius, 1 dp elevation, on `paper`), then the file name 8 dp below and the detail line 2 dp below that.
  - Type badge ("PDF", "DOCX"…): 20 dp tall, 6 dp radius, 7 dp side padding, 10 dp in from the top-left corner, in ink. On a book cover the colours swap.
  - Progress: a 4 dp bar along the foot of the preview, in `accent`, when the page or percentage is known.
- **Open file button**: a 56 dp ink pill, 20 dp radius, 6 dp elevation, a 20 dp plus icon and "Open file". It sits 20 dp from the right edge and 28 dp above the bottom, or 8 dp above the system navigation bar when that is taller.
- **Viewer panel** (PDF and EPUB controls, Mark up, signature placement): `surface`, 28 dp top corners, 8 dp elevation, 16 dp vertical padding, 12 dp between rows. Buttons are labelled tiles at least 56 dp wide and 64 dp tall, 8 dp apart, 18 dp radius (as the type tiles), with a 22 dp icon over an Inter 12 sp semibold label; a chosen or switched-on tile is ink. Tiles wrap onto more rows when they don't fit (large text). Panel buttons are 48 dp tall.
- **New PDF pages**: columns at least 96 dp wide (three on a phone), each an A4 sheet on `paper` with its number under it. A page being dragged is drawn at 1.05. Cropping: a 2 dp `accent` frame with a 20 dp dot on each corner (44 dp touch areas), and what is left out under 60% of the dark `background`.
- **Rows** (folders, folder contents, search results): 60 dp tall, a 22 dp `accent` icon (the file type's, or a folder), then name and metadata.
- Icon buttons: 44 × 44 dp minimum, 14 dp radius, `surface` background.
- Every touch target at least 44 dp. Text contrast at least 4.5:1.

**Icons and app icon**

- Outline icons, 2 dp stroke, from Material Symbols (Outlined) or Lucide drawn as vector drawables. No emoji.
- App icon: an adaptive icon of a standing owl in one cream shape (`#FEF5E4`) on orange-red `#ED3901`. Its eyes, its beak and the gap beside its wing are cut out of the shape. The same shape is the monochrome layer for themed icons.
- The window and splash use the theme's background. On Android 12+ Caden tells Android the chosen theme so the next splash matches; on 8 to 11 the splash is always the dark one.

**Motion**

- Keep it quick: 150–250 ms, standard easing. Tiles and cards scale to 0.97 on press. Tabs crossfade. Screen transitions are a short fade + slide. Previews fade in when they arrive. Respect the system "remove animations" setting.

## Screens and navigation

Home holds three tabs (Recent, Starred, Folders) and the Open file button. Type lists, folders, Search, Settings and the viewers open on top of it, each with Back. Viewers open full screen.

**1. Home** (start screen)

- Header row: wordmark `caden.` on the left. On the right, a Search icon button and a Settings icon button.
- Tabs: **Recent**, **Starred**, **Folders**. The chosen tab survives rotation, each tab keeps its scroll position, and Back on Starred or Folders returns to Recent.
- **Open file** button, bottom-right on every tab. Its menu: Any file, Downloads, WhatsApp, Telegram, Drive. Each opens the system picker for all supported types, pointed at that place (see "Opening files"). Below a divider, under "Make a PDF": From photos and With the camera (see "Making a PDF"). Each item has an orange icon. Snackbars sit above the button.
- **Recent tab**: three type tiles, **PDFs**, **Word** and **Excel**, each opening that type's list. Then "Opened lately" and the last 8 opened files as preview cards. The detail line is the progress ("Page 34 of 82", "Slide 9 of 9", "88% read") or a relative time like "Yesterday". Tap opens the file. Long-press opens a bottom sheet: Star/Unstar, Share, Open with another app, Remove from recents. Empty state: "Files you open show up here".
- **Starred tab**: starred files as preview cards, most recently opened first. Empty state: "Star a file to keep it here".
- **Folders tab**: folders the user granted with "Add folder" (`ACTION_OPEN_DOCUMENT_TREE`) as rows, with the Add folder button at the end. Tap opens one. Swipe or long-press removes it (releases the persisted permission). Empty state: "Folders you add show up here".

**Previews**

- PDF: the first page, rendered 480 px wide on white. EPUB: the book's cover (EPUB 3 `cover-image`, or EPUB 2 `<meta name="cover">`). Previews keep the top of the page or cover, at most square; the card crops it from the top.
- Word, Excel, CSV, TXT and PowerPoint, and any locked, damaged or unreadable file: a drawn card. Page lines under an orange title line for documents, a header and cell grid for sheets, the book's name on an orange cover for books.
- Previews are cached on disk (`cacheDir/thumbs/`, WebP, keyed by a hash of the file's address and size, at most 20 MB, least recently shown removed first) and in memory (16 MB), made off the main thread, at most two at a time. The drawn card shows until the preview arrives, then the preview fades in. A file that leaves the library loses its preview.

**2. Type list** (PDFs / Word / Excel)

- Title in Space Grotesk with a small orange dot.
- Every file of that type on the phone as preview cards, plus files in granted folders. Sort menu: Recent, Name, Size. The list follows the phone's files while it is open.
- Until the user allows All files access, a card at the top ("Show every file on this phone", with an ink **Allow access** button) opens Android's switch for it. The list then holds recents and files in granted folders, and a "Find more" button opens the picker filtered to that type's MIME types.

**3. Folder**

- A granted folder's supported files and subfolders as rows (`DocumentFile`), loaded off the main thread, folders first, then files by name.

**4. Search**

- A text field focused on open. Searches file names across recents, starred, granted folders and, with All files access, the whole phone as you type (debounce 250 ms). Without that access, the same card as in the type lists offers it under the results. Results grouped by type, as rows.

**5. Settings**

- Default viewer for PDF, Word and Excel, and Make Caden the default.
- Theme: System / Dark / Light (Dark by default).
- Default PDF page mode: Normal / Dark page.
- PDF scroll direction: Vertical / Horizontal (page by page).
- Keep screen on while reading: on/off.
- Clear recents. Saved signature.
- About: version; **Check for updates**, which asks GitHub for the newest release, downloads its APK and hands it to Android's installer, in a bottom sheet: Caden's icon in a ring that turns while checking and installing and fills up with the download, a line saying what is happening, and Cancel. The download is checked (SHA-256, package, version, signing key) before the installer opens; open-source licences for the bundled JS libraries and fonts.

**6. Viewers**: PDF, Office (docx/xlsx/csv/doc/xls/pptx), EPUB and Text, each described in its own section below. All viewers share a top bar: a back button on `surface`, the type badge, the file name (one line, ellipsis), and actions (search where supported, star, more menu with Share, Open with another app, File info).

- **PDF controls**: a panel on `surface` with rounded top corners. The page slider, then labelled buttons: Pages, **Mark up** (only when at least one tool works for this PDF), Dark page, Go to page, Share. EPUB controls use the same panel style.
- **Mark up panel**: docked in place of the PDF controls (not modal: the page above stays scrollable and selectable). A "Mark up" heading with the page number, then the tools: Highlight (selecting text shows Copy and one **Highlight** button in the chosen colour), Note (the same with **Add note**, which opens the note dialog), Sign (an action: place the saved signature on the page on show, or draw one first; the panel comes back after), Fill form (a hint line and a stronger field wash; fields stay tappable in every mode). A line says what to do with the chosen tool. Then the four highlight colours (30 dp swatches in 44 dp touch areas), Undo and Done. Tools this PDF can't use are hidden: Highlight and Note on a PDF with no text (Caden looks at the page on show and the first 20 pages; a line says why), Sign and Fill form where Caden can't write. While the panel is open, Search, Star and More step aside, and when there's something to save an ink **Save copy** button shows in the top bar. A tap on the page doesn't hide the bars, and Back closes the panel. In a window under 480 dp tall (a phone on its side) the panel is compact: tools, colours, Undo and Done in one row, or two if they don't fit, without the heading and hint. In Horizontal scroll the page is fitted between the top bar and the panel.
- **Undo** covers, for the session: adding or deleting a highlight or note, changing a colour or a note, and placing, moving or removing a signature. Form entries are changed by editing the field.

## Opening files

Every file reaches Caden as a `content://` URI, through "Open with", "Share", the picker, a granted folder or, with All files access, the phone's own file index (`MediaStore`). Never assume a real file path.

**"Open with" and "Share" support**

Register one `ViewerActivity` entry point (or a trampoline activity that routes into the Compose nav graph) with these intent filters:

```xml
<intent-filter>
    <action android:name="android.intent.action.VIEW" />
    <category android:name="android.intent.category.DEFAULT" />
    <category android:name="android.intent.category.BROWSABLE" />
    <data android:scheme="content" />
    <data android:scheme="file" />
    <data android:mimeType="application/pdf" />
    <data android:mimeType="application/vnd.openxmlformats-officedocument.wordprocessingml.document" />
    <data android:mimeType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" />
    <data android:mimeType="text/csv" />
    <data android:mimeType="text/comma-separated-values" />
    <data android:mimeType="text/plain" />
</intent-filter>
<intent-filter>
    <action android:name="android.intent.action.SEND" />
    <category android:name="android.intent.category.DEFAULT" />
    <data android:mimeType="application/pdf" />
    <data android:mimeType="application/vnd.openxmlformats-officedocument.wordprocessingml.document" />
    <data android:mimeType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" />
</intent-filter>
```

Some apps send files as `application/octet-stream`. Add a second VIEW filter for that MIME type and decide by sniffing the file (below); if it is not a supported type, show "Caden can't open this file" with an "Open with another app" button.

**Keeping access for Recents**

- Picker results (`ACTION_OPEN_DOCUMENT`): call `takePersistableUriPermission` so Recents can reopen them later.
- Files from the phone's index need no grant and no copy for as long as All files access is on.
- URIs from other apps (VIEW/SEND) usually give only temporary access. Try to persist; if that fails, copy the file into `cacheDir/inbox/` with a stable name (hash of URI + size) and store the copy's URI in Recents. Cap the inbox at 1 GB and delete the oldest copies first. Skip copying files over 300 MB and tell the user they won't appear in Recents.
- When a recent file can no longer be opened (deleted, permission gone), show "This file is no longer available" and offer to remove it from Recents.

**File type detection** (in this order)

1. `ContentResolver.getType(uri)`.
2. Extension of `OpenableColumns.DISPLAY_NAME`.
3. Magic bytes: `%PDF` = PDF. A ZIP header (`PK`) = look inside: `word/document.xml` = docx, `xl/workbook.xml` = xlsx.

Also read the display name and size from `OpenableColumns` for the top bar and the info sheet.

**Open file places**

The Open file button's menu lists Any file and four places. Each place launches `ACTION_OPEN_DOCUMENT` with all supported MIME types and `DocumentsContract.EXTRA_INITIAL_URI` pointed at the folder. The picker treats this as a hint and may ignore it, which is fine.

| Place | Initial folder (primary storage) |
|---|---|
| Downloads | `Download` |
| WhatsApp | `Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents` |
| Telegram | `Telegram/Telegram Documents`, falling back to `Android/media/org.telegram.messenger/Telegram/Telegram Documents` |
| Drive | No initial folder. Open the picker; the user picks Google Drive from its side menu |

Build the initial URIs with `DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:<path>")`.

Note for the Folders tab: on Android 11+ the system does not let apps take tree access to the Downloads root or the root of internal storage. Show a clear message if the user tries, and suggest picking a subfolder instead.

## PDF viewer

Render PDFs with Android's built-in `PdfRenderer` into bitmaps and show them in Compose. The viewer must scroll at 60 fps on a mid-range phone with a 200-page PDF.

**Opening and rendering**

- Open with `contentResolver.openFileDescriptor(uri, "r")` and `PdfRenderer(pfd)`. Close both when the screen leaves.
- `PdfRenderer` allows only one open page at a time and is not thread-safe. Wrap it in a small `PdfDocumentRenderer` class that runs all calls on one single-threaded dispatcher (or guards them with a `Mutex`).
- On open, read every page's width and height once and keep them, so the list can lay out pages at the right aspect ratio before their bitmaps exist (no jumping).
- Render each page to an `ARGB_8888` bitmap. Fill it white first (PDF pages are transparent), then `page.render(bitmap, null, matrix, RENDER_MODE_FOR_DISPLAY)`.
- Bitmap width = screen width × current zoom, capped at 4096 px on the long side. Above that, scale the existing bitmap instead of re-rendering.
- Keep an `LruCache<PageKey, Bitmap>` sized at about 1/8 of the app's max heap. Render visible pages first, then 2 pages ahead and 1 behind. Cancel renders for pages that scroll away.
- While a page renders, show a `surface`-coloured placeholder at the correct size.

**Layout and gestures**

- Vertical mode: `LazyColumn` of pages with 12 dp gaps on the `background` colour. Horizontal mode: `HorizontalPager`, one page per screen.
- Pinch to zoom from 1× to 5×, with panning. Double-tap toggles 1× and 2.5× around the tap point. After zooming stops for 200 ms, re-render visible pages at the new sharpness.
- Tap once on the page to show or hide the top bar and bottom controls (full-screen reading), except while the Mark up panel is open.

**Controls**

- A small pill at the top right shows "34 / 82" while scrolling and fades out after 1.5 s.
- Bottom controls: the viewer panel, with a page slider (`accent` thumb and track) with the first and last page numbers at either end, then tiles for Pages, Mark up, Dark page (on/off), Go to page and Share.
- **Go to page**: a dialog with a number field.
- **Pages**: a bottom sheet with a 3-column grid of small page renders (separate low-res cache). The current page has an orange outline. Tap to jump.
- **Dark page mode**: draw the page with a `ColorFilter` from a colour matrix that inverts it, so white paper becomes near-black and text becomes light. Note in `NOTES.md` that photos will also look inverted.
- **Keep screen on** while the viewer is open, if the setting is on.

**Memory and progress**

- Save the current page and zoom to Room every time the page changes (debounced 500 ms) and when leaving. Reopening a PDF returns to that page.
- Survive rotation and process death: keep the page index in `SavedStateHandle`.

**Password-protected PDFs and search**

- If `PdfRenderer` throws `SecurityException`, the file is password-protected. On devices where the newer `PdfRenderer` APIs with `LoadParams` (password) are available, ask for the password. Otherwise show "This PDF is password-protected and can't be opened here" with an "Open with another app" button.
- Text search is Phase 5. Use the newer `PdfRenderer` search APIs where the device supports them (check `SdkExtensions` / API level), and hide the search button where it does not. Highlight matches with a translucent orange box and step through them with up/down buttons.

## Word and Excel viewer

Show .docx, .xlsx and .csv in a locked-down `WebView` that runs JavaScript libraries bundled inside the app. Nothing is loaded from the internet; the page gets the file's bytes from Kotlin.

**Bundled libraries** (put them in `app/src/main/assets/viewer/`, pinned versions, with their licence files)

| Library | Purpose | Licence | Where to get it |
|---|---|---|---|
| docx-preview | Renders .docx to HTML pages | Apache-2.0 | npm package `docx-preview` (`dist/docx-preview.min.js`) |
| JSZip | Needed by docx-preview to unzip .docx | MIT | npm package `jszip` (`dist/jszip.min.js`) |
| SheetJS Community Edition | Reads .xlsx and .csv | Apache-2.0 | `https://cdn.sheetjs.com` (the npm registry copy is outdated) |

Add them to the About screen's licence list.

**Loading the page and the file**

- Use `androidx.webkit.WebViewAssetLoader` on `https://appassets.androidplatform.net`:
  - `/assets/` → `AssetsPathHandler` for `viewer/docx.html`, `viewer/sheet.html` and the JS files.
  - `/doc/current` → a custom `PathHandler` that streams the file from `contentResolver.openInputStream(uri)` with the right MIME type. Do not base64 the file through `evaluateJavascript`; it is slow and runs out of memory on big files.
- In `shouldInterceptRequest`, answer only through the asset loader. Return an empty 403 response for every other URL.
- WebView settings: `javaScriptEnabled = true`, `allowFileAccess = false`, `allowContentAccess = false`, `blockNetworkLoads = true`, `domStorageEnabled = false`. Disable text zoom so the page controls its own size.
- The page talks back to Kotlin with `WebViewCompat.addWebMessageListener` limited to the appassets origin. Messages: `loaded` (with page count or sheet names), `error` (with a short reason), `progress`.

**docx.html**

- `fetch('/doc/current')` → `arrayBuffer()` → `docx.renderAsync(buffer, container, null, { inWrapper: true, breakPages: true, ignoreLastRenderedPageBreak: false })`.
- Show each page as white paper with a soft shadow on the theme's `background`, 12 px apart.
- Fit page width to the screen by scaling the wrapper with CSS; allow pinch zoom up to 5× through the viewport meta tag.
- Report the page count back to Kotlin, which shows the same "3 / 12" pill as the PDF viewer (the page sends the visible page on scroll).

**sheet.html**

- `fetch('/doc/current')` → `XLSX.read(buffer, { type: 'array', cellDates: true })`.
- Send the sheet names to Kotlin. Kotlin draws the sheet tabs as a native scrollable row of chips at the bottom; tapping one calls `showSheet(index)` through `evaluateJavascript`.
- Render the active sheet as an HTML table with column letters (A, B, C…) across the top and row numbers down the left, both sticky while scrolling. Use each cell's formatted text (`cell.w`) so numbers, dates and currency show as in Excel. Respect merged cells and stored column widths.
- Show formula results as stored in the file. SheetJS does not recalculate formulas; note this in `NOTES.md`.
- Big sheets: render the first 2,000 rows, then add more as the user scrolls near the end. Keep the DOM light.
- Light "paper" table (white cells, `#E3E7EF` header cells, 1 px `#DCDFE6` grid) on the dark background, so spreadsheet colours look right.
- .csv uses the same page: read it with SheetJS as a single sheet.

**Text viewer** (.txt)

- Native Compose, no WebView. Read up to 10 MB as UTF-8 (fall back to ISO-8859-1), show it in a `LazyColumn` of lines with selectable text and an option to switch to a monospace font.

**Expectations to write in `NOTES.md`**

- Layouts will be close to MS Office but not pixel-perfect. Complex Word layouts, charts, SmartArt and unusual fonts may differ.
- Viewing only. No editing in v1.

## Making a PDF

Added Dec 31, 2026 at the user's request. Pictures only: no Word, Excel or text to PDF, no joining of PDFs, no paper-edge detection, straightening or text recognition. It needs no permission, library or internet.

**New PDF screen**

- From photos opens Android's photo picker at once (up to 50 photos, in the order they are chosen). With the camera opens the phone's camera app. Leaving either with no pages yet goes back to Home.
- A grid of numbered pages. Hold and drag a page to move it; the grid scrolls when a page is dragged past its edge. A panel holds Add photos, Take photo and an ink **Save PDF**. At most 100 pages.
- Save PDF opens Android's save screen with a name like "Photos 2026-12-31.pdf", shows "Making page 3 of 5" with Cancel, then opens the PDF in the viewer. Back with pages asks "Discard this PDF?".
- A photo that can't be read is skipped, and a message says how many were. A failed or cancelled save leaves no file behind and keeps the pages.

**Page editor** (tap a page)

- Rotate, Crop (drag the corners or the whole frame, then Crop or Cancel), Move earlier, Move later, Remove (with Undo) and Done. Move earlier and Move later are greyed at the ends; they also make ordering possible with a screen reader.

**The PDF**

- A4, upright or sideways to match each picture, which is centred and scaled to fit, never stretched. Long side at most 2400 px, JPEG quality 85.
- Pictures are encoded again, so their location and other photo details stay out of the PDF. The user's photos are never changed. Camera pictures stay in Caden's cache and are deleted once the PDF is saved or discarded.

## Data and architecture

Use a simple MVVM setup: Compose screens observe a `StateFlow<UiState>` from a ViewModel, ViewModels call repositories, repositories own Room, DataStore and file access.

**Room entity `RecentFile`**

| Field | Type | Notes |
|---|---|---|
| `uri` | String (primary key) | Original or inbox-copy URI |
| `displayName` | String | From `OpenableColumns` |
| `type` | Enum: PDF, DOCX, XLSX, CSV, TXT | From type detection |
| `sizeBytes` | Long | |
| `lastOpenedAt` | Long (epoch ms) | Sort key for Recents |
| `starred` | Boolean | Starred screen filters on this |
| `lastPage` | Int? | PDF and docx only |
| `pageCount` | Int? | For "Page 34 of 82" |
| `zoom` | Float? | PDF only |
| `isInboxCopy` | Boolean | True if copied into `cacheDir/inbox` |

A second table, `GrantedFolder` (`treeUri`, `displayName`, `addedAt`), stores folders added in the Folders tab.

**DAOs**: `recents(limit)` as a Flow, `byType(type)`, `starred()`, `searchByName(query)`, `upsert`, `updateProgress(uri, page, zoom)`, `setStarred`, `delete`, `clearRecents`.

**DataStore keys**: `defaultPdfMode` (NORMAL / DARK_PAGE), `keepScreenOn` (Boolean), `pdfScrollDirection` (VERTICAL / HORIZONTAL).

**Repositories**

- `FileRepository`: type detection, metadata, opening streams and descriptors, inbox copies, persisting permissions, checking if a URI still works.
- `LibraryRepository`: recents, starred, progress, granted folders, folder listing with `DocumentFile`.
- `PhoneFileRepository`: every supported file on the phone, from `MediaStore`, with All files access.
- `SettingsRepository`: DataStore.
- `PdfDraftRepository`: the pictures of the PDF being made (`cacheDir/pdf-draft/`), and writing it.

**Rules**

- All file and database work on `Dispatchers.IO`. Never block the main thread; turn on `StrictMode` in debug builds to catch it.
- One `Result`-style sealed class for errors (`NotFound`, `PermissionLost`, `Corrupt`, `PasswordProtected`, `Unsupported`, `TooLarge`) mapped to friendly messages in the UI.
- Unit tests for type detection (MIME, extension, magic bytes), inbox cap clean-up and the Room DAOs.

## Added features (Dec 13, 2026)

Added at the user's request after Phase 2, to cover the features a complete file viewer is expected to have. Each one is placed in a phase below. Where a feature needs a choice that changes the stack or the design, that phase starts by asking the user. Do not pick silently.

| Feature | Phase | How |
|---|---|---|
| Search inside Word, Excel, CSV and text | 4 | Same search bar, up/down buttons and orange highlights as PDF search. Word: `WebView.findAllAsync` / `findNext`. Sheets: search the data in JS (not just the rendered rows), then scroll to and highlight the cell. Text: search in Kotlin. |
| Old Excel (.xls) | 6 | SheetJS already reads .xls: route it to `sheet.html`. |
| PowerPoint (.pptx) | 6 | A bundled JS renderer in the same locked-down WebView, one slide per page with the page pill. Fidelity will be lower than Word. Choose a permissively licensed library (MIT, Apache-2.0 or BSD) and ask before adding it. |
| Old Word (.doc) | 6 | There is no good offline renderer. Show the document's text only, with a "Showing text only" note and "Open with another app". |
| Old PowerPoint (.ppt) | 6 | Not feasible offline. "Caden can't open this file yet" with "Open with another app". |
| EPUB | 6 | Bundled epub.js (BSD-2-Clause) with JSZip in the WebView: reflowable text, a chapter list, and progress saved like PDFs. |
| Select and copy PDF text | 7 | The newer `PdfRenderer` text and selection APIs, where the device has them: long-press to select, drag handles, Copy. Hidden where unsupported. |
| Tappable PDF links | 7 | The newer `PdfRenderer` link APIs. "Go to page" links jump inside the document. Web and email links show the address and ask before handing it to another app; Caden itself never goes online. |
| Table of contents | 7 | PDF outline, EPUB chapters and Word headings, in a bottom sheet; tap to jump. `PdfRenderer` has no outline API, so PDFs need a decision (see below). |
| Two pages side by side | 7 | In landscape and on screens at least 600 dp wide, an option to show PDF pages in pairs, with the first page on its own. |
| Screen reader reads PDF text | 7 | Expose each page's text (newer `PdfRenderer` APIs) to TalkBack. Where unsupported, a page stays "Page 3 of 10". |
| Print | 7 | Android `PrintManager`. PDFs through a `PrintDocumentAdapter` that streams the file; Word, Excel and text through `WebView.createPrintDocumentAdapter`. No new permission. Add Print to the viewers' More menu. |
| Light theme | 7 | Settings, Theme: System / Dark / Light. A light token set beside the dark one, same layout and type. Show the palette to the user for approval before building it. |
| Highlights and notes on PDFs | 8 | Select text, then Highlight (orange, blue, green and yellow) or Add note. Saved per file in Room and drawn over the page, so they work on every device; "Save a copy" writes them into a new PDF where that is possible (see below). |
| Fill PDF forms | 8 | The newer `PdfRenderer` form APIs where available, then "Save a copy" through `ACTION_CREATE_DOCUMENT`. Never overwrite the original. |
| Sign PDFs | 8 | Draw a signature once (kept only inside Caden), place and resize it on a page, then "Save a copy". Drawn signatures only, not cryptographic digital signatures. |

**Decision needed before Phase 7** (ask the user): PDF tables of contents and writing PDFs (highlights, forms, signatures) on every Android version need a PDF library, because `PdfRenderer` cannot read outlines and can only write on newer versions. Options: (a) offer these only where the built-in APIs allow; (b) bundle PdfBox-Android (Apache-2.0, adds a few MB to the APK); (c) a small built-in reader for PDF outlines only, plus option (a) for writing.

## Build phases

Build in ten phases (phases 6 to 8 were added on Dec 13, 2026, phase 10 on Dec 31, 2026). Each phase ends with a checkpoint that must pass on a real phone before the next one starts.

1. **Skeleton and look.** Gradle setup, version catalog, Hilt, theme tokens, bundled fonts, app icon, nav graph with Home, Browse, Starred, Search and Settings. Build the Home screen exactly as specified, with an empty Recent section.
   - Checkpoint: the app installs, Home matches the design (tiles, chips, floating nav), and every tab and button navigates somewhere without crashing.
2. **Opening files and basic PDF viewing.** "Open with" and "Share" intent filters, the Open file tile and type-tile pickers, type detection, and the PDF viewer with vertical scrolling, bitmap cache, placeholders and the page pill.
   - Checkpoint: a 200-page PDF opened from WhatsApp through "Open with" scrolls smoothly from first to last page with no blank pages and no crash.
3. **Library.** Room, Recents on Home, Starred, reading progress, the long-press bottom sheet, type lists, source chips, inbox copies and "file no longer available" handling.
   - Checkpoint: open three files, close the app fully, reopen it. All three show in Recent, the PDF reopens on the same page, and starring works.
4. **Word, Excel, CSV and text.** The WebView viewer with the asset loader, docx.html, sheet.html, native sheet tabs, the text viewer, search inside these files, and the error states.
   - Checkpoint: a multi-page .docx with tables and images, a .xlsx with three sheets and merged cells, and a .csv all open offline (turn on airplane mode to test).
5. **PDF extras, Browse, Search and Settings.** Pinch and double-tap zoom, thumbnails sheet, dark page mode, jump to page, horizontal mode, password handling, PDF text search where supported, granted folders in Browse, the Search screen and Settings.
   - Checkpoint: every control in the PDF viewer works; a folder added in Browse lists its files; search finds a file by part of its name.
6. **More formats.** Old Excel (.xls), PowerPoint (.pptx), old Word (.doc, text only), EPUB, and a polite message for old PowerPoint (.ppt).
   - Checkpoint: a .xls, a .pptx, a .doc and an .epub open offline (airplane mode on); a .ppt fails politely with "Open with another app".
7. **Reading extras.** Select and copy PDF text, tappable links, table of contents, two pages side by side, screen reader text, print, and the light theme.
   - Checkpoint: copy a sentence from a PDF, tap a link that jumps to a page, open the table of contents, print a PDF to "Save as PDF", and switch to the light theme.
8. **Mark-up.** Highlights and notes, filling PDF forms, and signing, each saved as a copy.
   - Checkpoint: highlight a line and add a note, close and reopen the file and see both; fill a form and sign a PDF, save copies, and open them in another app.
9. **Polish and release build.** Fix jank and memory issues, check all empty and error states, add unit tests, licences screen, release build with R8.
   - Checkpoint: release APK under 10 MB, cold start under 1 second on the phone, no crashes or StrictMode warnings in a 10-minute session.
10. **Making PDFs.** The "Make a PDF" part of the Open file menu, the New PDF screen, the page editor and Caden's own PDF writer (see "Making a PDF").
    - Checkpoint: on the phone, make a PDF from several photos and a camera picture; move, rotate and crop pages; save it; it opens in Caden and in another app with every page right.

Phases 1 to 9 built the original "Tiles" design. The switch to direction C · Gallery (Dec 2026) is built in three more steps, each with its own checkpoint:

- **UI step 1: theme, tokens and the Home shell.** Light by default (dark since January 2027), the new tokens, window and splash colours per theme, the Home tabs, compact tiles, the preview-card grid (drawn cards), the Open file button and menu, and type lists as grids.
  - Checkpoint: Home opens light with the tabs, tiles and grid; every tab works and Back from a tab returns to Recent; the Open file menu opens each place; type lists show the grid; Settings › Theme › Dark shows the same layout in dark, and the next launch's splash matches (Android 12+); at 200% text the tiles stack.
- **UI step 2: real previews.** PDF first pages and EPUB covers, cached.
  - Checkpoint: Recent shows real first pages, including a 500-page PDF, and scrolling stays smooth; an EPUB shows its cover; locked and damaged files show drawn cards; nothing renders twice after scrolling back.
- **UI step 3: the viewer restyle and the Mark up panel.** The new top bar and controls panel, the docked Mark up panel, Undo and Save copy.
  - Checkpoint: Mark up opens from the controls; Highlight and Note work by selecting text, Sign places a signature, Fill form fills a form, and each change can be undone; Save copy writes everything; tools are hidden on a scanned PDF; the other viewers show the new top bar; all of it works in dark.

At the end of each phase, give me: what was built, how to test it, and any known issues.

## Quality bar and edge cases

Caden is done when it opens every supported file the user throws at it without crashing, and fails politely on the rest.

**Performance targets**

- Cold start to Home: under 1 second.
- First PDF page visible: under 500 ms for a normal PDF.
- Scrolling: no dropped frames you can see on a mid-range phone.
- No `OutOfMemoryError` on a 500-page PDF or a 20 MB .xlsx.

**Edge cases to handle**

| Case | What Caden does |
|---|---|
| Corrupt or half-downloaded file | "This file looks damaged" + Open with another app |
| Unsupported type (.ppt, others) | "Caden can't open this file yet" + Open with another app |
| Password-protected PDF | Password prompt where supported, otherwise a clear message |
| Recent file deleted or permission lost | "No longer available" + Remove from Recents |
| Huge file (over 300 MB) | Opens if possible, not copied to the inbox, user told it won't stay in Recents |
| Rotation, split screen, returning from background | Same file, same page, no reload flash |
| Empty Recents, Starred, folder or search | One-line empty message, never a blank screen |
| Very long file names | One line with ellipsis everywhere |
| System font size at 200% | Layout still works; tiles grow taller rather than cut text |

**Do not**

- Use the `INTERNET` permission for anything but Check for updates, or add analytics, crash reporters that send data, or ads.
- Read raw file paths, or use All files access for anything but listing and reading the user's documents.
- Load anything from a CDN at runtime. All JS and fonts ship inside the APK.
- Change the colours, fonts or layout from the design system without asking.
- Write all phases at once. Stop after each checkpoint.
