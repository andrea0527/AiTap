package com.aitap.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.aitap.ai.engine.AiEngine
import com.aitap.ai.engine.ByokApiEngine
import com.aitap.ai.engine.GeminiNanoEngine
import com.aitap.ai.engine.LiteRtLmEngine
import com.aitap.ai.model.AiRequest
import com.aitap.ai.model.AiResponse
import com.aitap.ai.usage.AiUsageTracker
import com.aitap.data.datastore.SettingsDataStore
import com.aitap.data.repository.MindItemRepositoryImpl
import com.aitap.data.room.AppDatabase
import com.aitap.domain.repository.MindItemRepository
import com.aitap.domain.usecase.MindSpaceCommandProcessor
import com.aitap.domain.usecase.SearchMindItemsUseCase
import com.aitap.domain.usecase.SearchMindItemsUseCaseImpl
import com.aitap.services.accessibility.LiveUpdatesHelper
import com.aitap.services.accessibility.OverlayWindowManager
import com.aitap.services.doubletap.DoubleTapController
import com.aitap.services.doubletap.DoubleTapDetector
import com.aitap.services.doubletap.DoubleTapDetectorImpl
import kotlinx.coroutines.flow.first
import timber.log.Timber

/**
 * Motori AI che possono essere interrogati in base alla modalità scelta
 * dall'utente nella guida iniziale (o nelle Impostazioni).
 */
enum class AiBackend {
    /** Gemini Nano multimodale on-device (AICore). */
    GEMINI_NANO,
    /** Modello AI offline salvato in una cartella del telefono (.litertlm via LiteRT-LM). */
    LOCAL_MODEL_FILE,
    /** LLM locale via server compatibile OpenAI (Ollama, LM Studio, ...). */
    LOCAL_LLM,
    /** LLM cloud via chiave API (Gemini, OpenAI, Anthropic, custom). */
    CLOUD_API
}

private val Context.aitapPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "aitap_settings"
)

/**
 * Container di Dependency Injection manuale per Aitap.
 */
object AppContainer {

    private lateinit var applicationContext: Context

    fun init(context: Context) {
        if (!::applicationContext.isInitialized) {
            applicationContext = context.applicationContext
            AiUsageTracker.init(applicationContext)
        }
    }

    val appDatabase: AppDatabase by lazy {
        AppDatabase.getDatabase(applicationContext)
    }

    /** Contesto applicativo per pianificazione promemoria e sincronizzazioni. */
    val appContext: Context get() = applicationContext

    val settingsDataStore: SettingsDataStore by lazy {
        SettingsDataStore(applicationContext.aitapPreferencesDataStore)
    }

    val mindItemRepository: MindItemRepository by lazy {
        MindItemRepositoryImpl(
            mindItemDao = appDatabase.mindItemDao(),
            tagDao = appDatabase.tagDao(),
            collectionDao = appDatabase.collectionDao()
        )
    }

    /**
     * Mini-orchestratore condiviso del Mind Space (stack di undo in memoria
     * unico tra le schermate della stessa sessione).
     */
    val mindSpaceCommandProcessor: MindSpaceCommandProcessor by lazy {
        MindSpaceCommandProcessor(
            repository = mindItemRepository,
            aiEngineProvider = { aiEngine },
            smallModelActiveProvider = { activeBackends().contains(AiBackend.GEMINI_NANO) }
        )
    }

    /** Ricerca ibrida: full-text locale + espansione semantica su invio. */
    val searchMindItemsUseCase: SearchMindItemsUseCase by lazy {
        SearchMindItemsUseCaseImpl(
            repository = mindItemRepository,
            aiEngineProvider = { aiEngine }
        )
    }

    val doubleTapDetector: DoubleTapDetector by lazy {
        DoubleTapDetectorImpl(
            context = applicationContext,
            settingsDataStore = settingsDataStore
        )
    }

    val geminiNanoEngine: GeminiNanoEngine by lazy {
        GeminiNanoEngine(applicationContext)
    }

    val liteRtLmEngine: LiteRtLmEngine by lazy {
        LiteRtLmEngine(applicationContext)
    }

    val byokApiEngine: ByokApiEngine by lazy {
        ByokApiEngine(applicationContext)
    }

    val doubleTapController: DoubleTapController by lazy {
        DoubleTapController(applicationContext)
    }

    /**
     * Backend AI utilizzabili in base alla modalità scelta dall'utente:
     * - auto: cascata Gemini Nano -> modello su file -> BYOK
     * - nano: solo Gemini Nano
     * - local_file: solo modello `.litertlm` salvato sul telefono
     * - local: solo BYOK configurato come server locale
     * - api: solo BYOK configurato come provider cloud
     * - qr_only: nessun backend (solo scanner QR/barcode)
     */
    suspend fun activeBackends(): List<AiBackend> {
        return when (settingsDataStore.aiMode.first()) {
            SettingsDataStore.AI_MODE_QR_ONLY -> emptyList()
            SettingsDataStore.AI_MODE_NANO -> listOf(AiBackend.GEMINI_NANO)
            SettingsDataStore.AI_MODE_LOCAL_FILE -> listOf(AiBackend.LOCAL_MODEL_FILE)
            SettingsDataStore.AI_MODE_LOCAL ->
                if (byokApiEngine.getConfig().provider == "local") {
                    listOf(AiBackend.LOCAL_LLM)
                } else {
                    emptyList()
                }
            SettingsDataStore.AI_MODE_API ->
                if (byokApiEngine.getConfig().provider != "local") {
                    listOf(AiBackend.CLOUD_API)
                } else {
                    emptyList()
                }
            else -> listOf(
                AiBackend.GEMINI_NANO,
                AiBackend.LOCAL_MODEL_FILE,
                AiBackend.LOCAL_LLM,
                AiBackend.CLOUD_API
            )
        }
    }

