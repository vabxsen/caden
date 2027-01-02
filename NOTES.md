# Caden notes

Decisions, deviations from `CADEN_SPEC.md` and known limitations. Keep this short and current.

## Status
- **Phase 1 (Skeleton and look): built** and committed.
- **Phase 2 (Opening files and basic PDF viewing): built** and committed. Its checkpoint (a 200-page PDF from
  WhatsApp, on the phone) still needs the user's test.
- **Phase 3 (Library): built** and committed. Unit tests (19 type detection, 12 inbox rules) and the Room
  DAO tests (`connectedDebugAndroidTest`: 10, needs a phone or emulator) pass.
- **Phase 4 (Word, Excel, CSV and text): built** and committed. `assembleDebug`, `assembleRelease`, `lint`
  and the unit tests (54, adding text decoding, text search and page messages) pass. Lint: 0 errors; the only
  warnings are the intentional Kotlin pin below. Checked on the emulator in airplane mode.
- **Default viewer in Settings (added at the user's request, Dec 14, 2026): built.** Not in the spec's Settings
  list; see "Default viewer" below. 60 unit tests pass.
- **Phase 5 (PDF extras, Browse, Search and Settings): built** and committed. `assembleDebug`,
  `assembleRelease`, `lint` and 75 unit tests pass. Checked on the Android 17 emulator: every PDF control,
  horizontal mode, the password prompt, a granted folder listing its files, Search and Settings.
- **Spec change (Dec 13, 2026)**: at the user's request the spec gained 10 features (see "Added features" in
  `CADEN_SPEC.md`) and three phases: 6 More formats, 7 Reading extras, 8 Mark-up. Polish and release is now
  Phase 9. Phase 7 starts with a decision for the user (PDF library or built-in APIs only).
- **Phase 6 (More formats): built** and committed. `assembleDebug`, `assembleRelease`, `lint` and 100
  unit tests pass (new: the CFB reader, .doc text, and detection of the new types). Checked on the Android 17
  emulator in airplane mode: .pptx, .xls (97 to 2003 and Excel 95), .doc (Word 97+, Word 95, a fast-saved
  Russian Word 95 file) and EPUB 2 and 3 books open; .ppt, a DRM book and password-protected .doc and .xls
  fail politely. Room is at v3 (`app/schemas/.../3.json`).
- **Phase 7 (Reading extras): built**, not committed yet. `assembleDebug`, `lint` and 124 unit tests pass (new: the
  PDF object reader, outlines and links, two-page spreads, text joining and the text print page). Lint: 0 errors;
  the only warnings are the dependency versions (the Kotlin pin below, and core-ktx 1.20.0, left for the user to
  decide). Checked on the Android 17 emulator: copying PDF text, a link jumping to its page, the PDF and EPUB
  contents, printing a PDF, a Word file, a sheet and a text file to "Save as PDF", and switching between the
  dark, light and System themes, including while a document is open.
- **Phase 8 (Mark-up): built**, not committed yet. `assembleDebug`, `lint` (0 errors; warnings are the dependency
  versions only) and the unit tests pass (new: mark boxes, signature scaling, note layout and wrapping, Helvetica
  widths, ink shapes and smoothing). Checked on the Android 17 emulator: highlight and note kept after reopening;
  every form field type; drawing, placing, moving and removing a signature; Save a copy opened in Google Drive's
  PDF viewer with the form entries, highlights, notes and signature; the leave prompt; dark page; deleting the
  saved signature in Settings. Room is at v4 (`app/schemas/.../4.json`).
- **Phase 9 (Polish and release): built**, not committed yet. `assembleDebug`, `assembleRelease`, `lint` (0 errors;
  warnings are the dependency versions only) and 142 unit tests pass. Checked on the Android 17 emulator:
  - Release APK 3.6 MB (R8 and resource shrinking). Every format, Highlights and notes, Sign and Save a copy work
    in the release build.
  - Cold start of the release build to Home: 0.52 to 0.95 s over 20 launches, mostly 0.6 to 0.7 s.
  - A scripted 10-minute session on the debug build (every format, the damaged, locked, empty and unsupported
    files, rotation, leaving and coming back, every tab, Search): no crashes, no ANRs, and no StrictMode reports
    once StrictMode's own garbage collections were allowed (below).
  - Memory (PSS of Caden's own process) stayed between 170 and 270 MB with no growth over four rounds; a
    500-page PDF scrolled to the end, jumped to page 497 and shown as thumbnails stayed near 250 MB.
  - The checkpoint itself (release APK, cold start and the 10-minute session) is still to run on a real phone.
- All nine phases are built. Release builds are signed with the user's own key (Dec 18, 2026; see Phase 9
  decisions): `assembleRelease` gives `app-release.apk` and `bundleRelease` `app-release.aab` for Play.
- **Version 1.0.1** (versionCode 2, Dec 20, 2026): the new UI. The code went to 2 so it installs over 1.0.0.
- **Check for updates** in Settings › About (Dec 20, 2026): opened the latest GitHub release in the browser. Since 1.0.4
  it downloads and installs it (see "Check for updates" below).
- **Version 1.0.2** (versionCode 3, Dec 25, 2026): the speed work, every phone file in the lists, and nine bug fixes (the
  next two entries and "Bug fixes" below).
- **Version 1.0.3** (versionCode 4, Dec 26, 2026): the new app icon, a cat peeking over a page (see "App icon" below).
- **Version 1.0.4** (versionCode 5, Dec 26, 2026): Caden downloads and installs its own updates (see "Check for updates"
  below).
- **Version 1.0.5** (versionCode 6, Dec 26, 2026): update checks no longer depend on GitHub's API limit, and "Make Caden the
  default" covers PDF, Word and Excel only.
- **Phase 10 (Making PDFs from photos and the camera, Dec 31, 2026): built**, first released in 1.0.6.
  See "Making a PDF" below. Its checkpoint on a real phone is still to run.
- **Version 1.0.6** (versionCode 7, Dec 31, 2026): PDFs from photos and the camera.
- **Version 1.0.7** (versionCode 8, Jan 2, 2027): the black and orange look (see "Black and orange" below) and the owl app
  icon (see "App icon").
- **Speed work (Dec 20 to 25, 2026)**, first released in 1.0.2:
  - Word, Excel, CSV, PowerPoint and EPUB files open faster: WebView starts early, the file is read while the
    scripts load, and only the sheet on show is read.
  - Caden's own startup profile was added.
  - `testDebugUnitTest` (168 tests, new: the WebView guess), `assembleDebug` and `lint` pass. See "Speed" below.
- **Every phone file in the lists (Dec 25, 2026)**, first released in 1.0.2: with Android's All files access, PDFs, Word, Excel
  and Search show every file on the phone without "Find more" (see "All files on the phone" below).
  `testDebugUnitTest` (173 tests), `assembleDebug` and `lint` (the 4 known version warnings) pass. Checked on the
  Android 17 emulator only.
- **New UI, direction C · Gallery (Dec 19, 2026)**, chosen by the user from three directions on a design canvas, in
  three steps (see "UI direction C · Gallery" below). **Step 1 (theme, tokens and the Home shell): built**, not
  committed. `assembleDebug`, `lint` (0 errors; warnings are the dependency versions only) and 145 unit tests pass
  (new: the Theme default). Checked on the Android 17 emulator: the three tabs and back to Recent, the Open file
  menu, a type list, Dark and Light with a cold start after each (the splash matches), 200% text, landscape (five
  columns, scroll position kept).
  **Step 2 (real previews): built**, not committed. `assembleDebug`, `lint` and 160 unit tests pass (new: the zip
  reader, the EPUB cover finder, preview keys and sizes). Checked on the emulator: real first pages for the PDFs
  (the 500-page one included), covers for an EPUB 3 book (a 1600 × 2400 JPEG) and an EPUB 2 book (`<meta>` cover
  at an escaped path outside the package folder), drawn cards for `locked.pdf` (in a granted folder) and for books
  with no cover, dark theme, and no preview made twice (the cache kept 6 files over relaunches and re-scrolling).
  **Step 3 (viewer restyle and Mark up panel): built**, not committed. `testDebugUnitTest`, `assembleDebug` and
  `lint` pass (165 unit tests; new: Undo). Checked on the emulator with `form-test.pdf`: the new top bar and
  controls panel, Mark up from the controls, Highlight and Add note from a selection in the chosen colour, Sign,
  Fill form, Undo of each (and of deleting an existing highlight), Save copy (a new "form-test (filled).pdf"),
  Back and Done closing the panel; a PDF with no text (`drawing-only.pdf`, made for this) shows only Sign; the
  EPUB, Word and CSV top bars and the EPUB panel; dark theme; 200% text (the tiles wrap to two rows). Test files
  added on the emulator: `Download/p10/drawing-only.pdf`, and the saved copy `Download/p4/form-test (filled).pdf`.

## Toolchain (checked 2026-12-13)
- Gradle 9.9.4 (wrapper checksum pinned), AGP 9.5.3, KSP 2.3.15, Hilt 2.61, Compose BOM 2026.12.00,
  Navigation 2.10.2, Lifecycle 2.11.1, Activity 1.13.0, core-ktx 1.19.1.
- **compileSdk 37.2, targetSdk 37, minSdk 26.** Compose 1.13 needs compileSdk ≥ 37.1, so compileSdk
  uses the minor-API DSL (`release(37) { minorApiLevel = 2 }`).
- **Kotlin 2.4.21, not 2.5.0 (deviation).** Hilt 2.61 (latest) ships a shaded Kotlin metadata reader
  that only understands metadata up to 2.4, and fails on 2.5.0 classes. It can't be upgraded on its own.
  Bump Kotlin (and the compose/serialization plugins) to 2.5.x once a Hilt release supports it.
  Lint flags this as `NewerVersionAvailable`; that warning is expected.
- AGP 9 has Kotlin built in, so the `org.jetbrains.kotlin.android` plugin is not applied.
- Build from PowerShell: `$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'; .\gradlew.bat assembleDebug lint`
- **KSP's incremental cache sometimes goes stale** (Dec 2026): `kspDebugKotlin` fails with "Number of loaded files
  in snapshots differs" after edits, though the code is fine. Delete `app/build/kspCaches` and build again.

