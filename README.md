# AXION Voice & Screen Translator

**Package ID:** `com.axion.voicetranslator`

AXION is a free, privacy-first Android application combining continuous multilingual **Voice-to-Notes** transcription (Hindi, English, and Hinglish) with an on-demand **Screen Translation Overlay** powered by Google ML Kit OCR and On-Device Translation—requiring **no paid API, no subscription, and no API key**.

---

## Key Features

### 1. Continuous Voice-to-Notes
- **Foreground Microphone Service** (`VoiceRecordingService`, `foregroundServiceType="microphone"`) with persistent notification controls (**Pause / Resume** and **Stop**).
- **Resilient Chunk-Based Architecture:** Automatically restarts Android `SpeechRecognizer` sessions across silences (`ERROR_NO_MATCH`, `ERROR_SPEECH_TIMEOUT`) and recovers from transient recognizer errors.
- **Lossless Transcript Merging & Deduplication (`TranscriptMerger`):** Preserves previously captured text, appends new utterances with timestamps, strips overlapping suffix/prefix duplicates across chunk boundaries, and keeps original Hindi, English, and Hinglish technical terms intact (optional live translation preview is **OFF** by default).
- **Hybrid & On-Device Offline Speech Modes:** Supports Android Hybrid `SpeechRecognizer` as well as strict Android 12+ On-Device Offline recognition with Android 13+ speech pack download trigger.
- **Local Autosave & Draft Recovery:** Saves every segment locally to Room SQLite and restores unfinished recording drafts after process restart.

### 2. Full Local Notes Management
- Create, rename, edit (debounced autosave), search, sort (by date, title, or word count), and safely delete notes (confirmation required; never auto-deleted).
- Live word count, character count, recording duration, and timestamped segment timeline.
- **Copy**, **Share**, **Export as `.txt`**, and **Export as multi-page `.pdf`** (`android.graphics.pdf.PdfDocument`) using Android Storage Access Framework (zero broad storage permissions).

### 3. Screen Translation Overlay & Photo OCR
- **Android 14+ Compliant MediaProjection Service** (`ScreenTranslationService`, `foregroundServiceType="mediaProjection"`): Calls `startForeground()` with `FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION` before initializing `MediaProjection` and registers `MediaProjection.Callback`.
- **On-Demand Capture Only:** Never scrapes the screen continuously. Captures a single frame strictly when you tap the draggable floating **AXION** bubble (or notification action), temporarily hiding the overlay during capture so it never OCRs itself. Respects `FLAG_SECURE` windows.
- **Draggable Floating Bubble & Result Panel (`WindowManager`):** Move anywhere on screen (position remembered in DataStore), tap to translate, switch target language (`HI` / `EN`), repeat translation, copy, save directly to Notes, minimize, or close.
- **Multi-Script Google ML Kit OCR:** Supports Latin, Devanagari (Hindi), Chinese, Japanese, Korean, and dual-pass Auto mode (Latin + Devanagari for Hinglish screens).
- **Google ML Kit On-Device Translation:** Free offline translation across 15+ source languages into **Hindi** (default) or **English**, complete with an LRU translation cache and offline model manager (~30 MB per language model).
- **Photo Picker OCR & Quick Text Translator:** Pick any screenshot or photo with zero storage permissions (`PickVisualMedia`) or paste text directly in-app.

---

## Privacy & Permissions

AXION requests each permission transparently only when needed:
- `RECORD_AUDIO` — Voice-to-Notes microphone capture.
- `POST_NOTIFICATIONS` (Android 13+) — Persistent controls during active foreground recording or screen translation.
- `SYSTEM_ALERT_WINDOW` — Floating translation bubble and result panel over other apps.
- `FOREGROUND_SERVICE_MICROPHONE` / `FOREGROUND_SERVICE_MEDIA_PROJECTION` — Typed Android 14+ foreground services.
- `INTERNET` / `ACCESS_NETWORK_STATE` — Downloading free ML Kit offline translation models (~30 MB each) and optional hybrid speech recognition.

All notes and translation history stay stored locally in Room SQLite and are never uploaded automatically.

---

## Tech Stack
- **Language & UI:** Kotlin, Jetpack Compose, Material 3 (Obsidian Dark & Alabaster Light themes)
- **Architecture:** MVVM + Repository Pattern, Kotlin Coroutines & StateFlow, Type-Safe Navigation Compose
- **Local Persistence:** Room Database (KSP) + Jetpack DataStore Preferences
- **On-Device ML:** Google ML Kit Text Recognition (Latin, Devanagari, CJK), ML Kit Translate, ML Kit Language ID
- **System APIs:** Android `SpeechRecognizer`, `MediaProjection`, `WindowManager`, `PdfDocument`, Storage Access Framework, Android Photo Picker
- **Testing:** JUnit 4, Kotlin Coroutines Test, Robolectric

---

## Building & Testing

### Prerequisites
- Android Studio Ladybug / Meerkat or newer
- JDK 21 (Temurin / OpenJDK 21)
- Android SDK 36 / 36.1 (Min SDK 26)

### Local Commands
```bash
# Run all unit and Robolectric tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug
```

Output APK path: `app/build/outputs/apk/debug/app-debug.apk`

### GitHub Actions CI
Every push, pull request, or manual dispatch runs `.github/workflows/android-build.yml`, executing `./gradlew testDebugUnitTest`, building `./gradlew assembleDebug`, and publishing the downloadable `axion-translator-debug-apk` artifact.

---

## Offline Model Storage Notes
- **ML Kit Translation Models:** ~30 MB per language (e.g., English + Hindi = ~60 MB total). Manage downloads and deletions anytime in **Settings → Offline Translation Models**.
- **Android On-Device Speech Packs:** ~40–80 MB per language managed by Android System Speech Services (trigger downloads in **Settings → Language & Speech Engine** on Android 13+).

---

## License
Released under the [MIT License](LICENSE).