    /** True quando l'utente ha scelto di usare Aitap senza alcuna AI. */
    suspend fun isQrOnlyMode(): Boolean =
        settingsDataStore.aiMode.first() == SettingsDataStore.AI_MODE_QR_ONLY

    /**
     * True se il backend AI attualmente attivo richiede che l'app resti in primo
     * piano durante l'inferenza (Gemini Nano / AICore blocca il background con
     * errore 30). `LiteRT-LM` e `BYOK` girano liberamente in background.
     */
    suspend fun requiresForegroundForActiveAi(): Boolean =
        activeBackends().contains(AiBackend.GEMINI_NANO)

    /**
     * Motore AI che rispetta la modalità scelta nella guida iniziale:
     * - auto: cascata Gemini Nano -> modello su file -> BYOK
     * - nano / local_file / local / api: usa solo il motore selezionato
     * - qr_only: nessuna AI disponibile
     */
    val aiEngine: AiEngine by lazy {
        object : AiEngine {
            override val providerName: String = "SmartAiEngine (modalità scelta dall'utente)"

            override suspend fun isAvailable(): Boolean {
                return activeBackends().any { backend ->
                    when (backend) {
                        AiBackend.GEMINI_NANO -> geminiNanoEngine.isAvailable()
                        AiBackend.LOCAL_MODEL_FILE -> liteRtLmEngine.isAvailable()
                        AiBackend.LOCAL_LLM, AiBackend.CLOUD_API -> byokApiEngine.isAvailable()
                    }
                }
            }

            override suspend fun analyze(request: AiRequest): AiResponse {
                val backends = activeBackends()
                if (backends.isEmpty()) {
                    val qrOnly = isQrOnlyMode()
                    return AiResponse(
                        success = false,
                        error = if (qrOnly) {
                            "Modalità Solo QR attiva: nessun motore AI configurato"
                        } else {
                            "Nessun motore AI disponibile per la modalità selezionata. Configuralo nelle Impostazioni."
                        }
                    )
                }

                val errors = mutableListOf<String>()
                for (backend in backends) {
                    when (backend) {
                        AiBackend.GEMINI_NANO -> {
                            val status = geminiNanoEngine.checkStatusReport()
                            if (!status.available) {
                                errors.add("Gemini Nano: ${status.detail}")
                                continue
                            }
                            val nanoResult = AiUsageTracker.track(AiUsageTracker.ENGINE_GEMINI_NANO, request) {
                                geminiNanoEngine.analyze(request)
                            }
                            if (nanoResult.success) return nanoResult
                            val err = nanoResult.error ?: "errore sconosciuto"
                            Timber.w("GeminiNanoEngine fallito (%s)", err)
                            errors.add("Gemini Nano: $err")
                        }
                        AiBackend.LOCAL_MODEL_FILE -> {
                            val status = liteRtLmEngine.checkStatusReport()
                            if (!status.available) {
                                errors.add("Modello su file: ${status.detail}")
                                continue
                            }
                            val localResult = AiUsageTracker.track(AiUsageTracker.ENGINE_LOCAL_MODEL, request) {
                                liteRtLmEngine.analyze(request)
                            }
                            if (localResult.success) return localResult
                            val err = localResult.error ?: "errore sconosciuto"
                            Timber.w("LiteRtLmEngine fallito (%s)", err)
                            errors.add("Modello su file: $err")
                        }
                        AiBackend.LOCAL_LLM, AiBackend.CLOUD_API -> {
                            val cfg = runCatching { byokApiEngine.getConfig() }.getOrNull()
                            val matchesBackend = when (backend) {
                                AiBackend.LOCAL_LLM -> cfg?.provider == "local"
                                AiBackend.CLOUD_API -> cfg?.provider != "local"
                                else -> true
                            }
                            if (!matchesBackend || !byokApiEngine.isAvailable()) continue
                            val byokResult = AiUsageTracker.track(AiUsageTracker.ENGINE_BYOK, request) {
                                byokApiEngine.analyze(request)
                            }
                            if (byokResult.success) return byokResult
                            val err = byokResult.error ?: "errore sconosciuto"
                            Timber.w("ByokApiEngine fallito (%s)", err)
                            errors.add("BYOK: $err")
                        }
                    }
                }

                return AiResponse(
                    success = false,
                    error = errors.joinToString(" | ")
                        .ifBlank { "Nessun motore AI disponibile. Configura un assistente nelle Impostazioni." }
                )
            }
        }
    }

    val overlayWindowManager: OverlayWindowManager by lazy {
        OverlayWindowManager(applicationContext)
    }

    val liveUpdatesHelper: LiveUpdatesHelper by lazy {
        LiveUpdatesHelper(applicationContext)
    }
}
