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

You are a senior Android engineer. Build **Caden**, a fast, fully offline Android app that opens PDF, Word (.docx) and Excel (.xlsx) files. It is a personal app for one user, not for the Play Store, but build it to production quality.

What Caden must do:

- Open PDF, .docx, .xlsx, .csv and .txt files from the system "Open with" menu, from a file picker, and from common folders (Downloads, WhatsApp, Telegram).
- Show PDFs page by page with smooth scrolling, pinch zoom, page jump, thumbnails and a dark page mode.
- Show Word documents as readable pages and Excel files as scrollable tables with sheet tabs.
- Remember recent files, starred files and the last page read in each PDF.
- Work with no internet at all. Never upload or send a file anywhere.

Out of scope for v1: editing the text of documents, cloud sync, accounts, ads and analytics. (Annotations, forms, signing and more formats were added on Dec 13, 2026: see "Added features".)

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
- No `INTERNET` permission in the manifest. The app must not be able to go online.
- No broad storage permissions (`READ_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`). All file access goes through the Storage Access Framework.

Package layout:

```
com.vabxsen.caden
├── ui/theme          colours, type, shapes
├── ui/components     tiles, chips, file rows, nav bar
├── ui/home           Home screen
├── ui/browse         Category and folder lists
├── ui/starred
├── ui/settings
├── viewer/pdf        PdfRenderer viewer
├── viewer/office     WebView viewer for docx/xlsx/csv
├── viewer/text       Plain text viewer
├── data/db           Room entities, DAOs
├── data/files        URI helpers, file type detection
└── data/settings     DataStore
```

## Design system (direction C: Tiles)

Caden is dark-first, with bold colour-coded tiles for each file type. A light theme is added in Phase 7 (see "Added features"); its palette must be approved before it is built. Put every value below in `ui/theme` as named tokens and never hard-code colours in screens.

**Colours**

| Token | Hex | Used for |
|---|---|---|
| `background` | `#121316` | Screen background |
| `surface` | `#1D1F24` | Chips, buttons, nav bar, cards |
| `border` | `#2A2D33` | Nav bar outline, dividers |
| `borderDashed` | `#3A3D45` | Dashed "Open file" tile |
| `textPrimary` | `#F5F6F8` | Main text, icons |
| `textSecondary` | `#A3A8B4` | Metadata, section labels |
| `pdf` | `#FF7A59` | PDF tile, PDF markers, logo dot |
| `onPdf` | `#17100D` | Text/icons on the PDF tile |
| `word` | `#6C95FF` | Word tile and markers |
| `onWord` | `#0C1222` | Text/icons on the Word tile |
| `excel` | `#47DE9C` | Excel tile and markers |
| `onExcel` | `#08170F` | Text/icons on the Excel tile |
| `other` | `#C9CDD6` | CSV/TXT markers |

The orange `pdf` colour doubles as the app's brand accent (logo dot, active slider, focused states).

**Typography**

- Headings, tile labels and the wordmark use **Space Grotesk** (600–700).
- Everything else uses **Inter** (400–600).
- Wordmark: `caden` in lowercase Space Grotesk 28 sp, bold, letter spacing −0.03 em, followed by an orange `.`
- Tile label 22 sp bold. File name 15 sp semibold. Metadata 13 sp regular in `textSecondary`. Section labels 13 sp semibold, all caps, letter spacing 0.06 em, `textSecondary`.

**Shapes and spacing**

- Screen padding 20 dp left/right, 24 dp top. Vertical gap between sections 20 dp.
- File-type tiles: 120 dp tall, 22 dp corner radius, 16 dp padding, 12 dp gap, 2-column grid. Icon top-left, label bottom-left.
- Source chips: 40 dp tall, 12 dp radius, 14 dp horizontal padding, `surface` background, wrapping row with 8 dp gaps.
- Recent file rows: 60 dp tall, a 10 × 40 dp rounded colour bar in the file's type colour, then name and metadata.
- Bottom nav: a floating pill, 64 dp tall, 32 dp radius, `surface` with a 1 dp `border`, centred 24 dp above the bottom edge. Active item is a 64 × 48 dp light pill (`textPrimary` background, dark icon).
- Icon buttons: 44 × 44 dp minimum, 14 dp radius, `surface` background.
- Every touch target at least 44 dp. Text contrast at least 4.5:1.

