# Caden notes

Decisions, deviations from `CADEN_SPEC.md` and known limitations. Keep this short and current.

## Status
- **Phase 1 (Skeleton and look): built** and committed.
- **Phase 2 (Opening files and basic PDF viewing): built.** `assembleDebug`, `assembleRelease`, `lint` and
  the unit tests (`testDebugUnitTest`, 19 type-detection tests) pass. Lint: 0 errors; the only warnings are
  the intentional Kotlin pin below.
- Next: Phase 3 (Library), once Phase 2 passes on the phone.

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

## Design decisions
- **Home header** has Search *and* Settings buttons (spec), although the mockup shows only Search.
- **Source chips** are drawn 40 dp tall but sit in a 44 dp touch target (2 dp invisible padding), so the
  spec's 40 dp chips and its 44 dp minimum touch target both hold. Row gaps are adjusted so the visible gap
  stays 8 dp.
- **Floating nav** shows on Home, Browse, Starred and type lists (Home stays highlighted on a type list).
  It hides on Search and Settings; the viewers are a separate full-screen activity without it. It sits 24 dp above the bottom edge, or
  8 dp above the system navigation bar when that bar is taller (3-button navigation).
- **Home tab tap** always returns to the Home root; Browse/Starred keep their state when you switch away.
- **Type list title** uses a type-coloured "." after the title, the same small dot as the wordmark.
- **Word tile icon** is Lucide `text-align-justify` (3 lines); the mockup's glyph has 4 lines.
- **Icons** are Lucide (ISC) as vector drawables, 2 dp stroke. Licence in `assets/licenses/`.
- **Fonts** are the Google Fonts variable TTFs of Space Grotesk and Inter (OFL 1.1) in `res/font`; weights
  are instances of the `wght` axis. Licences in `assets/licenses/` (licences screen comes in Phase 6).
- **App icon**: adaptive icon with foreground and monochrome layers. The "C" is a real cut-out
  (evenOdd fill), and the orange fold is separated from the page by a thin gap so it also reads in the
  single-colour themed icon.
- **Motion**: 150–250 ms with the Material standard easing curve. Compose scales animations by the
  system animator duration, so "Remove animations" makes them instant.
- **Backups**: `allowBackup=false`, plus data-extraction rules that exclude everything. Recents will hold
  per-device file grants that are useless on another device.
- **No INTERNET**: the manifest has `INTERNET tools:node="remove"` as a guard, so no library can merge it in.
  The merger prints a harmless warning about it ("no other declaration present").
  The only merged permission is androidx.core's internal `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`.
- **Phase 1 stubs** (Browse, Starred, Search, Settings, type lists) have no ViewModels yet; each gets its
  ViewModel and `UiState` in the phase that gives it data. Since Phase 2, a picked file opens in the
  viewer. The source chips open the picker without the initial-folder hint until Phase 3.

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
  This is separate from the Phase 3 inbox.
- **Picker results are not persisted yet**: `takePersistableUriPermission` and inbox copies come with Recents in
  Phase 3.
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
  page under the middle of the screen is saved too, for Phase 3 progress.
- **Full-screen reading**: tapping a page hides the top bar and the system bars (swipe from the edge brings the
  system bars back for a moment). The PDF bottom controls (slider, thumbnails and so on) are Phase 5.
- **Top bar** (all viewers): back, file name (one line, ellipsis), and a More menu with Share, Open with
  another app and File info (a bottom sheet with name, type, size and pages). Star arrives with Phase 3 and
  search with Phase 5. Share and "Open with another app" use the system chooser with Caden left out.
- **Messages**: a spinner appears only if opening takes over 400 ms. Errors are one line with an icon, plus
  "Open with another app" for damaged, password-protected and unsupported files. Word, Excel, CSV and text
  files show "Word, Excel, CSV and text files open in Phase 4" with "Open with another app".
- **Error wording**: NotFound uses the spec's "This file is no longer available". PermissionLost (access
  revoked, or a `file://` path) says "Caden doesn't have permission to open this file", which is more
  accurate on first open. Phase 3 Recents will still say "no longer available".

## Known limitations (to fill in as phases land)
- **Scrolling was checked on an emulator** (Android 17), from page 1 to 200 with no blank pages and no
  crashes. Frame times there are limited by the emulator's virtual GPU: the UI thread takes about 2 ms per
  frame at the median and 7 ms at p90. Real-phone smoothness is the Phase 2 checkpoint. Debug builds of
  Compose are noticeably slower than release builds.
- **Large screens in landscape** render big bitmaps, about 33 MB per page on a 2400 px wide screen.
  Prefetch switches off there to stay inside the cache.
- **Password-protected PDFs** show a message for now; the password prompt (where supported) is Phase 5.
- **Files opened with "Open with" or "Share"** don't appear in Recents until Phase 3.
- Dark page mode (Phase 5) will invert photos too.
- Word/Excel layouts will be close to MS Office but not pixel-perfect; complex layouts, charts, SmartArt
  and unusual fonts may differ. SheetJS does not recalculate formulas: stored results are shown.
- Viewing only; no editing in v1.
