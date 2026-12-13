# Caden notes

Decisions, deviations from `CADEN_SPEC.md` and known limitations. Keep this short and current.

## Status
- **Phase 1 (Skeleton and look): built** and committed.
- **Phase 2 (Opening files and basic PDF viewing): built** and committed. Its checkpoint (a 200-page PDF from
  WhatsApp, on the phone) still needs the user's test.
- **Phase 3 (Library): built.** `assembleDebug`, `lint`, the unit tests (`testDebugUnitTest`: 19 type
  detection, 12 inbox rules) and the Room DAO tests (`connectedDebugAndroidTest`: 10, needs a phone or
  emulator) pass. Lint: 0 errors; the only warnings are the intentional Kotlin pin below.
- **Spec change (Dec 13, 2026)**: at the user's request the spec gained 10 features (see "Added features" in
  `CADEN_SPEC.md`) and three phases: 6 More formats, 7 Reading extras, 8 Mark-up. Polish and release is now
  Phase 9. Phase 7 starts with a decision for the user (PDF library or built-in APIs only).
- Next: Phase 4 (Word, Excel, CSV and text), once Phase 3 passes on the phone.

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
- **Source chips** pass `EXTRA_INITIAL_URI`. Caden can't check which Telegram folder exists without storage
  access, so it uses `Android/media/org.telegram.messenger/...` on Android 11+ and `Telegram/...` before.
- **Background failures** (a failed save, say) are logged to logcat only, never sent anywhere.

## Known limitations (to fill in as phases land)
- **Scrolling was checked on an emulator** (Android 17), from page 1 to 200 with no blank pages and no
  crashes. Frame times there are limited by the emulator's virtual GPU: the UI thread takes about 2 ms per
  frame at the median and 7 ms at p90. Real-phone smoothness is the Phase 2 checkpoint. Debug builds of
  Compose are noticeably slower than release builds.
- **Large screens in landscape** render big bitmaps, about 33 MB per page on a 2400 px wide screen.
  Prefetch switches off there to stay inside the cache.
- **Password-protected PDFs** show a message for now; the password prompt (where supported) is Phase 5.
- **Inbox copies live in `cacheDir`** (as the spec says). Android may clear them when storage runs low, and so
  does "Clear cache" in the app's system settings. Those files then show "no longer available".
- **Persisted access is capped by Android** per app. Past the cap Android drops the oldest grants, so very old
  picked files may become "no longer available".
- **The DAO tests are instrumented** (they need a phone or emulator: `gradlew connectedDebugAndroidTest`).
- Dark page mode (Phase 5) will invert photos too.
- Word/Excel layouts will be close to MS Office but not pixel-perfect; complex layouts, charts, SmartArt
  and unusual fonts may differ. SheetJS does not recalculate formulas: stored results are shown.
- Viewing only; no editing in v1.
