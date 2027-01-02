# Aitap

<p align="center">
  <strong>La tua memoria visiva intelligente su Android, attivata con un doppio tap sul retro.</strong>
</p>

<p align="center">
  🇮🇹 <strong>Italiano</strong> · <a href="README.en.md">🇬🇧 English</a>
</p>

<p align="center">
  <img alt="Platform" src="https://img.shields.io/badge/Android-12%2B%20(API%2031)-3DDC84?logo=android&logoColor=white" />
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.3.0-7F52FF?logo=kotlin&logoColor=white" />
  <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack%20Compose-Material%203%20Expressive-4285F4?logo=jetpackcompose&logoColor=white" />
  <img alt="License" src="https://img.shields.io/badge/License-MIT-blue.svg" />
</p>

<p align="center">
  <a href="https://github.com/andrea0527/AiTap/releases/latest">
    <img alt="Download APK" src="https://img.shields.io/github/v/release/andrea0527/AiTap?style=for-the-badge&label=Scarica%20APK&color=3DDC84&logo=android&logoColor=white" />
  </a>
</p>

---

**Aitap** trasforma un gesto naturale — il doppio tap sul retro dello smartphone — in uno scanner universale invisibile quando sei in Home e in un assistente multimodale **AI** quando sei dentro qualsiasi app. Tutto ciò che vuoi ricordare finisce ordinato nel **Mind Space**.

## ✨ Cosa fa

### ⚡ Doppio tap sul retro a basso consumo
- Sfrutta il sensore hardware/virtuale `back_tap_detect` dove disponibile (es. dispositivi Oplus/Realme), con fallback su accelerometro + filtro anti-scuotimento (`ShakeGate`).
- Si sospende automaticamente a schermo spento, durante le chiamate (`CallGate`) e in tasca (`PocketGate`).

### 📷 Scanner QR & barcode invisibile (Home)
Si avvia invisibile (in una finestra `1×1` trasparente senza animazioni né schermate intermedie) e scannerizza:
- **URL (`http://` / `https://`)**: apre subito i link puliti; blocca con avviso esplicito i link sospetti (indirizzi mascherati con `@`, IP nudi, punycode `xn--`, link abbreviati, download diretti `.apk`/`.exe`/`.zip`, HTTP sospetti).
- **Codici a barre lineari**: cerca direttamente su Google.
- **Reti Wi-Fi**: supporta QR standard `WIFI:...` e credenziali in testo libero (`SSID/Rete` + `Password`), proponendo la connessione nativa (`Settings.ACTION_WIFI_ADD_NETWORKS`).
- **Appuntamenti**: riconosce iCalendar (`BEGIN:VEVENT`) e appuntamenti in testo libero italiano (date, `oggi`/`domani`/`dopodomani`, orari e luogo) con salvataggio in Mind Space e Calendario.
- **Testo generico**: azioni rapide **`Salva in Mind Space`**, **`Cerca su Google`** e **`Copia`**.

### 🧠 Analisi multimodale AI (dentro le app)
Acquisizione silenziosa dello schermo, bagliore multicolore rotante e gesto *cerchia con il dito*:
- **Gemini Nano on-device** (`ML Kit GenAI Prompt API` / AICore) con pipeline in 2 passaggi: trascrizione visiva fedele (`temperature = 0`) → ragionamento olistico in formato compatto `CHIAVE: valore`.
- **Modello offline `.litertlm`** (**LiteRT-LM**) importabile da una cartella del telefono con fallback automatico `GPU → CPU`.
- **LLM locale in rete** (Ollama, LM Studio, llama.cpp compatibili OpenAI).
- **API cloud BYOK** (Gemini, OpenAI, Anthropic o endpoint personalizzato) con chiavi cifrate in Android Keystore.
- **Notifiche pulite e azionabili**: `Salva` / `Salva in calendario` (diretto con permesso Calendario o tramite intent di sistema), **`Modifica`** rapida prima di salvare, **`Riprova`** con indicazione opzionale e supporto alla scelta multipla con caselle di spunta.
- **Modalità Solo QR**: disattiva completamente i motori AI.

### 🗂️ Mind Space (Material 3 Expressive)
- Dynamic Color, animazioni *spring* fluide e barra inferiore flottante **Cerca / Chiedi AI**.
- Strip **In arrivo** per eventi futuri e promemoria attivi con spunta rapida *Fatto*.
- Griglia staggered a 2 colonne con swipe destra/sinistra (**Archivia / Elimina** con *Annulla*).
- Raccolte dinamiche orchestrate da prompt (`MindSpaceCommandProcessor`): raggruppa per argomento, cerca semanticamente, approfondisce via web (opt-in) e risponde in testo libero.
- **Gestione screenshot dedicata**: elimina automaticamente le immagini dopo il salvataggio oppure conservale per gestirle e rimuovere i file orfani senza perdere le note testuali.

---

## 🛠️ Stack tecnico