## Design decisions
- **Home header** has Search *and* Settings buttons (spec), although the mockup shows only Search.
- The source chips, the floating nav pill and the dashed Open file tile were replaced in Dec 2026; see
  "UI direction C · Gallery".
- **Type list title** uses an orange "." after the title, the same small dot as the wordmark.
- **Word tile icon** is Lucide `text-align-justify` (3 lines); the mockup's glyph has 4 lines.
- **Icons** are Lucide (ISC) as vector drawables, 2 dp stroke. Licence in `assets/licenses/`.
- **Fonts** are the Google Fonts variable TTFs of Space Grotesk and Inter (OFL 1.1) in `res/font`; weights
  are instances of the `wght` axis. Licences in `assets/licenses/`, listed on the licences screen.
- **App icon**: adaptive icon. Since Jan 2, 2027 it is a standing owl, cream on orange-red, from a picture the user
  supplied ("just use this for the app"). Before that it was a cat peeking over a page (Dec 25, 2026), and first a page
  with a "C" cut out of it.
  - The picture (1254 x 1254 px) was redrawn by hand as one vector shape and compared with it pixel by pixel: no edge is
    more than 2 px off. The shape keeps the picture's own grid, scaled onto the 72 dp that launchers show and centred;
    it fits the 66 dp safe circle.
  - The eyes, the beak and the gap beside the wing are holes, so the same drawable is the foreground and the themed
    (monochrome) layer.
  - Its colours, `icon_owl` and `ic_launcher_background`, are in `res/values/colors.xml`. The update sheet shows the icon
    too, on the `appIcon` token, which must stay the same value as `ic_launcher_background`.
  - Where the picture came from, and whether it is close to another logo, has not been checked.
  - Checked on the Android 17 emulator: app list, home screen, themed icon, the splash in both themes and the update sheet.
- **Motion**: 150–250 ms with the Material standard easing curve. Compose scales animations by the
  system animator duration, so "Remove animations" makes them instant.
- **Backups**: `allowBackup=false`, plus data-extraction rules that exclude everything. Recents will hold
  per-device file grants that are useless on another device.
- **INTERNET** is only for Check for updates (see below). Until Dec 26, 2026 the manifest removed it.
  The other merged permissions are the two for storage (see "All files on the phone") and androidx.core's internal
  `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`.
- **Phase 1 stubs** (Browse, Starred, Search, Settings, type lists) have no ViewModels yet; each gets its
  ViewModel and `UiState` in the phase that gives it data. Since Phase 3, Home, Starred and the type
  lists have theirs; Browse, Search and Settings get them in Phase 5.

## Phase 2 decisions
- **Viewer entry point**: a separate `ViewerActivity` (the spec's first option) handles "Open with" (VIEW),
  "Share" (SEND) and files picked inside Caden. It has an empty `taskAffinity` and `autoRemoveFromRecents`,
  so a file opened from another app gets its own task, Back returns to that app, and the task leaves
  Recents once the file is closed.
- **Intent filters** are the spec's, plus the octet-stream VIEW filter (content:// only).
- **Type detection** (`data/files/TypeDetector`), in the spec's order, each step falling through when it has no
  supported answer:
  1. MIME from `ContentResolver.getType`, then the MIME the sending app put on the intent;
  2. extension;
  3. magic bytes (`%PDF-` in the first 1 KB; a ZIP holding `word/document.xml` or `xl/workbook.xml`,
     checking at most 64 entries).

  Additions to the spec:
  - `text/plain` with a `.csv` name counts as CSV;
  - `application/x-pdf`, `application/csv` and `text/x-csv` are accepted;
  - an unsupported MIME (for example the `vnd.ms-excel` that Windows gives .csv files) falls through to the
    extension.
- **`file://` URIs** are accepted by the filter (spec) but not read, since that would mean reading a raw path
  ("Do not"). Caden shows "Caden doesn't have permission to open this file" with no "Open with" button,
  because Android forbids passing `file://` URIs to other apps.
- **Providers that hand out pipes**: `PdfRenderer` needs a seekable descriptor. A non-seekable one is copied to
  `cacheDir/viewer/`; the copy is deleted when the viewer closes, and leftovers older than a day are swept.
  This is separate from the inbox (Phase 3).
- **PDF rendering** (`viewer/pdf`):
  - `PdfDocumentRenderer` runs every `PdfRenderer` call on one `limitedParallelism(1)` dispatcher and
    reads all page sizes on open.
  - `PdfPageLoader` keeps an `LruCache` of about 1/8 of the max heap. It renders the visible pages
    (nearest the middle first), then 2 ahead and 1 behind, and cancels with `collectLatest` when the
    visible range changes.
  - Prefetch is skipped when one page's bitmap would be over 1/3 of the cache, as with big landscape pages.
  - Bitmaps get `prepareToDraw()` so their texture uploads start early.
  - Bitmaps are not `recycle()`d by hand: Compose may still be drawing one, and pixel memory is native and
    freed by GC on Android 8+.
- **Page layout**: pages fill the full width between system insets, with no side margins, 12 dp apart on
  `background`. Each bitmap is rendered at exactly the page's on-screen pixel width (zoom arrives in Phase 5).
- **Reading position** is saved in `SavedStateHandle` as "first page on screen + fraction of that page", not
  as a pixel offset. Rotation, split-screen resizes and process death therefore land on the same spot. The
  page under the middle of the screen is saved too, and goes to Room (Phase 3).
- **Full-screen reading**: tapping a page hides the top bar and the system bars (swipe from the edge brings the
  system bars back for a moment). The PDF bottom controls (slider, thumbnails and so on) are Phase 5.
- **Top bar** (all viewers): back, file name (one line, ellipsis), and a More menu with Share, Open with
  another app and File info (a bottom sheet with name, type, size and pages). Star arrived in Phase 3;
  search arrives in Phase 5. Share and "Open with another app" use the system chooser with Caden left out.
- **Messages**: a spinner appears only if opening takes over 400 ms. Errors are one line with an icon, plus
  "Open with another app" for damaged, password-protected and unsupported files. Word, Excel, CSV and text
  files show "Word, Excel, CSV and text files open in Phase 4" with "Open with another app".
- **Error wording**: NotFound uses the spec's "This file is no longer available". PermissionLost (access
  revoked, or a `file://` path) says "Caden doesn't have permission to open this file", which is more
  accurate on first open. Files opened from Recents, Starred or a type list say "no longer available" (below).

## Phase 3 decisions
- **Room** (`caden.db`, table `recent_files`). The schema is exported to `app/schemas` and checked in, so later
  versions migrate instead of wiping Recents. Beyond the spec's columns:
  - `sourceUri`: the URI an inbox copy was made from, so opening that URI again finds the entry;
  - `inRecents`: a starred file removed from Recents stays in Starred;
  - `sizeBytes` is nullable, because some providers don't report a size.

  The `GrantedFolder` table and the `searchByName` / `clearRecents` queries come with Browse, Search and
  Settings in Phase 5.
- **Keeping access** (`LibraryRepository.recordOpen`), once a file has opened:
  1. Caden tries `takePersistableUriPermission`, which works for picker results.
  2. Otherwise it copies the file to `cacheDir/inbox/<hash of URI + size>/<original name>`. The copy runs in
     the background while the file is already on screen, so it doesn't slow the first page.
- **Serving inbox copies**: they are served through a non-exported FileProvider (`${applicationId}.files`,
  inbox folder only). The viewer, Share and "Open with another app" treat a copy like any other
  `content://` file, and the original name shows in the title.
- **Same file, new URI**: some apps hand out a new URI every time. Caden looks for the URI, then the URI a
  copy came from, then the same name + size + type. It updates that entry rather than adding a duplicate,
  keeping its star and page. A copy whose source changed size is replaced.
- **Inbox cap (1 GB)**: oldest copies go first, but unstarred before starred (the spec only says oldest
  first). An evicted copy's entry leaves Recents. Copies with no entry (left by a crash) are deleted.
- **Over 300 MB**: the file opens but isn't copied or added to Recents. A snackbar says "This file is over
  300 MB, so it won't stay in Recents". When the size is unknown, copying stops at 300 MB.
- **Removing**:
  - "Remove from recents" releases the persisted access or deletes the copy, and deletes the entry.
  - A starred file only leaves Recent and stays in Starred. Unstarring it later forgets it.
- **Reading progress**: the page under the middle of the screen. It is saved 500 ms after it stops changing
  and again when the viewer stops (Home, another app, Back). The save runs in an app-wide scope, so it
  finishes even after the viewer closes. Reopening puts that page at the top.
- **Recent rows**: "Page 34 of 82" once a PDF has been read past page 1, otherwise when it was opened
  ("Just now", "5 minutes ago", "Yesterday"). Home shows the last 8.
- **Viewer**: a Star button (orange when starred) sits beside More once the file is in the library.
- **"No longer available"**: a file opened from Recents, Starred or a type list that can't be read (deleted
  or access lost) shows "This file is no longer available" with "Remove from Recents". That forgets it
  (star too) and closes the viewer.
- **Type lists** show every known file of that type (Recents and Starred; Browse folders join in Phase 5), with
  the size on each row. A Sort button (Recent / Name / Size) appears once there are 2+ files; the choice
  lasts while the screen is open.
- **Long-press sheet** on any library row: Star/Unstar, Share, Open with another app, and Remove from recents
  (left out for a starred file that is already out of Recents).
- **Source chips** (now the places in the Open file menu) pass `EXTRA_INITIAL_URI`. Caden can't check which Telegram folder exists without storage
  access, so it uses `Android/media/org.telegram.messenger/...` on Android 11+ and `Telegram/...` before.
- **Background failures** (a failed save, say) are logged to logcat only, never sent anywhere.

