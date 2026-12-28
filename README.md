# AI Auto Solver (Android)

A **zero-touch, fully automated** Android AI camera question solver built with **Kotlin, Jetpack Compose, CameraX, Coroutines, StateFlow, and the Google Gemini API**.

Point your phone camera at any paper containing **Arabic or English** questions (multiple-choice, math, Arabic grammar, science, general subjects). Without pressing a capture or send button, the app automatically:

1. Detects when a readable question sheet is in view.
2. Monitors frame stability and sharpness.
3. Captures the frame internally in memory (no permanent disk storage).
4. Checks perceptual dHash to avoid re-processing the same sheet.
5. Sends the resized JPEG snapshot to the **Google Gemini API** over HTTPS.
6. Receives **structured JSON** answers preserving original question numbering.
7. Displays all numbered answers in a dark chat-style panel with **automatic Arabic RTL / English LTR** directionality.
8. Detects when you swap the paper and automatically repeats the process.

---

## Architecture

```
CameraX Preview + ImageAnalysis (YUV_420_888, ~5 FPS, kept in memory)
        │
        ▼
ImageMath & DocumentStabilityDetector (Pure Kotlin, unit-tested)
  ├─ Document score (contrast, ink edge density, text-line projection, bright paper)
  ├─ Sharpness check (discrete Laplacian variance)
  ├─ Motion stability (32×32 luminance grid MAD for ≥ 900 ms)
  └─ Duplicate / New-sheet detection (64-bit dHash + Hamming distance)
        │ (only when stable, sharp, and genuinely new)
        ▼
FramePreprocessor (In-memory YUV → NV21 → rotated Bitmap → ≤1280px JPEG)
        │
        ▼
SolverRepository (RateLimiter + Daily Cap + SecureSettingsStore)
        │
        ▼
GeminiApiClient (OkHttp HTTPS, x-goog-api-key header OR Backend Proxy)
  ├─ Structured JSON output (responseMimeType + responseSchema)
  ├─ Safe retries with exponential backoff + Retry-After on 429/5xx
  └─ Handles unreadable questions explicitly (readable: false)
        │
        ▼
SolverViewModel (StateFlow) → Jetpack Compose Dark UI
  ├─ Live camera overlay with animated stability border & progress bar
  └─ Auto-scrolling chat-style answers (RTL for Arabic, LTR for English)
```

---

## Project Structure

- `app/src/main/java/com/aiautosolver/camera/`
  - `ImageMath.kt` — Pure Kotlin luminance CV (dHash, Hamming distance, sharpness, document score)
  - `DocumentStabilityDetector.kt` — Stateful auto-detection, stability, deduplication & new-sheet state machine
  - `FramePreprocessor.kt` — Stride-safe YUV → rotated/resized JPEG conversion in memory
  - `CameraController.kt` — CameraX lifecycle binding & background frame analysis
- `app/src/main/java/com/aiautosolver/data/`
  - `security/SecureSettingsStore.kt` — Android Keystore (`EncryptedSharedPreferences`) storage
  - `network/RateLimiter.kt` — Cooldown and daily quota guard
  - `network/GeminiJsonParser.kt` — Strict structured JSON parser
  - `network/GeminiApiClient.kt` — Official Gemini REST API client (direct or HTTPS proxy)
  - `repository/SolverRepository.kt` — Coordinates settings, quota, and API calls
- `app/src/main/java/com/aiautosolver/ui/`
  - `theme/Theme.kt` — Modern dark Material 3 palette
  - `viewmodel/SolverViewModel.kt` — `StateFlow`-driven state orchestration
  - `components/SolvedBatchCard.kt` — Chat-style numbered answers with automatic RTL/LTR
  - `components/Dialogs.kt` — Settings & Privacy dialogs
  - `screens/AutoSolverScreen.kt` — Split live-camera + chat-answers screen
- `app/src/test/java/com/aiautosolver/` — JVM unit tests for detector, JSON parser, and rate limiter

---

## Gemini API Billing, Free Tier & Security

> **Important:** A paid consumer Google Gemini subscription (Gemini Advanced / Google AI Pro) is **separate** from the **Gemini Developer API** billing. Your consumer subscription does not automatically provide unlimited API access.

### Getting a Free-Tier API Key
1. Go to **Google AI Studio**: https://aistudio.google.com/
2. Create an API key (no credit card is required for the free tier).
3. Check your live model quotas and rate limits at: https://aistudio.google.com/rate-limit
4. Note: On the Free Tier, default active models such as **`gemini-2.5-flash-lite`** offer fast multimodal vision + structured JSON at zero cost within rate limits. (`gemini-2.5-flash` is now marked legacy/deprecated in favor of newer Flash / Flash-Lite variants — you can change the model name anytime in the app's **Settings** dialog.)
5. **Do not enable paid billing** unless you choose to; this app never activates billing automatically and includes built-in **cooldowns (default 4s)** and a **daily request cap (default 50/day)**.

### Protecting API Credentials
- **No secret API key is hardcoded** in the source code or APK.
- For personal use, enter your key inside the app's **Settings** dialog; it is stored encrypted at rest using **Android Keystore (`AES-256-GCM`)** and sent via the `x-goog-api-key` HTTP header (never in the URL query string).
- For **public distribution / sharing the APK**, **use a secure HTTPS backend proxy** so the Gemini API key stays on your server. See [docs/BACKEND_PROXY.md](docs/BACKEND_PROXY.md).

---

## Privacy & Data Notice

- Camera frames are analyzed **locally in memory** to detect paper presence, sharpness, stability, and duplicates.
- Only a single resized JPEG snapshot (max 1280px) is transmitted over HTTPS when a **new, stable** question sheet is detected.
- **No video is recorded**, and **no images are permanently stored** on the device.
- Android cloud backup is disabled (`android:allowBackup="false"`).
- **Free Tier vs Paid Tier:** Under Google AI Studio's Free Tier terms, submitted images and prompts may be reviewed and used to improve Google products. Linking a paid billing account stops product-improvement data usage.

---

## Building & Running in Android Studio

1. Open **Android Studio** (Ladybug / Meerkat or newer with JDK 17).
2. Choose **Open** and select the `AIAutoSolver` folder.
3. Let Gradle sync (it will automatically download dependencies and configure Android SDK 35).
4. Optional: in `local.properties`, you can set defaults (never commit `local.properties`):
   ```properties
   GEMINI_MODEL=gemini-2.5-flash-lite
   # Optional for proxy mode:
   # GEMINI_PROXY_URL=https://your-proxy.example.com/solve
   ```
5. Connect an Android device (Android 8.0 / API 26+) with USB debugging enabled and click **Run ▶** (or run **Build → Build Bundle(s) / APK(s) → Build APK(s)** to produce `app/build/outputs/apk/debug/app-debug.apk`).
6. Open **AI Auto Solver** on your phone, allow **Camera** permission, tap the **Settings (⚙)** icon, paste your Google AI Studio API key (or proxy URL), and point the camera at a question sheet!

---

## Running Unit Tests

From the project root in a machine with Android Studio / JDK 17 + Gradle:

```bash
./gradlew testDebugUnitTest
```
