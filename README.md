# Caden

**Opens your files. Keeps them on your phone.**

Caden is a fast file viewer for Android. It opens PDFs, Office files, e-books and text, works fully offline, and never sends your files anywhere.

[**Download the latest APK**](https://github.com/vabxsen/caden/releases/latest) · Android 8.0 or later

## What it opens

| Type | Files | Good to know |
| --- | --- | --- |
| PDF | `.pdf` | Pages, search, links, contents and mark-up |
| Word | `.docx`, `.doc` | Old `.doc` files show their text only |
| Excel | `.xlsx`, `.xls`, `.csv` | Shows saved values and doesn't recalculate formulas |
| PowerPoint | `.pptx` | Old `.ppt` files aren't supported |
| E-books | `.epub` | Books with copy protection (DRM) don't open |
| Text | `.txt` | |

Word, Excel and PowerPoint files look close to the originals, but not identical.

## Features

- **Finds your files for you:** every PDF, Word and Excel file on the phone in one place, once you allow access to all files.
- **Open from anywhere:** the *Open with* and *Share* menus, a file picker, or folders you choose.
- **Picks up where you left off**, with recent and starred files on the home screen.
- **PDF reading:** zoom, page thumbnails, jump to a page, a dark page mode, and two pages side by side.
- **PDF mark-up:** highlight, add notes, fill in forms and sign. Changes are saved as a new copy, so your original is never changed.
- **Make a PDF** from your photos or the camera: put the pages in order, rotate and crop them. Photo details such as location stay out of the PDF.
- **Search** inside PDFs, Office files and text.
- **Print**, or save as PDF, through Android's own print screen.
- **Light and dark themes.**

Some PDF tools, such as search and opening password-protected files, need Android 11 or later with recent system updates.

## Privacy

- No account, ads or analytics.
- Caden goes online only when you tap *Check for updates*, and only to download the newest version from GitHub.
- Listing every file needs Android's *All files access*, which is off until you turn it on. Caden only uses it to list and read your files.
- Without it, Caden only sees files you open and folders you choose.
- Updates are checked before Android asks you to install them.

## Build it

You need Android Studio, or JDK 17 or later with the Android SDK.

```bash
git clone https://github.com/vabxsen/caden.git
cd caden
./gradlew assembleDebug
```

On Windows, use `gradlew.bat assembleDebug`. The APK is saved in `app/build/outputs/apk/debug`.

Made with Kotlin, Jetpack Compose, Hilt, Room and Android's own PDF renderer. Office files and e-books are drawn by bundled open-source libraries, listed with their licences in [`app/src/main/assets/licenses`](app/src/main/assets/licenses). Design decisions and known limits are in [NOTES.md](NOTES.md).

## License

[MIT](LICENSE)

---

Made by [Vaibhav Sen](https://vabxsen.vercel.app)