## Phase 4 decisions
- **Bundled JavaScript** (in `assets/viewer/`, licences in `assets/licenses/`). npm integrity was checked
  for the first two; SheetJS CE is not on npm, so it came from its own CDN once, at build time.
  | Library | Version | Licence | sha256 of the shipped file |
  |---|---|---|---|
  | docx-preview (`docx-preview.min.js`) | 0.4.1 | Apache-2.0 | `c4a133c6…f530c2` |
  | JSZip (`jszip.min.js`) | 3.10.2 | MIT (bundles pako 1.0.11, MIT) | `7f839b2d…2dc1` |
  | SheetJS CE (`xlsx.full.min.js`) | 0.20.3 | Apache-2.0 | `cc015130…6f41` |
  None of them uses `eval`, so the pages run under a strict Content Security Policy (`default-src 'none'`,
  scripts only from the app). Inline styles are allowed because docx-preview writes them.
- **The WebView** (`viewer/office/OfficeWebView.kt`) loads pages from
  `https://appassets.androidplatform.net/assets/viewer/` through `WebViewAssetLoader`; the open file is served
  at `/doc/current` by streaming it from the Storage Access Framework. Every other request gets an empty 403,
  links never navigate (`shouldOverrideUrlLoading` is always true), and network loads, file access, content
  access, DOM storage, the cache, Safe Browsing and WebView metrics are all off. The page talks back with
  `addWebMessageListener` limited to that origin. Debug builds turn on `chrome://inspect` and console logging.
- **Page settings** (theme colours, insets, where to resume, the sheet tab) travel as JSON in the URL
  fragment, so nothing is injected into the page before it loads.
- **Rotation doesn't reload**: `ViewerActivity` now handles configuration changes itself
  (`android:configChanges`), so the WebView keeps its laid-out document. Compose re-lays out the screen; the
  PDF list re-measures because its state is keyed on the page width.
- **Word**: docx-preview draws white pages; CSS `zoom` scales them to the screen width (pinch zoom goes up to
  5x). The page under the middle of the screen drives the page pill, and the exact top spot is saved like a
  PDF's. Taps show and hide the bar, as in the PDF viewer. Embedded HTML chunks and comments are not drawn.
  The viewport has `minimum-scale=1`: without it the WebView widened the layout to fit the unscaled pages
  before they were fitted, so the fit used the wrong width.
- **Sheets** sit between the top bar and the sheet tabs (tabs only with 2+ visible sheets; hidden sheets,
  rows and columns are left out, like Excel). Rows are drawn in chunks of about 5,000 cells (20,000 until
  the Dec 2026 speed work); at most 6 chunks are in the page, and chunks far above are swapped for a spacer of
  the same height. Column letters and row numbers stay put while scrolling. Fill colours and column widths are read for files up to 15 MB; bigger
  files skip styles to save memory. Text runs on over up to 8 empty cells to its right, as in Excel. Each tab
  remembers its scroll spot while the file is open.
- **CSV** is decoded in the page: UTF-8 (strict), UTF-16 with a byte-order mark, else Windows-1252 (Excel's
  usual export). It is read with `raw`, so values stay exactly as written (leading zeros, dates). A CSV that
  starts like another format SheetJS sniffs for ("<", "ID", "TABLE") is given a `sep=` line first.
- **Password-protected Word and Excel files** are found before parsing (an encrypted Office file is a CFB
  container with an `EncryptedPackage` stream) and show "This file is password-protected". Old binary
  `.doc`/`.xls` files show "unsupported" with "Open with another app".
- **Text files** open in Compose, not the WebView: the first 10 MB, UTF-8 (strict), UTF-16 with a BOM, else
  ISO-8859-1. A character cut in half at the 10 MB mark is dropped. Lines over 4,000 characters are shown as
  several rows so no row is huge. A "monospace font" menu item lasts while the file is open (saved settings
  arrive in Phase 5).
- **Search** uses one bar for every type: close, the query, "3 of 12", up and down. Typing waits 250 ms.
  Word uses the WebView's find-in-page (its own highlight colours); sheets search every cell's shown text
  in every visible sheet, switch tabs to a match and highlight it; text files search in Kotlin. Search
  stops at 10,000 matches ("10000+").
- **Errors**: a renderer killed in the background reloads the page once; a renderer killed while laying the
  file out shows "too large"; a renderer crash shows "Caden couldn't show this file". No WebView at all
  shows how to fix it. "Too large" now offers "Open with another app" too.
- **Theme additions**: paper colours for the sheet grid (`paper`, `paperHeader`, `paperGrid`, `onPaper`), search
  highlight colours derived from the accent, `documentText`/`documentMono` type for text files, and the new
  sizes in `Dimens.kt`.

## Default viewer (Settings)
- **Android has no API for an app to make itself the default** for a file type (RoleManager covers browser,
  phone, SMS, home and assistant only, and "Default apps" in system settings has no document entry). The only
  way is Android's own "Open with" box, where the user picks an app and "Always". So Settings shows, per type
  (PDF, Word, Excel), which app opens it now ("Caden", "Asks every time" or the other app's name),
  and "Make Caden the default" brings up that box for each type still asking, one after another.
- **Only PDF, Word (.docx) and Excel (.xlsx) since Dec 26, 2026**, at the user's request: with CSV and text too, Android could
  show up to ten boxes (each type once or twice, see "stuck" below). Now it is three to six. CSV, text and the other types
  still open in Caden from "Open with".
- **Bringing up the box needs a real file**, so Caden writes a tiny sample of the type to
  `cacheDir/default-viewer/` (a one-page PDF drawn with `PdfDocument`, or a minimal .docx/.xlsx zip,
  saying it is a setup sample) and opens it through the existing FileProvider (new `default-viewer` path).
  When Caden is picked, `ViewerActivity` sees the sample URI and closes at once, so nothing shows and nothing
  reaches Recents. If the user picks another app, it shows the short note.
- **Which type is asked about**: the MIME type this phone's `MimeTypeMap` gives the extension, as long as Caden
  supports it. "Always" is remembered per MIME type, so files another app labels `application/octet-stream` may still
  ask, as may old .doc and .xls files.
- **Seeing other apps** needs a `<queries>` entry for VIEW of each of Caden's MIME types (Android 11 package
  visibility). It is not a permission and does not list all installed apps.
- **Another app already the default**: only that app's "App info", "Open by default", "Clear default
  preferences" can undo it. The row opens a sheet that says so and links there; when the user comes back with
  it cleared, the box comes up straight away.
- **"Open with" stuck on another app** (seen on the Android 17 emulator): once the box remembers an app picked
  "Just once" (say Drive), it opens as "Open with Drive" with "Always" for Drive only; Caden from the list below
  opens just once, and Android kept offering Drive first (its remembered picks pile up and the oldest wins).
  Caden spots this (it was picked, but nothing changed), shows the box once more, and if it is still stuck
  explains the way out: give that app "Always" once, then clear it in its settings, which also clears what
  Android remembered. Clearing is not offered in App info until the app has an "Always" choice.

## Phase 5 decisions
- **Settings are in DataStore** (`data/settings/SettingsRepository.kt`): default PDF page mode (Normal or Dark
  page), PDF scroll direction (Vertical or Horizontal) and keep screen on (off by default; it applies to every
  viewer, not only PDFs). The page mode is only a default: the moon button changes it for the open file, and
  that choice survives rotation but isn't saved per file.
- **Zoom (vertical)**: pinch from 1x to 5x around the fingers, double-tap toggles 1x and 2.5x at the tap. The
  page list is laid out at its zoomed width and scaled from the top-left, so the gaps between pages scale too,
  but the space kept clear for the top bar and the controls stays the same on screen. Pages re-render sharp
  200 ms after zooming stops. Bitmaps are capped at 4096 px on the long side, so pages at 5x on a large
  screen are slightly soft. **The zoom is saved per file** in Room (the existing `zoom` column) with the page;
  the sideways pan is kept across rotation but not saved.