**Icons and app icon**

- Outline icons, 2 dp stroke, from Material Symbols (Outlined) or Lucide drawn as vector drawables. No emoji.
- App icon: an adaptive icon of a document with a folded top-right corner and a bold "C" cut into it, white on `#121316`, with the folded corner in orange `#FF7A59`. Also provide a monochrome layer for themed icons.

**Motion**

- Keep it quick: 150–250 ms, standard easing. Tiles scale to 0.97 on press. Screen transitions are a short fade + slide. Respect the system "remove animations" setting.

## Screens and navigation

Caden has three tabs in the floating nav (Home, Browse, Starred), plus Search, Settings and the viewers on top of them. Viewers open full screen and hide the nav.

**1. Home** (start screen)

- Header row: wordmark `caden.` on the left. On the right, a Search icon button and a Settings icon button.
- 2 × 2 tile grid: **PDFs** (orange), **Word** (blue), **Excel** (green), and **Open file** (transparent with a 1.5 dp dashed border, plus icon). Type tiles open that type's list. Open file launches the system picker for all supported types.
- **Sources** section: chips for Downloads, WhatsApp, Telegram and Drive. Each opens the system picker pointed at that place (see "Opening files").
- **Recent** section: the last 8 opened files as rows with the type colour bar, file name, and a line under it ("Page 34 of 82" for PDFs with progress, otherwise relative time like "Yesterday"). Tap opens the file. Long-press opens a bottom sheet: Star/Unstar, Share, Open with another app, Remove from recents.
- Empty state (no recents yet): one short line, "Files you open show up here", under the Recent label.

**2. Type list** (PDFs / Word / Excel)

- Title in Space Grotesk with the type colour as a small dot.
- Lists every known file of that type: recents plus files found in folders the user has granted (Browse). Sort menu: Recent, Name, Size.
- A "Find more" button opens the picker filtered to that type's MIME types.

**3. Browse**

- Lists folders the user has granted with "Add folder" (`ACTION_OPEN_DOCUMENT_TREE`).
- Tapping a folder lists its supported files and subfolders (`DocumentFile`), loaded off the main thread, folders first, then files by name.
- Swipe or long-press a folder to remove it (release the persisted permission).

**4. Starred**

- Same row style as Recent. Empty state: "Star a file to keep it here".

**5. Search**

- A text field focused on open. Searches file names across recents, starred and granted folders as you type (debounce 250 ms). Results grouped by type.

**6. Settings**

- Default PDF page mode: Normal / Dark page.
- Keep screen on while reading: on/off.
- PDF scroll direction: Vertical / Horizontal (page by page).
- Clear recents.
- About: version, open-source licences for the bundled JS libraries and fonts.

**7. Viewers**: PDF, Office (docx/xlsx/csv) and Text, each described in its own section below. All viewers share a top bar: back button, file name (one line, ellipsis), and actions (search where supported, star, more menu with Share, Open with another app, File info).

## Opening files

Every file reaches Caden as a `content://` URI, through "Open with", "Share", the picker or a granted folder. Never assume a real file path.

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
- URIs from other apps (VIEW/SEND) usually give only temporary access. Try to persist; if that fails, copy the file into `cacheDir/inbox/` with a stable name (hash of URI + size) and store the copy's URI in Recents. Cap the inbox at 1 GB and delete the oldest copies first. Skip copying files over 300 MB and tell the user they won't appear in Recents.
- When a recent file can no longer be opened (deleted, permission gone), show "This file is no longer available" and offer to remove it from Recents.

**File type detection** (in this order)

1. `ContentResolver.getType(uri)`.
2. Extension of `OpenableColumns.DISPLAY_NAME`.
3. Magic bytes: `%PDF` = PDF. A ZIP header (`PK`) = look inside: `word/document.xml` = docx, `xl/workbook.xml` = xlsx.

Also read the display name and size from `OpenableColumns` for the top bar and the info sheet.

**Source chips**

Each chip launches `ACTION_OPEN_DOCUMENT` with all supported MIME types and `DocumentsContract.EXTRA_INITIAL_URI` pointed at the folder. The picker treats this as a hint and may ignore it, which is fine.

