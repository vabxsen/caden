# Caden

Offline Android viewer for PDF, DOCX, XLSX, CSV and TXT (Kotlin, Jetpack Compose, Hilt).

## At the start of every session
1. Read `CADEN_SPEC.md` fully. It is the source of truth for design, stack and phases.
2. Read `NOTES.md` for decisions already made, the current phase and known limitations.

## Working rules
- Build one phase at a time (see "Build phases" in the spec). Finish the phase, make sure
  `gradlew assembleDebug` and `gradlew lint` pass, then stop and say how to test it.
- Do not change colours, fonts, layout or the stack without asking. If the spec is unclear or
  impossible, say so and propose an option.
- Going online is allowed since Dec 26, 2026, only for "Check for updates" (`data/update`): when the user taps it, and only to
  GitHub over HTTPS. Nothing else may use the INTERNET permission. Never add analytics or runtime CDN loads.
- Storage: "All files access" (`MANAGE_EXTERNAL_STORAGE`, and `READ_EXTERNAL_STORAGE` up to Android 10) is allowed since
  Dec 25, 2026, only to list the phone's files. Caden only reads with it, never through raw paths, and must keep
  working without it. Add no other storage permission.
- Colours, type, sizes and motion come from `ui/theme` tokens only. Never hard-code them in screens.
- Record every non-obvious decision and limitation in `NOTES.md`.

## Building on this machine (Windows)
- JDK: Android Studio's bundled JBR, `C:\Program Files\Android\Android Studio\jbr`.
- SDK: `C:\Users\chees\AppData\Local\Android\Sdk` (set in `local.properties`, which is git-ignored).
- Commands (PowerShell, from the repo root):
  `$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'; .\gradlew.bat assembleDebug lint`
