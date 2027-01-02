package com.aitap.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map

/**
 * Wrapper attorno a Preferences DataStore per le impostazioni utente di Aitap.
 *
 * Tutte le letture sono esposte come Flow (osservabili da ViewModel/Compose),
 * le scritture sono funzioni suspend che aggiornano il DataStore in modo
 * atomico e sicuro.
 *
 * Impostazioni gestite:
 * - Sensibilità doppio tap (0.0 - 1.0)
 * - Toggle conserva foto QR per debug
 * - Modalità calendario ("safe" default con conferma, "direct" inserimento diretto)
 * - Live Updates sperimentale (API promosse)
 * - Ricerca web opzionale per Gemini Nano (solo se non capisce un contenuto)
 * - Provider BYOK selezionato (la chiave API BYOK non viene più salvata qui: resta in
 *   EncryptedSharedPreferences; l'ex copia in chiaro è rimossa con removeLegacyPlaintextByokApiKey)
 * - Modalità del motore AI scelta nell'onboarding (Nano, locale, API, solo QR)
 * - Completamento della presentazione iniziale
 * - Stati permessi onboarding (Accessibilità, Camera, Notifiche, Calendario, Batteria)
 */
class SettingsDataStore(private val dataStore: DataStore<Preferences>) {

    companion object {
        /** Cascata storica: Gemini Nano se disponibile, altrimenti BYOK. */
        const val AI_MODE_AUTO = "auto"
        /** Solo Gemini Nano on-device. */
        const val AI_MODE_NANO = "nano"
        /** Solo LLM locale via server compatibile OpenAI (Ollama, LM Studio, ...). */
        const val AI_MODE_LOCAL = "local"
        /** Modello AI offline salvato in una cartella del telefono (.litertlm via LiteRT-LM). */
        const val AI_MODE_LOCAL_FILE = "local_file"
        /** Solo LLM via API cloud (Gemini, OpenAI, Anthropic, endpoint custom). */
        const val AI_MODE_API = "api"
        /** Nessuna AI: il doppio tap apre soltanto lo scanner QR/barcode. */
        const val AI_MODE_QR_ONLY = "qr_only"
    }

    // -----------------------------------------------------------------------
    // Chiavi DataStore (nomi univoci per evitare collisioni)
    // -----------------------------------------------------------------------

    private val KEY_DOUBLE_TAP_SENSITIVITY = floatPreferencesKey("double_tap_sensitivity")
    private val KEY_AI_MODE = stringPreferencesKey("ai_mode")
    private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
    private val KEY_DEBUG_QR_PHOTOS = booleanPreferencesKey("debug_qr_photos")
    private val KEY_CALENDAR_MODE = stringPreferencesKey("calendar_mode")
    private val KEY_LIVE_UPDATES_ENABLED = booleanPreferencesKey("live_updates_enabled")
    private val KEY_WEB_SEARCH_ENABLED = booleanPreferencesKey("web_search_enabled")
    private val KEY_BYOK_API_KEY = stringPreferencesKey("byok_api_key")
    private val KEY_BYOK_PROVIDER = stringPreferencesKey("byok_provider")
    private val KEY_BYOK_CUSTOM_ENDPOINT = stringPreferencesKey("byok_custom_endpoint")
    private val KEY_LOCAL_MODEL_PATH = stringPreferencesKey("local_model_path")
    private val KEY_LOCAL_MODEL_BACKEND = stringPreferencesKey("local_model_backend")
    private val KEY_ACCESSIBILITY_GRANTED = booleanPreferencesKey("accessibility_granted")
    private val KEY_CAMERA_GRANTED = booleanPreferencesKey("camera_granted")
    private val KEY_NOTIFICATIONS_GRANTED = booleanPreferencesKey("notifications_granted")
    private val KEY_CALENDAR_GRANTED = booleanPreferencesKey("calendar_granted")
    private val KEY_BATTERY_OPTIMIZATION_DISABLED = booleanPreferencesKey("battery_optimization_disabled")
    private val KEY_KEEP_SCREENSHOTS_AFTER_SAVE = booleanPreferencesKey("keep_screenshots_after_save")

    // -----------------------------------------------------------------------
    // Conservazione screenshot dopo il salvataggio
    // -----------------------------------------------------------------------