- **Horizontal mode** is a pager, one page at a time, each page fitted inside the safe area with the bars over
  it. Zoom there is per page (pinch, double-tap); while zoomed, a swipe pans instead of turning the page.
  While the Mark up or signature panel is up, the page is fitted between the bar and the panel instead (see "Bug
  fixes").
  Turning the page resets the zoom to 1x.
- **Controls bar** (PDFs only, at the bottom, hidden with the top bar on a tap): an orange page slider that
  moves through the document while dragging, Thumbnails (a bottom sheet, 3 columns, the current page outlined
  in orange), Dark page, Go to page (a number dialog, "1 to N", Go only for a valid page) and Share.
- **Dark page** recolours each page with a colour matrix: white becomes the theme's `surface` and black becomes
  `textPrimary`, so text reads like the rest of the app and page edges still show against the darker gaps
  (`background`). Thumbnails in the sheet use `background` as paper since the sheet itself is `surface`.
  Photos are recoloured too (see limitations).
- **PDF text search** uses `PdfRenderer` (Android 15+) or `PdfRendererPreV` (Android 11 to 14 with SDK
  extension 13+). Other phones have no search API, so the search button is hidden for PDFs there, as the spec
  says. Pages are searched one by one in the background and matches appear as they are found; the first match
  shown is the first one at or after the current page. Matches get the translucent orange box, the current
  one stronger. Search stops at 1,000 matches.
- **Password-protected PDFs** show a password prompt on the same two backends. A wrong password says so and
  keeps the prompt. **Passwords are never stored**, not in Room, not in saved state: after rotation or process
  death the user types it again. Where the backends aren't available the old "password protected" message stays.
- **Folders (Browse)** use `ACTION_OPEN_DOCUMENT_TREE` with a persisted read grant; only folders are kept, in a
  new `granted_folders` table (Room v2, auto-migration from v1). Listing uses `DocumentsContract` child queries
  directly rather than `DocumentFile`, which makes one query per file for name, type and size and is far
  slower on big folders. A folder screen shows subfolders, then supported files; tapping a file opens it like any
  other and it joins Recents.
- **Android 11+ blocks some folders** in the picker (the storage root, Download itself, Android/data). If the
  user backs out of the picker, Browse says to pick a folder inside them instead.
- **Removing a folder** (swipe or long-press) asks first, in a dialog rather than an Undo snackbar, because it
  releases the grant and also forgets Recents and Starred entries opened from that folder; Undo couldn't
  restore the grant without the picker.
- **Folder index**: for Search and the type lists, Caden walks the granted folders in the background (up to 8
  levels deep, 5,000 files, 2,000 folder queries) and keeps the list in memory only. It refreshes when Browse, a
  type list or Search opens, unless it ran in the last 10 seconds. Type lists show folder files next to opened
  ones; files not opened yet show their folder name, can't be starred, and sort by modified date under "Recent".
- **Search** matches part of the file name in Recents, Starred, the inbox and the granted folders, as you type
  (250 ms pause), grouped by type in the Home tile order. A file found both in the library and in a folder shows
  once: the same address, or the same name and size (a file first opened through the picker or "Open with" has
  a different address from the same file in a folder).
- **Licences screen** (Settings, About) was built now, since Settings needed it; the spec lists it again
  in Phase 9.

## Phase 6 decisions
- **New types**: Word 97 to 2003 (.doc), Excel 97 to 2003 (.xls), PowerPoint (.pptx) and EPUB. Old Word and Excel
  files belong to the Word and Excel families: same tiles, type lists, Search groups and colours. PowerPoint and
  EPUB get no Home tile (Home keeps its four) but have their own Search groups and two new colours, used only for
  row bars and type dots (the user's choice, Dec 15, 2026; gone since Jan 2027): `powerpoint` #F5B547 (text on it #1A1306) and
  `epub` #B68CFF (text on it #150E24).
- **Detection**: within a family the file name picks the generation when the name and the MIME type disagree
  (a `.doc` sent as the .docx type is a .doc). Word files are then checked against their first bytes: a ZIP is a
  .docx and a CFB container a .doc, so misnamed files still open. A .docx saved with a password is a CFB file
  holding an `EncryptedPackage`, so it gets the password message. Sniffing (octet-stream, no extension) reads
  CFB stream names (`WordDocument` .doc; `Workbook` or `Book` .xls) and ZIP entries (`ppt/presentation.xml`
  .pptx; `META-INF/container.xml` or an epub `mimetype` EPUB).
- **Old PowerPoint (.ppt)** isn't shown: "Caden can't open this file yet" with "Open with another app". Caden
  registers for it in "Open with" (VIEW only, not Share) so the user gets that answer rather than nothing.
- **.doc text** comes from Caden's own reader, pure Kotlin with no library (`data/files/Cfb.kt` for the container,
  `DocText.kt` for the text). Word 97 to 2003 files are read through their piece table; Word 6 and 95 files from
  one run or, when fast-saved, their piece table, in the Windows code page of the file's language. Field codes
  are dropped and their results kept; table cells become tabs and rows lines. Text stops at 5 million
  characters. The file is memory-mapped (up to 256 MB), not read into memory. It shows in the text viewer
  under "Showing text only" with "Open with another app", and Search works as for text files.
- **.xls** goes to the SheetJS page like .xlsx. Files named .xls that are really HTML or tab-separated text (a
  common export) are handed to SheetJS too instead of being called damaged.
- **PowerPoint** uses pptx-renderer 1.4.0 (Apache-2.0), **rebuilt** with esbuild (`tools/viewer-libs/README.md`
  has the exact steps): without `mtx-decompressor` (MPL-2.0), and sharing Caden's JSZip. Bundled with it:
  Apache ECharts 6.1.0 (Apache-2.0), ZRender 6.1.0 (BSD-3-Clause), tslib 2.3.0 (0BSD). Slides are a vertical
  list like Word pages, with the page pill, the gap and the shadow; only slides near the screen are kept
  rendered, and pictures load as they come near for files over 8 MB. The library's recommended zip limits
  apply (past them: "too large"). Links to outside media are blocked. Search uses the library's own search.
- **EPUB** uses epub.js 0.3.93 (BSD-2-Clause), **rebuilt** the same way: sharing Caden's JSZip, without
  `@xmldom/xmldom` and `localforage`, which a browser doesn't need. Bundled helpers (MIT, ISC) are listed on
  the licences screen.
  | File | Size | sha256 |
  |---|---|---|
  | `pptx-renderer.min.js` | 1,351,839 bytes | `05aa038a…c8dc8bbc` |
  | `epub.min.js` | 162,995 bytes | `43a3c164…c33899d148` |
- **Reading a book**: pages turn sideways, one at a time; a swipe or a tap in the outer quarter of either side
  turns the page, a tap in the middle shows or hides the bars, and turning a page hides them. The bars lie over
  the page, so the text never moves when they come and go. The bottom bar shows the current chapter and how
  far through the book, then Chapters (a sheet with the book's own contents, nested entries indented, the
  current one orange), Dark page and Share. The look follows Settings > Default PDF page mode: Normal is the
  book's own styles on white paper, Dark page is light text on Caden's background with every text colour
  forced. The moon button switches it for the open book.
- **Book safety**: the book's scripts never run (epub.js `allowScriptedContent: false`, chapters in sandboxed
  frames without `allow-scripts`, and the page's Content Security Policy). The book's pictures, styles and
  fonts are served as `blob:` URLs; nothing loads from outside. Books with DRM (`rights.xml`, or encryption
  other than font obfuscation) get "Caden can't open this file yet".
- **Book progress** is saved as an EPUB CFI in a new `position` column (Room v3, auto-migration from v2), with
  `lastPage` holding the percentage (0 to 100, `pageCount` 100), so Recents shows "N% read". The percentage
  weighs each chapter file by its size, so it moves at roughly reading speed.
- **The book frame is fixed to the screen** (`#book { position: fixed }`): found on the emulator, the page
  around it has no height of its own, so an absolute frame came out 0 px tall and the book was blank.
- **Settings > Default viewer** lists PDF, Word and Excel only (see "Default viewer").
- **Spec**: the edge-case table said .doc, .xls and .pptx were unsupported; Phase 6 supersedes that, so the row
  now reads ".ppt and others".

## Phase 7 decisions
- **Outline and links come from Caden's own PDF reader** (the user's choice, Dec 15, 2026), pure Kotlin in
  `data/files/pdf/`: Android's `PdfRenderer` has no outline API, and its link API needs Android 15 (or extension
  S 13) and misses links to named destinations, which Chrome and Word write. It reads only what it needs (the
  catalog, page tree, outline, a page's annotations, named destinations) straight from the memory-mapped file:
  cross-reference tables and streams, object streams, incremental updates, a scan when the table is broken, and
  the standard security handler (RC4, AES-128, AES-256; most "locked" PDFs open with an empty user password).
  Every loop and size has a cap, so a hostile file can't run away with time or memory. PDFs over 512 MB get no
  outline or link reading (mapping is about address space). Android's own link API still adds what the reader
  doesn't cover: web addresses written in the text, and links the reader couldn't parse.
- **Links**: a link to a page goes there, at the spot the link names when Caden's reader found it; links found
  only by Android's API go to the top of the page. Web addresses ask before opening in another app.
- **Contents** is one bottom sheet for a PDF's outline, an EPUB's chapters and a Word file's headings, nested
  entries indented (up to 4 levels deep on screen). The entry being read is orange: for a PDF, the last entry
  that starts above the top quarter of the screen. Word headings are paragraphs in a built-in heading style or a
  style with an outline level, as Word's navigation pane finds them; headings typed as bold text aren't found.
- **Selecting PDF text**: a long press picks a word and two handles move either end, within one page (Android's
  PDF APIs select per page). Copy is the only action. Needs the newer PDF APIs (Android 15, or 11 to 14 with
  extension S 13), like search.
- **Two pages**: in the PDF's More menu when the window is landscape or at least 600 dp wide and the PDF has more
  than one page; remembered in settings. Pages pair like a book: the first (the cover) alone, then 2 and 3, 4
  and 5. In a narrow window the PDF shows one page whatever the setting.
- **Screen readers** read each PDF page as "Page N of M" followed by its text, where the PDF has a text layer and
  the newer PDF APIs are there (as for search); otherwise just "Page N of M".
- **Printing** uses Android's print service; Print sits in the viewers' More menu.
  - PDFs are streamed to the print service as they are; the service rewrites the file on "Save as PDF", so the
    saved copy isn't byte for byte the original. A password-protected PDF prints only where Android can write
    it out unlocked (`write(…, true)`: Android 15, or extension S 13); elsewhere Print isn't offered. The PDF's own
    "no printing" flag isn't enforced (Android's APIs don't expose it).
  - Word prints its pages one per sheet. WebView prints on the paper chosen in the print screen whatever the
    page size, so each page is shrunk to fit the paper when it is larger (an A4 page on Letter) and printed at
    its real size otherwise. A page up to 15% longer than its size (docx-preview's page breaks don't always fall
    where Word's do) is shrunk onto one sheet too; a longer one runs on over several sheets.
  - Sheets print the open tab only, as a full copy built for printing (the screen keeps only the rows near
    you), with the column letters repeated on each sheet of paper. A tab wider than the paper is shrunk to fit,
    down to 40%; wider than that, the right-hand columns are cut. Tabs over 200,000 cells aren't printed ("too
    large to print").
  - Text prints from an off-screen WebView with JavaScript off, no file or network access and a page that can
    load nothing (CSP `default-src 'none'`). Long lines wrap. Files over 1,000,000 characters aren't printed.
  - While the print screen is open, a Word or sheet page's WebView background is the paper colour: WebView
    fills the paper's margins with its own background, which would print the theme's grey or near-black.
  - The suggested file name is the document's name without its extension ("report.pdf", not "report.docx.pdf").
  - EPUB and PowerPoint have no Print.
- **Light theme** (palette approved Dec 15, 2026): Settings > Appearance > Theme: System / Dark / Light, Dark by
  default (Light was the default from Dec 2026 to Jan 2, 2027). A light token set (`CadenLightPalette`)
  beside the dark one; same layout and type.
  - Each screen holds its first frame until the theme setting has been read (at most 1 s), so no frame shows the
    wrong theme. The window and splash follow the setting (see "UI direction C · Gallery").
  - The system bars follow the theme (dark icons on the light theme).
  - Dark page (PDF and EPUB) always uses the dark palette, in either theme.
  - A theme change while a Word, sheet or book page is open recolours it without reloading. WebView doesn't
    repaint a page's root background when only its colour changes, so the page is put on a layer of its own for
    two frames to force it.
  - Android's own widgets (the text selection toolbar, the print screen) follow the system, not Caden's setting.
- **The Android 15 PDF backend** checks for extension S 13 as well as the API level. Android 15 always has it, so
  the check changes nothing on a phone; it tells lint what the text, link and selection helpers need.

## Phase 8 decisions
- **Writing mark-up into copies uses Android's own PDF APIs** (the user's choice, Dec 17, 2026), no PDF library.
  Highlight colours: PDF orange, Word blue, Excel green, and yellow `#FFD43B` (the user's choice), drawn at about
  40% over the page on screen.
- **Highlights and notes** are kept in Room (`pdf_marks`, AutoMigration 3 to 4), keyed by the file's library
  address (its Recents entry), or by the opened address when the file couldn't be recorded. They stay when the file
  is removed from Recents, and are lost if the entry is replaced because the file went stale. Making one needs text
  selection (Android 15, or 11 to 14 with extension S 13). A note on its own is a yellow highlight with a note.
  Tap a highlight for its sheet (colour, edit note, copy, delete); More > Highlights and notes lists them all.
  The note mark sits in the page's right margin, level with the highlight's last line, so it covers no text.
- **Rendering annotations**: pages now render with Android's annotation flags on, so a PDF's own highlights and
  notes show.
- **Forms** use `PdfRenderer`'s form APIs (Android 15, or 11 to 14 with extension S 13). Caden washes fillable
  fields in a pale blue (not on dark page). Text fields open a dialog, tick boxes and radio buttons toggle on tap,
  drop-downs and lists open a sheet. Form entries live in memory until a copy is saved.
- **Signatures** are drawn once on a pad and kept as normalised strokes in `noBackupFilesDir/signature.json`
  (never backed up); Settings > Library > Delete saved signature removes it. More > Sign places it on the page in
  view; drag to move, drag the corner to resize (aspect kept), Place. Tapping a placed signature moves or removes
  it. Placed signatures live in memory until a copy is saved. Drawn signatures only, not digital signatures.
- **Save a copy** goes through `ACTION_CREATE_DOCUMENT` ("name (filled)", "(signed)" or "(marked up)"); the original
  is never written. The mark-up is added to the open document, written, then taken off again. A failed copy is
  deleted. A copy of a locked PDF keeps its password. Back with unsaved form entries or signatures asks to save a
  copy first; highlights and notes are kept either way. The "Saved a copy" snackbar's Open opens the copy.
- **Highlights** become highlight annotations (full colour, Multiply blend, as other apps draw them).
- **Notes become one text box (FreeText) per line.** Android writes a text box's text on one line and picks its
  size to fill the box (from a fixed set: 9, 10, 12...), and it drops line breaks, so a long note in one box came out
  at 4 pt. Caden wraps the note itself (Helvetica widths) and writes each line in a box just wide enough for it at
  10 pt; the boxes overlap by their 1 pt border. In other apps a long note is a stack of tinted strips, each its own
  annotation. Android draws a black 1 pt border that can't be changed.
- **Signatures become a filled path** (round dots and bars, all wound the same way) in the page content, coloured
  near black. Android rounds path points to whole points, so the ink is slightly coarse when zoomed. A matrix
  (`PdfPageObject.transform`, 100x points scaled back) was tried: Android writes the six values in the wrong order
  and the ink collapsed to a line, so it isn't used. The strokes are smoothed (the same curves as on screen)
  before they are written.
- **Which Android can write what**: form-only copies need Android 15, or 11 to 14 with extension S 13. Copies with
  highlights, notes or signatures need Android 16 QPR2 (API 36.1), or 11 to 14 with extension S 18:
  `PdfRenderer.Page` has the annotation calls only from 36.1 (the API database lists no extension for it), so
  Android 15 and 16 can't, whatever their extensions. Elsewhere Save a copy is hidden when there is mark-up.
- **The snackbar's action** uses the background colour, so it reads on the snackbar in both themes.

## Phase 9 decisions
- **StrictMode allows explicit garbage collection** (Android 14 and later, debug builds only). The VM policy's
  activity-leak check calls `System.gc()` itself each time an activity closes, and the thread policy then
  reported it as Caden's: 42 reports in the 10-minute session, all from StrictMode. Caden never asks for one.
  Every other check stays on.
- **Release signing** (set up Dec 18, 2026, at the user's request): `app/build.gradle.kts` reads the keystore's
  path, alias and passwords from `keystore.properties` at the repo root (git-ignored, like `*.jks`; the template is
  `keystore.properties.example`), or from `CADEN_KEYSTORE`, `CADEN_KEY_ALIAS`, `CADEN_KEYSTORE_PASSWORD` and
  `CADEN_KEY_PASSWORD` for any value the file leaves out. Without either, the release build is unsigned, as before.
  - The key is `E:\My Apps\keys\caden-release.jks`, outside the repo: PKCS12, RSA 4096, alias `caden`, subject
    `CN=Caden` (no personal details), valid 10,000 days (until May 5, 2054). Certificate SHA-256:
    `bf17dd375892c1fc76281a41d8f623c9923c9a45b9c9c2f9f46a153a21f5a70c`.
  - Its password was generated at random by a script and passed to keytool through an environment variable; it was
    never shown in the session and lives only in `keystore.properties`. The keystore file and that password must
    be backed up together, off this PC: without them the app can't be updated (unless Play App Signing holds the
    app key, in which case this is only the upload key and Google can reset it).
  - The APK carries an APK Signature Scheme v2 signature (enough for Android 7 and later; minSdk is 26); the bundle
    is JAR-signed, as Play expects.
  - An install signed with the debug key (debug builds, the emulator) can't be updated by a release build: Android
    refuses a different signer, so it has to be uninstalled first, which deletes its data.
- **Status bar backdrop** (the user's choice, Dec 18, 2026): Home, Settings and Licences scrolled their content
  behind the status bar icons, which the bar's transparency left showing. Their status bar padding now sits outside
  the scroll, so content is clipped at the bar's edge and the bar shows the screen's own `background` colour, as
  the list screens (Browse, Starred, type lists, folders, Search) already did. Nothing changes until the screen
  scrolls. At 200% font the system clock is taller than the bar and hangs a few pixels below it.
- **The empty-folder line** now reads "No files here that Caden can open" (it still listed only the Phase 4
  types after PowerPoint and EPUB joined).
- **Reading the saved signature** is a pure function (`Signature.decodeOrNull`), unit-tested: a damaged or
  impossible file is ignored, and a newer file with extra fields still reads.
- **Skipped frames** in the session were all moments when the whole emulator stalled (Android's own processes
  skipped the same frames at the same time), during rotation.
- **epub.js logs a console warning** ("unload is not allowed") in the WebView; it changes nothing.
- **`p4/locked.docx`** on the test emulator is a bare container header, not a real locked file, so "This file
  looks damaged" is right for it. Real locked .docx files are covered by unit tests; real locked .doc and .xls
  files were checked on the emulator in Phase 6.

## UI direction C · Gallery (Dec 2026)
The user picked direction C from three on the "Caden UI directions" design canvas, and chose: light by default,
the places in the Open file menu, real PDF pages and EPUB covers as previews (drawn cards for the rest), and the
viewer restyle with a docked Mark up panel. `CADEN_SPEC.md`'s design and screens sections were rewritten to match.

**Step 1: theme, tokens and the Home shell**
- **Light by default, until Jan 2, 2027**, with colour-coded tiles and badges; see "Black and orange" for today's colours.
- **The splash icon sits on its own circle** (orange-red since Jan 2, 2027). The theme asks for it
  (`windowSplashScreenIconBackgroundColor`): left to itself Android dropped it, and a cream owl on the light splash
  can't be seen.
- **The splash follows the setting.** On Android 12+ Caden tells Android the chosen theme with
  `UiModeManager.setApplicationNightMode` whenever the setting is shown (Light = no, Dark = yes, System = auto), so the
  next cold start's splash and window match. `MainActivity` declares `configChanges="uiMode"` (the viewer already did),
  so changing the theme doesn't recreate the screen. Before the setting is read the screen follows the window's night
  mode, which on Android 12+ is the last chosen theme.
- **Home** is one screen with Recent / Starred / Folders tabs (`Role.Tab`, selected state for screen readers), not
  three routes. The tab is kept across rotation; each tab keeps its scroll position; Back on Starred or Folders
  goes to Recent. `BrowseRoute`, `StarredRoute` and the floating nav are gone; folders and type lists still open
  as their own screens with Back.
- **Recent tab**: three compact tiles (PDFs, Word, Excel, label left and icon right), "Opened lately", then a
  grid of preview cards. The tiles stack as full-width rows when the widest label doesn't fit a third of the
  width (measured, so it adapts to the text size and the screen, not a fixed font scale).
- **Preview cards** (Recent, Starred and type lists): an adaptive grid, at least 160 dp per column (two on a
  phone, five in landscape). Each card has a drawn preview (page lines in the type colour, a sheet grid, or a
  book cover in the EPUB colour), the type badge, a progress bar along the foot when the page or percentage is
  known, then the name and the detail line. Long-press opens the same actions sheet as before. The drawing starts
  below the badge, so large text never covers it. Real pages and covers come in Step 2.
- **Search results and folder contents keep the rows**; Folders is a list with Add folder at the end.
- **Open file** is a button in the bottom-right corner of Home (28 dp up, or 8 dp above a taller navigation
  bar); its menu has Any file, Downloads, WhatsApp, Telegram and Drive. Snackbars on Home sit above it.
- **Removed**: `FloatingNavBar`, `SourceChip`, the dashed `OpenFileTile`, the nav tokens, `ic_home` and the
  strings only they used.

**Step 2: real previews** (`data/thumbs`)
- **PDF**: page 1 only, through the viewer's `PdfBackends` (not `PdfDocumentRenderer`, which reads every page's
  size first: 500 pages for one picture). No password is tried, so a locked PDF keeps its drawn card.
- **EPUB**: `META-INF/container.xml`, then the package file, then the cover: the `cover-image` item (EPUB 3), the
  item `<meta name="cover">` names (EPUB 2), or an image whose id or file name says "cover". Read with a small
  zip reader of Caden's own (`ZipArchive`, central directory on the mapped file), so only the three entries are
  inflated, not everything stored before them. The package file is scanned for a few tags and attributes rather
  than parsed as XML: the same code runs in unit tests, and nothing a book refers to is ever fetched. Covers are
  decoded small (`inSampleSize`, at most 4 MP), never at full size.
- **Size**: 480 px wide, the top of the page or cover, at most square; a card crops that to its own shape from the
  top. About a phone card's width in pixels (the plan said about 320, which looked soft on a 420 dpi screen).
- **Caching**: memory, an LRU of 16 MB (the plan said about 8, but one preview is about 0.9 MB, so 8 MB held fewer
  than Recent shows); disk, `cacheDir/thumbs/<key>.webp`, 20 MB trimmed to 16 MB by when each was last shown.
  The key is a hash (SHA-256, as for inbox copies) of the file's address and size, so no address appears in a file
  name and a replaced file of a new size gets a new preview. Files with no preview are remembered for the session
  only, so a file that comes back (Drive online again) is tried again next time.
- **At most two previews are made at once**, off the main thread. A card scrolled away before its turn cancels its
  request; one already being made is finished and kept.
- **Previews in memory show at once; others fade in** over the drawn card (`STANDARD_MS`). With a real cover
  the EPUB badge takes the normal colours. On a cold start, previews read from disk appeared about 0.4 s after
  Home's first frame on the emulator (debug build).
- **Privacy**: a file that leaves the library (Remove from recents when not starred, Clear recents) loses its
  preview too. Previews of folder files stay until trimmed; the cache is app-private and not backed up.
- Scrolling Recent with previews on the emulator (debug build): 5.6% janky frames, median 17 ms, like other
  emulator measurements limited by its virtual GPU.

**Step 3: the viewer restyle and the Mark up panel**
- **Top bar** (every viewer): back on `surface`, the type badge (the same `FileTypeBadge` as the preview cards),
  then the name. While the Mark up panel is open, Search, Star and More step aside, and an ink **Save copy**
  shows when there is something to save (the same save flow as the More menu).
- **Controls are a panel** on `surface` with 28 dp top corners: PDF has the slider, then Pages, Mark up, Dark page,
  Go to page and Share; EPUB has the chapter and progress line, then Chapters, Dark page and Share. The buttons
  are labelled tiles; Dark page is now an on/off tile (ink when on), so the "Dark page off" string went. Tiles
  wrap onto more rows when they don't fit at least 56 dp each (large text). The Thumbnails sheet is now "Pages".
  The mockup's drag handle was left out: the panel doesn't drag.
- **The panel measures itself.** Pages and the snackbar are padded by the panel's real height (it changes with
  text size, wrapping and which panel shows), not a fixed estimate; `PdfControlsHeight` is only the first guess.
  The panel takes every touch, so a tap on it never reaches the page under it.
- **Highlight and Note go through the selection bar, not at once (deviation from the plan).** The plan said a
  selection would be highlighted the moment it ended. A long press selects one word and the handles come after,
  so "the moment it ended" would highlight that one word before the reader could stretch it. With the Highlight
  tool the bar shows Copy and one **Highlight** button with a dot in the panel's colour; with Note, Copy and
  **Add note**. Fill form (and Sign) keep the usual bar. Outside the panel the bar is as before.
- **Sign is an action, not a mode**: it starts placing the signature (or drawing one) on the page on show; the
  placement bar is now a panel too (Cancel or Remove, then an ink Place), and the Mark up panel comes back after.
- **Fill form** shows a stronger field wash (`formFieldStrong`, the Word blue at 32%) and a hint; fields stay
  tappable in every mode, as before. The first tool is Highlight, or Fill form on a PDF without text.
- **Hidden tools**: Sign where Caden can't write marks, Fill form without a form, and Highlight and Note on a PDF
  with no text. Android reports search support per device, not whether a file has text, so when the panel first
  opens Caden reads the text of the page on show and the first 20 pages (about 0.1 s on the drawing-only test
  file); with none, Highlight and Note go and a line says why. They show for that moment while it looks.
- **Colour**: the four existing highlight colours, chosen in the panel; a new note takes it too.
- **While marking up**, a tap on the page doesn't hide the bars, and Back closes the panel (after any open sheet
  or dialog, before leaving the file).
