# Aitap

<p align="center">
  <strong>Your intelligent visual memory on Android, triggered by a double tap on the back of your phone.</strong>
</p>

<p align="center">
  <a href="README.md">🇮🇹 Italiano</a> · 🇬🇧 <strong>English</strong>
</p>

<p align="center">
  <img alt="Platform" src="https://img.shields.io/badge/Android-12%2B%20(API%2031)-3DDC84?logo=android&logoColor=white" />
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.3.0-7F52FF?logo=kotlin&logoColor=white" />
  <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack%20Compose-Material%203%20Expressive-4285F4?logo=jetpackcompose&logoColor=white" />
  <img alt="License" src="https://img.shields.io/badge/License-MIT-blue.svg" />
</p>

<p align="center">
  <a href="https://github.com/andrea0527/AiTap/releases/latest">
    <img alt="Download APK" src="https://img.shields.io/github/v/release/andrea0527/AiTap?style=for-the-badge&label=Download%20APK&color=3DDC84&logo=android&logoColor=white" />
  </a>
</p>

---

**Aitap** turns a natural gesture — a double tap on the back of your smartphone — into an invisible universal scanner when you're on the Home screen, and into a multimodal **AI** assistant inside any app. Everything you want to remember stays organized in your **Mind Space**.

## ✨ Features

### ⚡ Low-power back double-tap
- Uses the hardware/virtual `back_tap_detect` sensor where available (e.g. Oplus/Realme devices), with an accelerometer + anti-shake (`ShakeGate`) fallback.
- Automatically pauses detection when the screen is off, during phone calls (`CallGate`), or when in a pocket (`PocketGate`).

### 📷 Invisible QR & barcode scanner (Home)
Launches invisibly (in a transparent `1×1` window with zero animations or intermediate screens) and scans:
- **URLs (`http://` / `https://`)**: opens clean links immediately; blocks suspicious URLs with an explicit warning (`@`-masked hosts, raw IPs, `xn--` punycode, URL shorteners, direct `.apk`/`.exe`/`.zip` downloads, suspicious HTTP).
- **Linear barcodes**: searches directly on Google.
- **Wi-Fi networks**: supports both standard `WIFI:...` QR codes and plain-text credentials (`SSID/Network` + `Password`), prompting native connection (`Settings.ACTION_WIFI_ADD_NETWORKS`).
- **Calendar events**: recognizes iCalendar (`BEGIN:VEVENT`) and natural-language appointments (dates, relative words, times, and locations), saving to Mind Space and Calendar.
- **Plain text**: quick actions for **`Save to Mind Space`**, **`Search on Google`**, and **`Copy`**.

### 🧠 Multimodal AI analysis (inside apps)
Silent screen capture, rotating multicolor edge glow, and a *circle with your finger* gesture:
- **On-device Gemini Nano** (`ML Kit GenAI Prompt API` / AICore) with a 2-step pipeline: faithful visual transcription (`temperature = 0`) → holistic reasoning in compact `KEY: value` format.
- **Offline `.litertlm` models** (**LiteRT-LM**) imported from a folder on your phone, with automatic `GPU → CPU` fallback.
- **Local network LLM** (OpenAI-compatible Ollama, LM Studio, llama.cpp servers).
- **Cloud APIs (BYOK)** (Gemini, OpenAI, Anthropic, or custom endpoint) with keys encrypted in the Android Keystore.
- **Clean, actionable notifications**: `Save` / `Save to calendar` (direct insert with Calendar permission, or system intent fallback), quick **`Edit`** before saving, **`Retry`** with optional guidance, and multi-item checkbox selection.
- **QR-only mode**: disables all AI engines completely.

### 🗂️ Mind Space (Material 3 Expressive)
- Dynamic Color, smooth *spring* animations, and a floating **Search / Ask AI** bottom bar.
- **Upcoming** horizontal strip for future events and active reminders with a quick *Done* action.
- 2-column staggered grid with left/right swipe gestures (**Archive / Delete** with *Undo*).
- Prompt-driven dynamic collections (`MindSpaceCommandProcessor`): group by topic, semantic search, opt-in web enrichment, and free-form answers.
- **Dedicated screenshot manager**: automatically delete screenshots after saving, or keep them to manage and clean up orphaned files without losing your text notes.

---

## 🛠️ Tech Stack

