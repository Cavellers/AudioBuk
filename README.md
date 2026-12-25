# AudioBuk

AudioBuk is an Android audiobook app that turns downloaded **PDF** and **EPUB** books into offline audiobooks using on-device neural voices.

**Latest Release:** [`v1.0.5`](https://github.com/Cavellers/AudioBuk/releases/latest)

## Features

- **PDF & EPUB support:** Import books directly from your phone's storage with automatic chapter detection, clean sentence flow across page breaks, and cover artwork.
- **Expressive offline voices:** Download free US and UK English neural voices — including the **Kokoro Expressive Pack** (11 narrators in one download) or lightweight fast voices — preview them directly in Settings, and listen completely offline.
- **Instant rolling playback & live voice switching:** Start listening to any chapter within seconds while upcoming segments buffer in the background, and switch narrator voices mid-chapter without losing your place.
- **Book pronunciation assistant:** Automatically scans imported books for unusual names and sci-fi/fantasy terms, lets you preview how the narrator pronounces them, and saves per-book phonetic fixes.
- **Audiobook player & Read-Along:** Background playback with lock-screen and Bluetooth controls, inline **Read-Along mode** with live sentence highlighting, tap-to-seek, adjustable font size (`A-` / `A+`), and clean scene dividers, plus skip back/forward (`15s` / `30s`), playback speed (`0.5x` – `3.0x`), automatic resume, sleep timer (countdown or end of chapter), and bookmarks with notes.

---

## Install on Your Android Phone

Requires **Android 8.0** or newer. No computer is needed.

1. Open the [**Latest Release (`v1.0.5`)**](https://github.com/Cavellers/AudioBuk/releases/latest) page in your phone's browser.
2. Under **Assets**, tap the `AudioBuk-v1.0.5.apk` file to download it.
3. Open the downloaded file from your browser's Downloads list or your phone's **Files** app.
4. If Android asks for permission to install apps from that source:
   - Tap **Settings** on the prompt.
   - Enable **Allow from this source**, then go back.
5. Tap **Install**.
   - *(If Google Play Protect shows a prompt for apps installed outside the Play Store, tap **More details → Install anyway**.)*
6. Launch **AudioBuk**.

## First-Time Setup

1. Tap the **Settings** (gear) icon in the top-right corner and download an offline voice pack (the **Kokoro Expressive Pack** includes 11 US & UK voices in one ~99 MB download).
2. Return to the library and tap **Import** to pick a `.pdf` or `.epub` book from your device.
3. Open the book and press **Listen** to start streaming immediately — or tap the **Pronunciations** icon in the top bar to review and tweak book-specific names.

---

## Automatic Updates with Obtainium

To receive updates directly on your phone using [Obtainium](https://github.com/ImranR98/Obtainium):

1. Open **Obtainium** and tap **Add App**.
2. Enter `https://github.com/Cavellers/AudioBuk` as the App Source URL and tap **Add**.

---

## Release History

### `v1.0.5`
- Added inline **Read-Along mode** in the player with live-highlighted segments synced to audio, tap-to-seek to any line, smooth auto-follow with a quick **Follow** button, persisted **A- / A+** font size controls, and clean `• • •` scene dividers.
- Improved EPUB chapter parsing to stitch together unlabeled continuation splits, detect `= = =` and horizontal-rule scene dividers, and automatically divide oversized multi-hour sections into manageable ~25-minute parts.
- Generalized unusual-term pronunciation detection across all books and genres.

### `v1.0.4`
- Pre-warms the active offline voice model in the background at launch and when switching voices so playback and previews start faster.
- Caches voice preview clips on-device for instant repeat previews in **Settings**, with a tighter sample line for faster first playback.
- Uses more compact narration segments and parallelized playback startup to cut wait time when starting a book, seeking, or switching narrators mid-chapter.

### `v1.0.3`
- Added offline voice sample previews directly in **Settings** so you can audition installed voices without opening a book.
- Aligned the player's bottom control bar into evenly spaced vertical icon-and-label buttons for narrow screens.
- Replaced the placeholder icon with a new open-book soundwave adaptive app icon (including Material You monochrome support).

### `v1.0.2`
- Added sentence-by-sentence rolling playback for near-instant playback start and live mid-chapter narrator voice switching.
- Added the **Kokoro Expressive Pack** (11 US & UK storytelling voices in one download).
- Improved PDF mid-sentence page continuity, dialogue pacing, and silent scene-break pauses.
- Added automatic unusual-term scanning and per-book pronunciation rules with live voice preview.

### `v1.0.1`
- Initial signed release with PDF/EPUB import, offline neural voices, background chapter caching, speed control, sleep timer, and bookmarks.

---

## License

AudioBuk is licensed under the GNU General Public License v3.0. See [LICENSE](LICENSE) for details.