- **Undo** (one button, for this session): adding or deleting a highlight or note, changing a colour or a note,
  and placing, moving or removing a signature, newest first, up to 100 steps. A deleted mark comes back with its
  old id (Room never reuses ids). Form entries aren't undoable: you change them by editing the field. The
  history is kept through rotation and lost when the file closes.
- New tokens: the viewer panel (`PanelRadius` 28, `PanelElevation` 8, padding 16, gap 12, tiles at least 56 × 64 dp
  with 8 dp gaps, 22 dp icons, 30 dp swatches, 48 dp buttons), `InkButtonPadding`, `ViewerBadgeGap`, the
  `toolLabel` style (Inter 12 sp semibold) and `formFieldStrong`. `ControlsVerticalPadding` stays for the sheets.

## Black and orange (Jan 2027)
The user asked for a two-tone look, chose black and orange with white text and the orange full stop, and picked version
B ("B, orange icons") from three pictures: black tiles with orange icons. Layout, type and sizes are unchanged.

- **Dark by default.** A Theme setting nobody chose (or an unknown stored value) is Dark; anyone who picked Light or
  System keeps it. So people who never opened the setting go from light to black with this update. Light has the same
  orange on its old background.
- **Two oranges**, because one can't do both jobs: `ink` `#DB3700` behind white text (4.6:1; white on the bright one is
  only 3.1:1), and `accent` `#FF5A1F` for icons and small text on black (6.3:1; `ink` there is only 4.3:1). In Light the
  accent is `#CC2F00`, for small text on the grey background.
