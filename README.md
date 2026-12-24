# AudioBuk

AudioBuk is a native Android audiobook app that converts downloaded **PDF** and **EPUB** books into offline audiobooks using on-device neural text-to-speech.

## Features

- **PDF & EPUB import:** Pick downloaded books directly from device storage with automatic header/footer stripping, hyphen rejoining, chapter detection, and cover art extraction.
- **Offline neural TTS:** Powered by Sherpa-ONNX with downloadable open-source Piper voices (US & UK English) — free, private, and completely offline after the one-time voice download.
- **Background chapter caching:** Renders chapters into compact `.m4a` audio files in the background using WorkManager, starting with the chapter you are reading.
- **Audiobook player:** Built on AndroidX Media3 (ExoPlayer) with background playback, lock-screen & Bluetooth controls, `-15s` / `+30s` skip, pitch-preserved speed control (`0.5x` – `3.0x`), auto-resume, sleep timer (countdown or end of chapter), and bookmarks with optional notes.

---

## Install Directly on Your Android Phone (No PC Required)

Requires **Android 8.0 (API 26)** or newer.

1. Open the [**Latest Release**](https://github.com/YacineDib12/AudioBuk/releases/latest) page in your phone's browser.
2. Under **Assets**, tap the `AudioBuk-v*.apk` file to download it.
3. Once downloaded, tap the file from your browser's Downloads list or your phone's **Files** app.
4. If Android prompts you to allow installing apps from your browser or Files app:
   - Tap **Settings** on the prompt.
   - Toggle on **Allow from this source**, then go back.
5. Tap **Install**.
   - *(If Google Play Protect shows a warning for sideloaded apps, tap **More details → Install anyway**.)*
6. Open **AudioBuk**.

### First-Time Setup in the App

1. Tap the **Settings** (gear) icon in the top-right corner and download one of the offline Piper voices (~64 MB, one-time download).
2. Return to the library and tap **Import** to choose a `.pdf` or `.epub` book from your phone's Downloads folder.
3. Open the book and tap **Cache All** (or the download icon next to a single chapter), then tap **Listen**.

> **Upgrading to a newer release:** Because automated CI builds are signed with a fresh debug key per run, Android may display a package conflict message when installing a newer APK over an older one. If that happens, uninstall the previous version before installing the new APK.

---

## Publishing a New APK Release

You can publish a new downloadable APK without building on a PC:

- **From GitHub (phone or browser):** Open **Actions → Build and Release APK → Run workflow**, enter a version tag (e.g. `v1.0.1`), and tap **Run workflow**. Once finished (~3 minutes), the new APK appears under **Releases**.
- **From Git:**
  ```bash
  git tag v1.0.1
  git push origin v1.0.1
  ```

---

## Building Locally

Requires **JDK 21** and the **Android SDK** (`compileSdk 36`).

```bash
./gradlew assembleDebug testDebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.
