package com.aitap.ai.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.aitap.ai.model.AiPromptBuilder
import com.aitap.ai.model.AiRequest
import com.aitap.ai.model.AiResponse
import com.aitap.di.AppContainer
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Motore AI completamente offline basato su **LiteRT-LM (`litertlm-android`)**.
 *
 * Carica un file `.litertlm` (es. Gemma 3n / Gemma 4 multimodale da
 * `litert-community` su Hugging Face) messo dall'utente nella cartella
 * `Android/data/com.aitap/files/models/` oppure importato da qualsiasi
 * cartella tramite il selettore di sistema.
 */
class LiteRtLmEngine(
    private val context: Context
) : AiEngine {

    /** Esito dettagliato dello stato del modello su file. */
    data class StatusReport(
        val available: Boolean,
        val modelPath: String?,
        val modelName: String?,
        val detail: String
    )

    override val providerName: String = "Modello locale su file (LiteRT-LM)"

    private val mutex = Mutex()
    private var loadedEngine: Engine? = null
    private var loadedPath: String? = null
    private var loadedBackendKey: String? = null
    private var loadedVisionEnabled: Boolean = false

    suspend fun checkStatusReport(): StatusReport = withContext(Dispatchers.IO) {
        val configured = runCatching { AppContainer.settingsDataStore.localModelPath.first() }.getOrNull()
        val resolved = LocalModelManager.resolveModelPath(context, configured)
        if (resolved == null) {
            return@withContext StatusReport(
                available = false,
                modelPath = null,
                modelName = null,
                detail = "Nessun file .litertlm trovato. Copialo in ${LocalModelManager.displayFolderPath(context)} o importalo."
            )
        }
        val file = File(resolved)
        val backendPref = runCatching { AppContainer.settingsDataStore.localModelBackend.first() }.getOrDefault("auto")
        StatusReport(
            available = true,
            modelPath = file.absolutePath,
            modelName = file.name,
            detail = "${file.name} (${LocalModelManager.formatSize(file.length())}) · backend: ${backendPref.uppercase()}"
        )
    }

    override suspend fun isAvailable(): Boolean = checkStatusReport().available

    override suspend fun analyze(request: AiRequest): AiResponse = withContext(Dispatchers.IO) {
        val status = checkStatusReport()
        val modelPath = status.modelPath ?: return@withContext AiResponse(
            success = false,
            error = status.detail
        )
        val backendPref = runCatching { AppContainer.settingsDataStore.localModelBackend.first() }.getOrDefault("auto")

        mutex.withLock {
            try {
                val engine = ensureEngineLocked(modelPath, backendPref)
                val instruction = if (request.freeform) {
                    AiPromptBuilder.buildFreeformInstruction(request)
                } else {
                    buildPromptInstruction(request)
                }
                val imageBytes = if (loadedVisionEnabled) encodeImageBytes(request) else null

                val contents = if (imageBytes != null) {
                    Contents.of(
                        Content.ImageBytes(imageBytes),
                        Content.Text(instruction)
                    )
                } else {
                    Contents.of(instruction)
                }

                val config = ConversationConfig(
                    samplerConfig = SamplerConfig(
                        topK = 40,
                        topP = 0.9,
                        temperature = 0.2,
                        seed = 0
                    )
                )

                val rawText = engine.createConversation(config).use { conversation ->
                    val message = conversation.sendMessage(contents)
                    message.contents.contents
                        .filterIsInstance<Content.Text>()
                        .joinToString("") { it.text }
                        .ifBlank { message.toString() }
                }

                if (rawText.isBlank()) {
                    return@withLock AiResponse(
                        success = false,
                        error = "Risposta vuota dal modello locale (${File(modelPath).name})"
                    )
                }

                Timber.i("LiteRtLmEngine risposta (%d chars, vision=%s): %s", rawText.length, imageBytes != null, rawText.take(240))
                val parsed = if (request.freeform) {
                    AiPromptBuilder.parseFreeformResponse(rawText)
                } else {
                    parseResponse(rawText)
                }
                if (!parsed.success && !request.freeform && !loadedVisionEnabled && (request.imageBitmap != null || request.imageBase64 != null)) {
                    parsed.copy(
                        error = "Il modello ${File(modelPath).name} non supporta le immagini o non ha restituito un formato valido"
                    )
                } else {
                    parsed
                }
            } catch (e: Throwable) {
                Timber.e(e, "LiteRtLmEngine errore durante l'analisi")
                closeEngineLocked()
                AiResponse(
                    success = false,
                    error = "Errore modello locale (${File(modelPath).name}): ${e.message ?: e.javaClass.simpleName}"
                )
            }
        }
    }

    /** Rilascia eventuali risorse native quando il modello cambia o viene eliminato. */
    suspend fun release() = mutex.withLock {
        closeEngineLocked()
    }

    private fun ensureEngineLocked(modelPath: String, backendPref: String): Engine {
        val existing = loadedEngine
        if (existing != null && existing.isInitialized() && loadedPath == modelPath && loadedBackendKey == backendPref) {
            return existing
        }
        closeEngineLocked()

        val candidates = when (backendPref) {
            "gpu" -> listOf(Backend.GPU())
            "cpu" -> listOf(Backend.CPU())
            else -> listOf(Backend.GPU(), Backend.CPU())
        }

        val cacheDir = File(context.cacheDir, "litertlm").apply { mkdirs() }.absolutePath
        var lastError: Throwable? = null

        for (backend in candidates) {
            // 1. Prima prova con visionBackend attivo (modelli multimodali)
            try {
                val cfg = EngineConfig(
                    modelPath = modelPath,
                    backend = backend,
                    visionBackend = backend,
                    maxNumTokens = 2048,
                    maxNumImages = 1,
                    cacheDir = cacheDir
                )
                val engine = Engine(cfg)
                engine.initialize()
                loadedEngine = engine
                loadedPath = modelPath
                loadedBackendKey = backendPref
                loadedVisionEnabled = true
                Timber.i("LiteRtLmEngine inizializzato con vision (%s) su %s", backend.name, modelPath)
                return engine
            } catch (e: Throwable) {
                lastError = e
                Timber.w(e, "LiteRtLmEngine init con vision (%s) fallito, provo solo testo", backend.name)
            }

            // 2. Se il modello è solo testo o il vision encoder non è compatibile con il backend
            try {
                val cfg = EngineConfig(
                    modelPath = modelPath,
                    backend = backend,
                    maxNumTokens = 2048,
                    cacheDir = cacheDir
                )
                val engine = Engine(cfg)
                engine.initialize()
                loadedEngine = engine
                loadedPath = modelPath
                loadedBackendKey = backendPref
                loadedVisionEnabled = false
                Timber.i("LiteRtLmEngine inizializzato solo testo (%s) su %s", backend.name, modelPath)
                return engine
            } catch (e: Throwable) {
                lastError = e
                Timber.w(e, "LiteRtLmEngine init (%s) fallito", backend.name)
            }
        }

        throw lastError ?: IllegalStateException("Impossibile inizializzare il modello locale $modelPath")
    }

    private fun closeEngineLocked() {
        runCatching { loadedEngine?.close() }
        loadedEngine = null
        loadedPath = null
        loadedBackendKey = null
        loadedVisionEnabled = false
    }

    private fun encodeImageBytes(request: AiRequest): ByteArray? {
        return runCatching {
            val source = request.imageBitmap ?: request.imageBase64?.let { encoded ->
                val raw = Base64.decode(encoded, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(raw, 0, raw.size)
            } ?: return@runCatching null

            val soft = if (source.config == Bitmap.Config.HARDWARE) {
                source.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                source
            }
            val maxDim = 896
            val scaled = if (soft.width <= maxDim && soft.height <= maxDim) {
                soft
            } else {
                val scale = maxDim.toFloat() / maxOf(soft.width, soft.height).toFloat()
                Bitmap.createScaledBitmap(
                    soft,
                    (soft.width * scale).toInt().coerceAtLeast(1),
                    (soft.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            }
            try {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
                out.toByteArray()
            } finally {
                if (scaled !== soft) scaled.recycle()
                if (soft !== source) soft.recycle()
            }
        }.onFailure { Timber.w(it, "LiteRtLmEngine: codifica immagine fallita") }.getOrNull()
    }

    private fun buildPromptInstruction(request: AiRequest): String {
        return AiPromptBuilder.buildInstruction(request, includeWebSearchRule = false)
    }

    private fun parseResponse(rawText: String): AiResponse {
        return AiPromptBuilder.parseKeyValueResponse(rawText, "Modello locale")
    }
}