- **File types have no colours now.** `pdf`, `word`, `excel`, `powerpoint`, `epub` and `other` are gone. Rows (folders,
  search) showed the type only by a coloured bar, so they have the type's icon instead. The dots beside the file types
  in Settings are gone, as in the picture.
- **The Open file menu has icons**, as in the picture. Header and tool icons stay white.
- **New tokens**: `raised` (buttons on a panel) and `menu`. In Light they equal `background` and `surface`.
- **Things that belong to the document kept their colours**: highlights (orange, blue, green, yellow, now tokens of their
  own, so old marks and saved copies look the same), the blue wash on form fields, paper, grids and signature ink.
  Dark page follows the new dark set, so its paper is a neutral near-black.
- **Window and splash**: `res/values` is black, and `res/values-notnight-v31` light. On Android 12+ Android knows the
  app's theme; before that the splash is always black.
- **Checked** on the Android 17 emulator (196 unit tests, lint and both builds pass): the main screens and viewers in Dark;
  Home, Settings, PDF and sheets in Light; 200% text; a first start with no theme chosen. Not checked: Android 8 to 11,
  a phone, filling and signing forms, folder rows, the Contents sheet, the licences screen.
- **The signed 1.0.7** was installed over the published 1.0.6 on the same emulator: Recents and access to files stayed, and
  Caden, with no theme chosen, went from light to black. PDF, Word, Excel and PowerPoint files opened in it.
- **Found, not changed**: the current search match in a PDF is a 75% orange box drawn over the word, so the word is hard
  to read (about 2.2:1, much as before this change).

## Check for updates (Dec 2026)
- **Caden updates itself since 1.0.4** (Dec 26, 2026). Before, the row only opened the releases page in the
  browser, because the spec forbade internet access. The user asked for the download inside Caden and lifted that rule
  for updates only.
- **Going online** happens only in `data/update/UpdateRepository`, only after a tap on the row, and only to
  `github.com`, `api.github.com` and `*.githubusercontent.com` over HTTPS (every redirect is checked). Android can't limit
  the permission to those addresses, so this is a rule in the code. The User-Agent is just "Caden".
- **The viewers stay offline** without the missing permission's help: `blockNetworkLoads`, every request that isn't one of
  Caden's own pages is refused, and the pages have a strict Content-Security-Policy.
- **Checked before installing:** the SHA-256 GitHub gives for the file, the package name, a higher versionCode and the same
  signing key (Android 9+; on 8 Android checks the key itself).
- **The version comes from where `github.com/.../releases/latest` redirects**, not from GitHub's API: the API allows 60 requests
  an hour per internet address, shared by many phones on a mobile network. Both can name the previous release for a minute
  or so after a new one (seen with 1.0.4 and 1.0.5). The API is only asked for the SHA-256. Without its answer the signing key is the check (the APK's
  signature covers the whole file), and the APK must be named `caden-<version>.apk`.
- **Android's own installer** (`ACTION_INSTALL_PACKAGE`) asks, shows its progress and offers Open. A `PackageInstaller` session
  would leave nothing on screen once Android closes Caden to replace it.
- The first time, Android needs "Allow from this source" for Caden (`REQUEST_INSTALL_PACKAGES`).
- Closing the sheet stops the download. A finished one is kept in `cacheDir/updates` until that version is installed.
- **Each version has to be published as a GitHub release** with its signed APK attached and a tag like `v1.0.3`. Every
  release needs a higher `versionCode`.
- **1.0.3 and older still open the browser**, so the first version with this has to be installed by hand.
- Tested on the Android 17 emulator with a throwaway 1.0.2 signed with the release key, updating to the real 1.0.3. The version
  lookup without the API was tested the same way against 1.0.4, up to the installer (released in 1.0.5).