| Area | Technologies |
|---|---|
| UI & Motion | Jetpack Compose, Material 3 (`1.4.0`), Dynamic Color, *spring* physics |
| On-device AI | ML Kit GenAI Prompt (`1.0.0`), LiteRT-LM (`0.16.1`) |
| QR / Barcode Vision | CameraX (`1.4.0`), ML Kit Barcode Scanning (`17.3.0`) |
| Persistence | Room (`2.7.0`), Preferences DataStore, EncryptedSharedPreferences |
| Background | WorkManager (`2.10.0`), AccessibilityService |
| Build | Gradle, AGP `8.7.0`, Kotlin `2.3.0`, JDK 21, `minSdk 31`, `targetSdk 35` |

---

## 🚀 Quick Start

### Requirements
- Recent Android Studio (compatible with AGP `8.7.0`)
- **JDK 21**
- Android 12+ device or emulator (`API 31+`)

### Commands

```bash
# Run JVM unit tests
./gradlew testDebugUnitTest

# Build debug APK
./gradlew assembleDebug

# Install on a connected ADB device
./gradlew installDebug
```

On Windows (PowerShell):

```powershell
.\gradlew.bat testDebugUnitTest installDebug --console=plain
```

### Device permissions
1. **Accessibility** (`Settings > Accessibility > Aitap`) — detects the back double-tap, identifies the foreground app, and captures silent screenshots.
2. **Camera** — powers the invisible QR/barcode scanner on the Home screen.
3. **Notifications** — displays quick actions for saving, editing, and reminders.
4. **Calendar** *(optional)* — enables direct event insertion; falls back to `Intent.ACTION_INSERT` when not granted.

### APK Installation (Play Protect / Restricted settings)
Because Aitap uses an **Accessibility Service**, Android may show a security warning when sideloading the APK outside Google Play:
1. **Recommended:** install from your PC with `adb install -r Aitap-v1.0.0.apk` — installing via ADB bypasses the Play Protect block.
2. Only if you install the APK directly on the phone and **Google Play Protect** blocks installation (last resort): open the **Play Store** → profile icon → **Play Protect** → gear icon ⚙️ → temporarily turn off **Scan apps with Play Protect**, install the APK, then turn it back on right away.
3. If Android blocks enabling Accessibility: go to **Settings → Apps → Aitap → ⋮ menu (top right) → Allow restricted settings**, then enable the service in **Settings → Accessibility → Aitap**.

---

## 📁 Project Structure

```text
app/src/main/java/com/aitap/
├── ai/
│   ├── engine/          # GeminiNanoEngine, LiteRtLmEngine, ByokApiEngine, LocalModelManager
│   ├── model/           # AiRequest, AiResponse, AiPromptBuilder, StructuredKeyValueParser
│   ├── usage/           # AiUsageTracker (local usage statistics)
│   └── web/             # WebSearchClient (opt-in web verification)
├── data/
│   ├── datastore/       # SettingsDataStore
│   ├── repository/      # MindItemRepositoryImpl
│   └── room/            # AppDatabase, DAOs, entities, and converters
├── di/                  # AppContainer (manual DI)
├── domain/
│   ├── reminder/        # Reminder scheduling and notifications
│   └── usecase/         # Calendar, search, Mind Space commands, screenshot retention
├── services/
│   ├── accessibility/   # AitapAccessibilityService, edge glow overlay
│   └── doubletap/       # DoubleTapDetectorImpl, DoubleTapController, AiActionReceiver
├── ui/
│   ├── mindspace/       # MindSpaceScreen, ItemCard, PromptBar, FilterChips, DetailDialog
│   ├── onboarding/      # Intro guide and AI assistant setup
│   ├── planner/         # CircleSelect, MultiItemSelection, EditAiResult, RetryAi
│   ├── qr/              # TransparentQrActivity, QrScannerEngine, QrContentParser
│   ├── screenshots/     # ScreenshotManagerActivity
│   ├── settings/        # SettingsActivity, AiUsageSection
│   └── theme/           # AitapTheme, Shape, Type, ExpressiveMotion, components
└── work/                # SemanticIndexWorker, WorkManagerUtil
```

---

## 🔒 Privacy & Security

- No mandatory account and no telemetry.
- Personal API keys (BYOK) are stored encrypted in the Android Keystore.
- Web verification search is **disabled by default** (opt-in in Settings).

---

## 📄 License

Distributed under the **MIT License**. See [LICENSE](LICENSE) for details.