    /**
     * Se true, il PNG dello screenshot viene conservato in `files/screenshots`
     * anche dopo il salvataggio della nota nel Mind Space (gestione manuale
     * dalla schermata "Gestione screenshot").
     *
     * Default false: dopo il salvataggio il PNG viene eliminato e l'item
     * conserva tutti i contenuti testuali con `imagePath = null`. Fino alla
     * conferma dalla notifica lo screenshot resta comunque disponibile per
     * l'azione "Riprova".
     */
    val keepScreenshotsAfterSave: Flow<Boolean> =
        dataStore.data.map { it[KEY_KEEP_SCREENSHOTS_AFTER_SAVE] ?: false }

    suspend fun setKeepScreenshotsAfterSave(value: Boolean) {
        dataStore.edit { it[KEY_KEEP_SCREENSHOTS_AFTER_SAVE] = value }
    }

    // -----------------------------------------------------------------------
    // Doppio tap sul retro
    // -----------------------------------------------------------------------

    /** Sensibilità doppio tap (0.0 - 1.0, default 0.5). */
    val doubleTapSensitivity: Flow<Float> =
        dataStore.data.map { it[KEY_DOUBLE_TAP_SENSITIVITY] ?: 0.5f }

    suspend fun setDoubleTapSensitivity(value: Float) {
        dataStore.edit { it[KEY_DOUBLE_TAP_SENSITIVITY] = value }
    }

    // -----------------------------------------------------------------------
    // QR Scanner debug
    // -----------------------------------------------------------------------

    /** Se true, conserva gli scatti QR in una cartella dedicata dell'app. */
    val debugQrPhotos: Flow<Boolean> =
        dataStore.data.map { it[KEY_DEBUG_QR_PHOTOS] ?: false }

    suspend fun setDebugQrPhotos(value: Boolean) {
        dataStore.edit { it[KEY_DEBUG_QR_PHOTOS] = value }
    }

    // -----------------------------------------------------------------------
    // Calendario (Flusso B)
    // -----------------------------------------------------------------------

    /**
     * Modalità di inserimento evento calendario:
     * - "safe" (default): bottom-sheet M3 per conferma/modifica in 1 tap
     * - "direct": inserimento diretto tramite CalendarContract.Events
     */
    val calendarMode: Flow<String> =
        dataStore.data.map { it[KEY_CALENDAR_MODE] ?: "safe" }

    suspend fun setCalendarMode(value: String) {
        dataStore.edit { it[KEY_CALENDAR_MODE] = value }
    }

    // -----------------------------------------------------------------------
    // Live Updates sperimentale
    // -----------------------------------------------------------------------

    /** Abilita notifiche promosse (POST_PROMOTED_NOTIFICATIONS) come feedback alternativo. */
    val liveUpdatesEnabled: Flow<Boolean> =
        dataStore.data.map { it[KEY_LIVE_UPDATES_ENABLED] ?: false }

    suspend fun setLiveUpdatesEnabled(value: Boolean) {
        dataStore.edit { it[KEY_LIVE_UPDATES_ENABLED] = value }
    }

    // -----------------------------------------------------------------------
    // Ricerca web per Gemini Nano (opt-in)
    // -----------------------------------------------------------------------

    /**
     * Se true, Gemini Nano può chiedere una breve ricerca web quando non
     * riconosce il contenuto analizzato (logo, prodotto, sigla, luogo).
     * Disattivata di default: nessuna richiesta di rete senza consenso.
     */
    val webSearchEnabled: Flow<Boolean> =
        dataStore.data.map { it[KEY_WEB_SEARCH_ENABLED] ?: false }

    suspend fun setWebSearchEnabled(value: Boolean) {
        dataStore.edit { it[KEY_WEB_SEARCH_ENABLED] = value }
    }

    // -----------------------------------------------------------------------
    // Modalità motore AI e onboarding
    // -----------------------------------------------------------------------

    /**
     * Modalità del motore AI: [AI_MODE_AUTO] (default per installazioni
     * esistenti), [AI_MODE_NANO], [AI_MODE_LOCAL], [AI_MODE_API] o
     * [AI_MODE_QR_ONLY]. Viene scelta nella schermata finale della guida
     * iniziale e può essere cambiata dalle Impostazioni.
     */
    val aiMode: Flow<String> =
        dataStore.data.map { it[KEY_AI_MODE] ?: AI_MODE_AUTO }

    suspend fun setAiMode(value: String) {
        dataStore.edit { it[KEY_AI_MODE] = value }
    }

    /** True quando la presentazione iniziale è stata completata. */
    val onboardingCompleted: Flow<Boolean> =
        dataStore.data.map { it[KEY_ONBOARDING_COMPLETED] ?: false }

    suspend fun setOnboardingCompleted(value: Boolean) {
        dataStore.edit { it[KEY_ONBOARDING_COMPLETED] = value }
    }