## Speed (Dec 2026)
- **Measured on a release-like build.** A `benchmark` build type (`initWith(release)`: R8, not debuggable) is signed
  with the debug key, so it installs over the debug build and keeps its data. It is never published.
  - `src/benchmark/AndroidManifest.xml` makes it `profileable` from the shell, for Perfetto and simpleperf.
  - Build it with `assembleBenchmark`.
- **"Fully drawn" is reported** with `ReportDrawnWhen` (androidx.activity, already in the app):
  - Home: when its recent files are loaded.
  - The viewer: when the first PDF page is drawn, the web page has laid the file out, or the text is shown.
  - `adb logcat` shows "Fully drawn ... +N ms" after "Displayed" (the first frame).
- **Method:** cold starts with `am start -W` after `force-stop`. After each install, the app was compiled once with
  `cmd package compile -f -m speed-profile` (the state a phone reaches about a day after install).
  - The old build was 1.0.1 plus the timing hooks only. The builds ran in the order old, new, new, old, three
    opens per file each time, on the Android 17 emulator.
  - Fully drawn, in ms (the mean of each build's two medians):

    | Opened | 1.0.1 | Now | Change |
    |---|---|---|---|
    | Home | 2,529 | 2,225 | −12% |
    | PDF, 200 pages | 3,480 | 3,702 | +6% (noise: the PDF path only gained the profile) |
    | `form-test.pdf` | 3,656 | 3,288 | −10% |
    | Word | 4,109 | 3,846 | −6% |
    | Excel, 4 sheets | 4,439 | 3,670 | −17% |
    | CSV | 4,212 | 3,780 | −10% |
    | PowerPoint | 4,807 | 4,217 | −12% |
    | EPUB | 4,718 | 4,174 | −12% |
    | Text | 2,403 | 2,434 | none |

  - The table was made before the last two spreadsheet changes (reading the other sheets when idle, and smaller
    chunks). Excel and CSV were timed again with the final build on Dec 25, alternating with 1.0.1:
    - Excel: 2,044 against 1,596 ms (−22%).
    - CSV: about even. The median of 12 opens each was 2,219 against 2,103 ms, within the noise.
  - **The emulator's speed drifted a lot**, so only runs that alternate builds compare fairly. The table above came
    from a slow spell: the same build's Home start had gone from about 0.4 s to over 2 s.
  - Earlier, on a fast spell (not alternated, so only a rough guide), 1.0.1 against the new build was:
    - Home: 494 against 397 ms.
    - Excel: 1,585 against 993 ms.
    - Word: 1,194 against 908 ms.
    - CSV: 1,293 against 965 ms.
    - PowerPoint: 1,463 against 1,097 ms.
    - EPUB: 1,255 against 1,071 ms.

- **WebView starts with the viewer.**
  - *Before:* WebView was only made once the file's details were read and the screen composed, 300 to 460 ms in.
    It then took about 150 ms on the main thread to load its code, and another 150 to 390 ms to start its page
    process, before any script ran.
  - *Now:* when the file will most likely need WebView, `ViewerActivity` makes a throwaway WebView in `onCreate`
    that loads `about:blank` (no script, network or file access). "Most likely" means the kind Caden gave a
    library file (an intent extra from Home) or, failing that, the sending app's MIME type.
  - The viewer's own WebView then takes about 10 ms to make. The early one is destroyed once the file is drawn,
    or at once if the file turns out not to need WebView.
  - *Costs:* those files' first frame (the top bar, before the content) comes later, because WebView's code loads
    on the main thread first: 15 to 60 ms later on a fast spell of the emulator, about 0.3 s on a busy one. The
    content itself still comes sooner. A wrong guess (say, a PDF sent with a Word type) costs that
    once. Files picked with "Any file" carry no type, so they don't get the early start.
- **The file is read while the page's scripts load.**
  - `common.js` starts `fetch('/doc/current')` as soon as it runs, before the 1 to 1.4 MB SheetJS or pptx
    renderer is parsed. `C.fetchDocument()` returns that same promise.
  - A failure is still reported where the page asks for the bytes.
- **Spreadsheets read only the sheet on show.**
  - SheetJS first reads the list of sheets (`sheets: []`), then only the sheet being opened. Other sheets are read
    the first time they are shown, printed or searched.
  - `sales-2026.xlsx`, with a 47-row sheet in front of a 4,000-row one, went from 270 ms of SheetJS work to
    about 40 ms (timed on the PC with the same file).
  - Old .xls, .ods and web pages come back whole from SheetJS, as before.
  - Once the first sheet is on screen, the others are read and laid out one at a time when the page is idle
    (`requestIdleCallback`, at most 0.5 s apart). Switching to them then needs no reading, as
    before. Scrolling isn't held up meanwhile: the page has no touch handlers and a passive scroll listener, so
    WebView scrolls without waiting for the script. A tab tapped before its turn reads its sheet right then.
  - A later sheet that can't be read now shows as empty, instead of failing the whole file.
- **Sheets are drawn in chunks of 5,000 cells, down from 20,000.**
  - Showing a sheet builds two chunks first. For a 30-column sheet that was 1,332 rows (40,000 cells), and
    WebView took 4.9 s to lay out and paint them on the slow emulator. Now it builds 332 rows (10,000 cells)
    in 1.2 s. With release-like builds, from tap to sheet took 3.2 to 5.9 s in 1.0.1 and 1.4 to 1.9 s now.
  - Very fast scrolling can show a blank page for a moment on the emulator. 1.0.1 does it as often (5 of 11
    screenshots against 4 of 12).
  - Scrolling still adds chunks to keep about two screens ready, now in smaller, cheaper steps. At most six
    chunks are in the page, now 30,000 cells instead of 120,000.
  - Sheets of 5 columns or fewer are unchanged: they hit the 1,000-row cap per chunk either way.
- **Caden's own startup profile.**
  - `app/src/main/baseline-prof.txt` lists all of Caden's classes and methods, with two wildcard rules. AGP expands
    it, keeps it through R8, and merges it with the libraries' own profiles into `assets/dexopt/baseline.prof`
    (+0.4 KB).
  - It was written by hand, not recorded with the Macrobenchmark plugin, which would add a test module and
    dependencies.
  - ProfileInstaller (already in the app through Compose) puts it in place on the first launch. The phone compiles
    it during idle maintenance, so a sideloaded APK gets the speed from about the next day. Until then, ART runs
    the code as before.
  - On the emulator, Home's cold start went from 563 to 548 ms with it. Scrolling there is limited by the
    emulator's GPU, so its effect on the first scroll couldn't be measured.
- **Looked at and left:**
  - *Measuring PDF pages:* opening a PDF measures every page (`openPage` on each) so the list knows every page's
    height. That costs about 0.2 ms a page on the emulator: 35 ms for 200 pages, 100 ms for 500. Measuring lazily
    would save that on very long PDFs, but pages would move as their sizes arrive.
  - *What remains of a web-format open:* Android starting the process (about 0.5 s on the emulator, the same for
    every file) and the libraries drawing the file (0.1 to 0.2 s).
  - *Other SheetJS options:* reading without styles or without dates saved under 10% each, and would change what
    is shown.

## All files on the phone (Dec 2026)
- **The user asked for every file by default, without "Find more".** The spec banned broad storage permissions, so
  they were asked, and chose All files access (over adding folders by hand) for the type lists and Search (over a
  new All tab on Home). `CADEN_SPEC.md` and `CLAUDE.md` were changed to match.
- **Why that permission:** since Android 13, `READ_EXTERNAL_STORAGE` does nothing and the media permissions leave out
  documents. The folder picker refuses Download and the top of the storage. Only `MANAGE_EXTERNAL_STORAGE` covers
  every document.
  - Android can't grant it by default: the user turns it on once, on a system screen.
  - That screen says the app may also change and delete files. Caden never does: it only writes
    (or cleans up) the new files the user saves from it.
  - Android 8 to 10 have no such switch, so `READ_EXTERNAL_STORAGE` (up to API 29) is asked for in a box.
    `requestLegacyExternalStorage` makes it cover documents on Android 10.
- **Google Play** only accepts this permission after a declaration in the Play Console, which it can reject. It
  lists document management apps among the permitted uses. GitHub releases aren't affected.
- **How it works** (`PhoneFileRepository`): one query of Android's file index (`MediaStore.Files`), by type and by
  file ending. No folder is walked and no file is opened. Hidden folders and other apps' private ones are left out.
  - *Live:* while a list or Search is on screen it watches the index and reads it again after a change, at most
    about once a second.
  - *Files Android hasn't scanned:* a file written straight to storage is marked "pending" and hidden until
    Android's next full scan. Those are included; they show no size until then. Unfinished downloads are also
    pending, but have an expiry date (`DATE_EXPIRES`), so they stay out.
  - *Same file twice:* a file already in Recents or Starred, or in a granted folder, shows once (same address, or
    same name and size, as before).
  - *No copies:* a phone file is reopened by its index address, so it needs no inbox copy
    (`FileRepository.hasPersistedAccess`).
- **"Find more" is hidden once access is on.** Cloud files are still under Open file on Home.
- **Checked on the emulator:** 18 PDFs, 9 Word and 8 Excel files listed, the same as in the index; 2,000 extra PDFs;
  a file added and deleted with the list open; Share from a file never opened; access turned off again.

## Bug fixes (Dec 2026)
An audit of the app found nine bugs. All were reproduced on the emulator, fixed, and checked there again.
- **Mark up in a short window** (under 480 dp tall: a phone on its side) is a compact panel: tools, colours, Undo and
  Done in one row, or two when they don't fit (large text). The title, page number and hint are left out there; a
  tool without colours, or a PDF without text, shows its line in place of the colours. The full panel left almost
  no page to mark. New tokens: `ShortWindowHeight`, `PanelCompactPadding`, `PanelCompactTileWidth`,
  `PanelCompactDoneWidth`.
- **Mark up in Horizontal mode**: the panel hid the foot of the page, and no drag could reach it. While that panel or
  the signature one is up, `PdfPager` fits pages between the bar and the panel. A page already zoomed keeps its size
  and spot on screen (`PageZoomState.onRoomChanged`). In plain reading the bars still lie over the page.
- **Status bar icons after a theme switch**: `enableEdgeToEdge` (activity 1.13) keeps the first style it is given and
  applies that one again on every configuration change, and a theme switch causes one. `CadenScreenTheme` now sets
  the bars again after each change.
- **PDF zoom** was saved, then cleared on leaving the file. `saveProgress` no longer has a default for the zoom.
- **Next and Previous during a PDF search**: each new batch of matches put the first one back as current. The match the
  reader chose now stays (`ViewerSearch.withPdfMatches`).
- **Errors from other apps' providers**: they can be almost any `RuntimeException` (`content://media/` gives an
  `IllegalStateException`), so `FileRepository` and `FolderRepository` treat them all as "not available".