| Area | Tecnologie |
|---|---|
| UI & Motion | Jetpack Compose, Material 3 (`1.4.0`), Dynamic Color, animazioni *spring* |
| AI on-device | ML Kit GenAI Prompt (`1.0.0`), LiteRT-LM (`0.16.1`) |
| Visione QR/Barcode | CameraX (`1.4.0`), ML Kit Barcode Scanning (`17.3.0`) |
| Persistenza | Room (`2.7.0`), Preferences DataStore, EncryptedSharedPreferences |
| Background | WorkManager (`2.10.0`), AccessibilityService |
| Build | Gradle, AGP `8.7.0`, Kotlin `2.3.0`, JDK 21, `minSdk 31`, `targetSdk 35` |

---

## 🚀 Avvio rapido

### Requisiti
- Android Studio recente (compatibile con AGP `8.7.0`)
- **JDK 21**
- Dispositivo o emulatore Android 12+ (`API 31+`)

### Comandi

```bash
# Test unitari JVM
./gradlew testDebugUnitTest

# Compilazione APK debug
./gradlew assembleDebug

# Installazione su dispositivo collegato via ADB
./gradlew installDebug
```

Su Windows (PowerShell):

```powershell
.\gradlew.bat testDebugUnitTest installDebug --console=plain
```

### Permessi sul dispositivo
1. **Accessibilità** (`Impostazioni > Accessibilità > Aitap`) — per rilevare il doppio tap, riconoscere l'app attiva e catturare lo screenshot silenzioso.
2. **Fotocamera** — per lo scanner QR/barcode dalla Home.
3. **Notifiche** — per i pulsanti rapidi di salvataggio, modifica e promemoria.
4. **Calendario** *(opzionale)* — abilita l'inserimento diretto degli eventi; senza permesso viene usato `Intent.ACTION_INSERT`.

### Installazione da APK (avviso Play Protect / Impostazioni con restrizioni)
Poiché Aitap usa il **Servizio di Accessibilità**, Android può mostrare un avviso di sicurezza quando l'APK viene installato fuori dal Play Store:
1. **Consigliato:** installa da PC con `adb install -r Aitap-v1.0.0.apk` — il metodo via ADB evita il blocco di Play Protect.
2. Solo se installi l'APK direttamente sul telefono e **Google Play Protect** blocca l'installazione (ultima risorsa): apri il **Play Store** → icona del profilo → **Play Protect** → ingranaggio ⚙️ → disattiva temporaneamente **Analizza le app con Play Protect**, installa l'APK e poi riattivalo subito.
3. Se Android blocca l'attivazione dell'Accessibilità: vai in **Impostazioni → App → Aitap → menu ⋮ (in alto a destra) → Consenti impostazioni con restrizioni**, poi abilita il servizio in **Impostazioni → Accessibilità → Aitap**.

---

## 📁 Struttura del progetto

```text
app/src/main/java/com/aitap/
├── ai/
│   ├── engine/          # GeminiNanoEngine, LiteRtLmEngine, ByokApiEngine, LocalModelManager
│   ├── model/           # AiRequest, AiResponse, AiPromptBuilder, StructuredKeyValueParser
│   ├── usage/           # AiUsageTracker (statistiche locali d'uso)
│   └── web/             # WebSearchClient (verifica web opt-in)
├── data/
│   ├── datastore/       # SettingsDataStore
│   ├── repository/      # MindItemRepositoryImpl
│   └── room/            # AppDatabase, DAO, entità e converter
├── di/                  # AppContainer (DI manuale)
├── domain/
│   ├── reminder/        # Pianificazione e notifiche promemoria
│   └── usecase/         # Calendario, ricerca, comandi Mind Space, screenshot retention
├── services/
│   ├── accessibility/   # AitapAccessibilityService, overlay glow
│   └── doubletap/       # DoubleTapDetectorImpl, DoubleTapController, AiActionReceiver
├── ui/
│   ├── mindspace/       # MindSpaceScreen, ItemCard, PromptBar, FilterChips, DetailDialog
│   ├── onboarding/      # Presentazione e scelta assistente AI
│   ├── planner/         # CircleSelect, MultiItemSelection, EditAiResult, RetryAi
│   ├── qr/              # TransparentQrActivity, QrScannerEngine, QrContentParser
│   ├── screenshots/     # ScreenshotManagerActivity
│   ├── settings/        # SettingsActivity, AiUsageSection
│   └── theme/           # AitapTheme, Shape, Type, ExpressiveMotion, componenti
└── work/                # SemanticIndexWorker, WorkManagerUtil
```

---

## 🔒 Privacy & Sicurezza

- Nessun account obbligatorio e nessuna telemetria.
- Le chiavi API personali (BYOK) restano cifrate nel Keystore di Android.
- La ricerca web di conferma è **disattivata di default** (opt-in dalle Impostazioni).

---

## 📄 Licenza

Distribuito con licenza **MIT**. Vedi [LICENSE](LICENSE) per i dettagli.