    // -----------------------------------------------------------------------
    // AI Engine BYOK (chiave utente cifrata in EncryptedPreferences/Keystore)
    // -----------------------------------------------------------------------

    /** Copia legacy in chiaro della chiave API BYOK: non più letta dall'app, esposta solo per
     * rimuovere il valore salvato dalle versioni precedenti. La chiave live sta in
     * EncryptedSharedPreferences. */
    val byokApiKey: Flow<String?> =
        dataStore.data.map { it[KEY_BYOK_API_KEY] }

    suspend fun setByokApiKey(value: String?) {
        dataStore.edit {
            if (value == null) it.remove(KEY_BYOK_API_KEY) else it[KEY_BYOK_API_KEY] = value
        }
    }

    /** Rimuove la copia in chiaro della chiave BYOK salvata dalle versioni precedenti. */
    suspend fun removeLegacyPlaintextByokApiKey() {
        if (byokApiKey.firstOrNull() != null) setByokApiKey(null)
    }

    /** Provider selezionato per BYOK (es. "gemini", "openai", "anthropic", "custom"). */
    val byokProvider: Flow<String?> =
        dataStore.data.map { it[KEY_BYOK_PROVIDER] }

    suspend fun setByokProvider(value: String?) {
        dataStore.edit {
            if (value == null) it.remove(KEY_BYOK_PROVIDER) else it[KEY_BYOK_PROVIDER] = value
        }
    }

    /** Endpoint custom per provider "custom" (OpenAI-compatible). */
    val byokCustomEndpoint: Flow<String?> =
        dataStore.data.map { it[KEY_BYOK_CUSTOM_ENDPOINT] }

    suspend fun setByokCustomEndpoint(value: String?) {
        dataStore.edit {
            if (value == null) it.remove(KEY_BYOK_CUSTOM_ENDPOINT) else it[KEY_BYOK_CUSTOM_ENDPOINT] = value
        }
    }

    // -----------------------------------------------------------------------
    // Modello AI offline su file (.litertlm in cartella del telefono)
    // -----------------------------------------------------------------------

    /** Percorso assoluto del file `.litertlm` selezionato dall'utente. */
    val localModelPath: Flow<String?> =
        dataStore.data.map { it[KEY_LOCAL_MODEL_PATH] }

    suspend fun setLocalModelPath(value: String?) {
        dataStore.edit {
            if (value.isNullOrBlank()) it.remove(KEY_LOCAL_MODEL_PATH)
            else it[KEY_LOCAL_MODEL_PATH] = value
        }
    }

    /** Backend preferito per LiteRT-LM: "auto" (GPU con fallback CPU), "gpu" o "cpu". */
    val localModelBackend: Flow<String> =
        dataStore.data.map { it[KEY_LOCAL_MODEL_BACKEND] ?: "auto" }

    suspend fun setLocalModelBackend(value: String) {
        dataStore.edit { it[KEY_LOCAL_MODEL_BACKEND] = value }
    }

    // -----------------------------------------------------------------------
    // Stati permessi onboarding (M1)
    // -----------------------------------------------------------------------

    val accessibilityGranted: Flow<Boolean> =
        dataStore.data.map { it[KEY_ACCESSIBILITY_GRANTED] ?: false }

    suspend fun setAccessibilityGranted(value: Boolean) {
        dataStore.edit { it[KEY_ACCESSIBILITY_GRANTED] = value }
    }

    val cameraGranted: Flow<Boolean> =
        dataStore.data.map { it[KEY_CAMERA_GRANTED] ?: false }

    suspend fun setCameraGranted(value: Boolean) {
        dataStore.edit { it[KEY_CAMERA_GRANTED] = value }
    }

    val notificationsGranted: Flow<Boolean> =
        dataStore.data.map { it[KEY_NOTIFICATIONS_GRANTED] ?: false }

    suspend fun setNotificationsGranted(value: Boolean) {
        dataStore.edit { it[KEY_NOTIFICATIONS_GRANTED] = value }
    }

    val calendarGranted: Flow<Boolean> =
        dataStore.data.map { it[KEY_CALENDAR_GRANTED] ?: false }

    suspend fun setCalendarGranted(value: Boolean) {
        dataStore.edit { it[KEY_CALENDAR_GRANTED] = value }
    }

    val batteryOptimizationDisabled: Flow<Boolean> =
        dataStore.data.map { it[KEY_BATTERY_OPTIMIZATION_DISABLED] ?: false }

    suspend fun setBatteryOptimizationDisabled(value: Boolean) {
        dataStore.edit { it[KEY_BATTERY_OPTIMIZATION_DISABLED] = value }
    }
}