| Chip | Initial folder (primary storage) |
|---|---|
| Downloads | `Download` |
| WhatsApp | `Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents` |
| Telegram | `Telegram/Telegram Documents`, falling back to `Android/media/org.telegram.messenger/Telegram/Telegram Documents` |
| Drive | No initial folder. Open the picker; the user picks Google Drive from its side menu |

Build the initial URIs with `DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:<path>")`.

Note for Browse: on Android 11+ the system does not let apps take tree access to the Downloads root or the root of internal storage. Show a clear message if the user tries, and suggest picking a subfolder instead.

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
- Tap once on the page to show or hide the top bar and bottom controls (full-screen reading).

**Controls**

- A small pill at the top right shows "34 / 82" while scrolling and fades out after 1.5 s.
- Bottom controls: a page slider (orange `pdf` thumb and track) with the first and last page numbers at either end; buttons for Thumbnails, Dark page, Jump to page and Share.
- **Jump to page**: a dialog with a number field.
- **Thumbnails**: a bottom sheet with a 3-column grid of small page renders (separate low-res cache). The current page has an orange outline. Tap to jump.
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
- Show each page as white paper with a soft shadow on the dark `#121316` background, 12 px apart.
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

A second table, `GrantedFolder` (`treeUri`, `displayName`, `addedAt`), stores folders added in Browse.

**DAOs**: `recents(limit)` as a Flow, `byType(type)`, `starred()`, `searchByName(query)`, `upsert`, `updateProgress(uri, page, zoom)`, `setStarred`, `delete`, `clearRecents`.

**DataStore keys**: `defaultPdfMode` (NORMAL / DARK_PAGE), `keepScreenOn` (Boolean), `pdfScrollDirection` (VERTICAL / HORIZONTAL).

**Repositories**

- `FileRepository`: type detection, metadata, opening streams and descriptors, inbox copies, persisting permissions, checking if a URI still works.
- `LibraryRepository`: recents, starred, progress, granted folders, folder listing with `DocumentFile`.
- `SettingsRepository`: DataStore.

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
| Highlights and notes on PDFs | 8 | Select text, then Highlight (pdf, word, excel and yellow colours) or Add note. Saved per file in Room and drawn over the page, so they work on every device; "Save a copy" writes them into a new PDF where that is possible (see below). |
| Fill PDF forms | 8 | The newer `PdfRenderer` form APIs where available, then "Save a copy" through `ACTION_CREATE_DOCUMENT`. Never overwrite the original. |
| Sign PDFs | 8 | Draw a signature once (kept only inside Caden), place and resize it on a page, then "Save a copy". Drawn signatures only, not cryptographic digital signatures. |

**Decision needed before Phase 7** (ask the user): PDF tables of contents and writing PDFs (highlights, forms, signatures) on every Android version need a PDF library, because `PdfRenderer` cannot read outlines and can only write on newer versions. Options: (a) offer these only where the built-in APIs allow; (b) bundle PdfBox-Android (Apache-2.0, adds a few MB to the APK); (c) a small built-in reader for PDF outlines only, plus option (a) for writing.

## Build phases

Build in nine phases (phases 6 to 8 were added on Dec 13, 2026). Each phase ends with a checkpoint that must pass on a real phone before the next one starts.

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
| Unsupported type (.doc, .xls, .pptx, others) | "Caden can't open this file yet" + Open with another app |
| Password-protected PDF | Password prompt where supported, otherwise a clear message |
| Recent file deleted or permission lost | "No longer available" + Remove from Recents |
| Huge file (over 300 MB) | Opens if possible, not copied to the inbox, user told it won't stay in Recents |
| Rotation, split screen, returning from background | Same file, same page, no reload flash |
| Empty Recents, Starred, folder or search | One-line empty message, never a blank screen |
| Very long file names | One line with ellipsis everywhere |
| System font size at 200% | Layout still works; tiles grow taller rather than cut text |

**Do not**

- Add the `INTERNET` permission, analytics, crash reporters that send data, or ads.
- Use `MANAGE_EXTERNAL_STORAGE` or read raw file paths.
- Load anything from a CDN at runtime. All JS and fonts ship inside the APK.
- Change the colours, fonts or layout from the design system without asking.
- Write all phases at once. Stop after each checkpoint.