- **Very tall PDF pages**: Compose can't lay out more than about 262,000 px, so a page over about 230 times as tall as
  it is wide closed the app. `PageSize.heightFor` limits it.
- **Sheets**: the sideways place is kept at the top row too; merged ranges are looked up instead of walked cell by cell
  (20,000 overlapping merges took over half a minute, now a few milliseconds; where merges overlap, which Excel
  never writes, the first one wins); and sheets named like parts of JavaScript ("constructor", "__proto__") show
  their cells.
- **Checks**: `testDebugUnitTest` (179 tests), `assembleDebug` and `lint` pass.

## Making a PDF (Dec 2026)
Asked for by the user, who chose photos and the camera as the only sources, and the Open file menu as the place.
- **Own PDF writer** (`ImagePdfWriter`): Android's `PdfDocument` can store photos uncompressed, which makes very large
  files. Caden puts the JPEGs into the PDF as they are, one page at a time.
- **No Google scanner**: it needs Play services and downloads parts.
- **Working copies**: each picture is copied into `cacheDir/pdf-draft/<id>/` at once, because access to a picked photo can
  end. The copy is upright, at most 3600 px, JPEG quality 92, on white if see-through, without photo details. It is
  larger than a finished page (2400 px, quality 85), so a cropped page stays sharp.
- **Edits are applied only when saving.** A page's crop is kept for the unturned picture; `Crop.turned` converts it for the
  screen.
- **Android may close Caden while the camera is open**, so the pages, the edits and the camera's file name are in
  `SavedStateHandle`, and `onCleared` deletes nothing. The pages are read back before anything else: the camera's or save
  screen's answer comes at once, and used to find no pages, which threw the draft away. Drafts go when the PDF is saved or discarded, when a new one is
  started, or at app start once they are a day old.
- **The camera needs no permission**: the phone's camera app takes the picture and may write only to the one file it is
  given (`pdf-draft` in `file_paths.xml`).
- **Dragging pages** (`ReorderState`) reads touches before the grid does; otherwise a quick move right after the hold
  scrolled the grid instead. It scrolls the grid with `dispatchRawDelta`, because moving the first page ends a
  `scrollBy`.
- **Checks**, on the Android 17 emulator:
  - 196 unit tests pass (new: page layout, crop, order, the PDF writer), and so do `assembleDebug`, `assembleRelease` and
    `lint` (the 4 known version warnings).
  - 7 tests on the device: turned, see-through and damaged pictures, and a finished PDF read back with Android's own PDF
    reader.
  - By hand: both sources, Caden closed by Android while the camera or save screen was open, moving, rotating, cropping, removing and
    discarding, cancelling at each step, the page limit, dark theme, 200% text and landscape. The photo and camera
    routes were also run in the release build.
  - 50 large photos took 11 s to add and 5 s to save, and made a 25 MB PDF. Memory stayed level.
  - The permissions are the same as in 1.0.5.

## Known limitations (to fill in as phases land)
- **Making a PDF**: no paper-edge detection or straightening, so photograph paper from straight above. Cropping can't be
  done with a screen reader. The Android 8 way of reading pictures was only tested on Android 17. Pages are always A4.
- **Marking up in landscape with Horizontal scroll** fits the whole page above the panel, so it starts small: pinch or
  double-tap to zoom in.
- **A PDF page over about 230 times as tall as it is wide** is drawn squeezed.
- **All files access was only tried on Android 17.** The Android 8 to 10 path (a permission box, folder names from
  paths) and memory cards haven't been run.
- **If All files access is turned off again**, files opened from the phone lists stay in Recents but can't be opened until
  it is back on: Caden says "no longer available" and offers to remove them, as the spec asks for lost access.
  (Opening a file Caden had lost access to used to crash, because Android refuses to pass on access that isn't
  held; `ViewerIntents.open` now handles that.)
- **A copy of a file you have opened**, with the same name and size in another folder, is not listed separately.
- **Scrolling was checked on an emulator** (Android 17), from page 1 to 200 with no blank pages and no
  crashes. Frame times there are limited by the emulator's virtual GPU: the UI thread takes about 2 ms per
  frame at the median and 7 ms at p90. Real-phone smoothness is the Phase 2 checkpoint. Debug builds of
  Compose are noticeably slower than release builds.
- **Large screens in landscape** render big bitmaps, about 33 MB per page on a 2400 px wide screen.
  Prefetch switches off there to stay inside the cache.
- **PDF search and passwords need Android 11+**: Android 15+, or 11 to 14 with SDK extension 13 (most phones
  updated through Google Play system updates). Older phones get no PDF search button and a "password protected"
  message.
- **Inbox copies live in `cacheDir`** (as the spec says). Android may clear them when storage runs low, and so
  does "Clear cache" in the app's system settings. Those files then show "no longer available".
- **Persisted access is capped by Android** per app. Past the cap Android drops the oldest grants, so very old
  picked files may become "no longer available".
- **The DAO tests are instrumented** (they need a phone or emulator: `gradlew connectedDebugAndroidTest`).
- **Dark page recolours photos and colour too** (it maps the whole page, not just text and paper).
- **Folder search reads names only**, from an in-memory index capped at 5,000 files and 8 levels; files past
  that are listed in their folder but not found by Search (unless they are on the phone and All files access is on). Room's name search ignores case for ASCII only
  (`LIKE`), so a library entry named "École" isn't found by "école"; folder files match in full Unicode.
- **Folder rows** use a folder icon, which doesn't line up exactly with the colour bars of file rows.
- **Folders on removable or cloud providers** list as fast as the provider answers; a provider that is slow
  or offline shows "This folder can't be opened".
- **On phone storage, a file that moves or is renamed** in a granted folder gets a new address, so its Recents entry
  shows "no longer available" and the file appears again, unopened, in the folder.
- Word/Excel layouts will be close to MS Office but not pixel-perfect; complex layouts, charts, SmartArt
  and unusual fonts may differ. SheetJS does not recalculate formulas: stored results are shown.
- **Word page breaks** follow the breaks Word saved in the file (`lastRenderedPageBreak`) and explicit
  breaks. A file saved by a tool that writes neither shows as one long page, and prints over several sheets.
- **Sheets show values, fills and widths only**: SheetJS CE gives no alignment, wrapping, fonts, borders,
  charts or images. Text is left-aligned, numbers right-aligned. Fills that use theme colour 0 are not shown.
- **Big workbooks need a lot of memory while opening**: SheetJS reads the whole file before showing anything.
  On the emulator a 20 MB .xlsx (160,000 rows x 8 columns) opened in a few seconds, but the WebView's renderer
  peaked around 660 MB while reading it (about 90 MB of live data once read). On a low-memory phone Android
  may kill the renderer first; Caden then says the file is too large and offers another app.
- **Text search** misses a match that crosses the point where a very long line was split for display.
- **.doc files show their main text only**: no pictures, layout, headers, footers, footnotes, comments or text
  boxes. Word 6 and 95 files in Chinese, Japanese or Korean may show wrong characters (Caden reads them as
  Western text).
- **.xls files show values only**, like .xlsx: SheetJS CE reads no fonts or colours from them.
- **PowerPoint**: slides are close to PowerPoint but not identical; SmartArt, charts and unusual effects may
  differ. Compressed embedded fonts (rare) fall back to system fonts. Search highlights the whole text box that
  holds a match, not the word.
- **EPUB**: no search yet. The percentage is an estimate. When the layout changes (rotation, split screen) the
  book re-anchors at the start of the page in the new layout, so the place can move back a page. Fixed-layout
  (picture) books were not tested.
- **Cold start of debug builds is slow** on the emulator (about 5 s, Compose skipping frames on first use);
  measured the same with and without the Phase 7 first-frame hold, so the hold doesn't cause it.
- **PDF selection** stays on one page; a passage across a page break is copied in two goes.
- **Printing a sheet** prints values, fills and widths, as on screen; a merged cell's text is cut at the cell's
  edge as on screen.
- **Android never reports a PDF's signature boxes** as form fields, so tapping one does nothing; sign from the menu.
- **Notes in a saved copy use Helvetica**, so text outside Western European characters won't show in them.
- **Form entries and placed signatures are lost** if Android ends Caden before a copy is saved.
- **Cold start was timed on the emulator**; the phone is the checkpoint.
- **Mark-up is PDF only**; other formats are view-only. The original file is never changed.
- **Undo is for this session only** and doesn't cover form entries (see Step 3 of "UI direction C · Gallery").
- **A PDF whose text starts after page 20** (and not on the page on show when Mark up opens) is taken for a scan:
  Highlight and Note are hidden until it is opened again on a page with text.
- **On Android 8 to 11 the splash is always black**, also with the Light theme, because Android can only
  be told an app's theme from Android 12. The screen itself always shows the chosen theme.
- **Previews**: a file changed in place to one of exactly the same size keeps its old preview until the cache trims
  it. SVG covers, zip64 books and books over 256 MB keep the drawn card. A provider that only hands out pipes (some
  cloud files) is copied into the cache first, as for viewing.
- **Android keeps the app's theme for the splash through a reinstall** (found in Phase 7), so after reinstalling,
  the first splash can show the theme picked before; Caden then starts in Dark and tells Android so. On a phone with a
  light system theme, the very first splash of a new install is light for the same reason.
