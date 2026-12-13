# Caden notes

Decisions, deviations from `CADEN_SPEC.md` and known limitations. Keep this short and current.

## Status
- **Phase 1 (Skeleton and look): built.** `assembleDebug`, `assembleRelease` and `lint` pass
  (lint: 0 errors; the only warnings are the intentional Kotlin pin below).
- Next: Phase 2 (opening files and basic PDF viewing), once Phase 1 passes on the phone.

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
  It hides on Search and Settings, and will hide on the viewers. It sits 24 dp above the bottom edge, or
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
  ViewModel and `UiState` in the phase that gives it data. Picking a file shows a snackbar
  ("Opening files arrives in Phase 2"). The source chips open the picker without the initial-folder
  hint until Phase 3.

## Known limitations (to fill in as phases land)
- Dark page mode (Phase 5) will invert photos too.
- Word/Excel layouts will be close to MS Office but not pixel-perfect; complex layouts, charts, SmartArt
  and unusual fonts may differ. SheetJS does not recalculate formulas: stored results are shown.
- Viewing only; no editing in v1.
