package com.aitap.ai.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.aitap.ai.model.AiEvent
import com.aitap.ai.model.AiPromptBuilder
import com.aitap.ai.model.AiReminder
import com.aitap.ai.model.AiRequest
import com.aitap.ai.model.AiResponse
import com.aitap.ai.model.parseAiReminder
import com.aitap.ai.web.WebSearchClient
import com.aitap.di.AppContainer
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.ExperimentalGenAiApi
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.FunctionArgValue
import com.google.mlkit.genai.common.FunctionCall
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerateContentRequest
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import com.google.mlkit.genai.schema.tools.FunctionDeclaration
import com.google.mlkit.genai.schema.tools.FunctionSchema
import com.google.mlkit.genai.schema.tools.FunctionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Motore AI basato su **Gemini Nano on-device (multimodale)** tramite
 * **ML Kit GenAI Prompt API (`com.google.mlkit:genai-prompt`)** e AICore.
 *
 * Supporta input multimodale (Bitmap screenshot + testo prompt) tramite [ImagePart] e [TextPart].
 */
@OptIn(ExperimentalGenAiApi::class)
class GeminiNanoEngine(
    private val context: Context,
    /**
     * Politica opt-in per la ricerca web: letta dalle impostazioni al momento
     * dell'analisi. Iniettabile per i test.
     */
    private val webSearchPolicy: suspend () -> Boolean = {
        AppContainer.settingsDataStore.webSearchEnabled.first()
    }
) : AiEngine {

    private val lock = Any()
    private var model: GenerativeModel? = null

    /** Esito dettagliato del controllo di disponibilità su AICore. */
    data class StatusReport(
        val available: Boolean,
        val statusName: String,
        val detail: String
    )

    override val providerName: String = "Gemini Nano (on-device, AICore)"

    private fun getOrCreateModel(): GenerativeModel {
        return synchronized(lock) {
            model ?: Generation.getClient().also { model = it }
        }
    }

    /** Restituisce stato ed eventuale errore reale di AICore / Gemini Nano. */
    suspend fun checkStatusReport(): StatusReport = withContext(Dispatchers.IO) {
        try {
            val client = getOrCreateModel()
            val status = client.checkStatus()
            Timber.i("GeminiNanoEngine checkStatus=$status")
            when (status) {
                FeatureStatus.AVAILABLE -> StatusReport(
                    available = true,
                    statusName = "AVAILABLE",
                    detail = "Pronto sul dispositivo"
                )
                FeatureStatus.DOWNLOADABLE -> StatusReport(
                    available = true,
                    statusName = "DOWNLOADABLE",
                    detail = "Scaricabile tramite AICore (non ancora presente)"
                )
                FeatureStatus.DOWNLOADING -> StatusReport(
                    available = true,
                    statusName = "DOWNLOADING",
                    detail = "Download del modello in corso tramite AICore"
                )
                FeatureStatus.UNAVAILABLE -> StatusReport(
                    available = false,
                    statusName = "UNAVAILABLE",
                    detail = "AICore segnala Gemini Nano non supportato o non abilitato su questo dispositivo"
                )
                else -> StatusReport(
                    available = false,
                    statusName = "STATUS_$status",
                    detail = "Stato AICore sconosciuto ($status)"
                )
            }
        } catch (e: GenAiException) {
            Timber.w(e, "GeminiNanoEngine checkStatus GenAiException (errorCode=%d)", e.errorCode)
            val hint = when (e.errorCode) {
                30 -> " (BACKGROUND_USE_BLOCKED: Gemini Nano richiede l'app in primo piano)"
                606 -> " (FEATURE_NOT_FOUND: modello/manifest AICore mancante o dispositivo non abilitato)"
                else -> ""
            }
            StatusReport(
                available = false,
                statusName = "ERROR_${e.errorCode}",
                detail = "Errore AICore ${e.errorCode}: ${e.message ?: "sconosciuto"}$hint"
            )
        } catch (e: Throwable) {
            Timber.w(e, "GeminiNanoEngine checkStatus fallito")
            StatusReport(
                available = false,
                statusName = e.javaClass.simpleName,
                detail = "${e.javaClass.simpleName}: ${e.message ?: "errore sconosciuto"}"
            )
        }
    }

    override suspend fun isAvailable(): Boolean = checkStatusReport().available

    override suspend fun analyze(request: AiRequest): AiResponse = withContext(Dispatchers.IO) {
        try {
            val client = getOrCreateModel()
            val status = client.checkStatus()
            Timber.i("GeminiNanoEngine analyze status=$status")

            if (status == FeatureStatus.UNAVAILABLE) {
                return@withContext AiResponse(
                    success = false,
                    error = "Gemini Nano non disponibile su questo dispositivo"
                )
            }

            if (status == FeatureStatus.DOWNLOADABLE || status == FeatureStatus.DOWNLOADING) {
                Timber.i("GeminiNanoEngine: modello in download (status=$status), avvio downloadFeature")
                try {
                    client.download().collect { dlStatus ->
                        when (dlStatus) {
                            is DownloadStatus.DownloadStarted ->
                                Timber.i("Gemini Nano download avviato: %d bytes", dlStatus.bytesToDownload)
                            is DownloadStatus.DownloadProgress ->
                                Timber.d("Gemini Nano download: %d bytes", dlStatus.totalBytesDownloaded)
                            is DownloadStatus.DownloadCompleted ->
                                Timber.i("Gemini Nano download completato")
                            is DownloadStatus.DownloadFailed ->
                                Timber.w(dlStatus.e, "Gemini Nano download fallito")
                        }
                    }
                } catch (e: Exception) {
                    Timber.w(e, "Gemini Nano download non completato ora")
                    return@withContext AiResponse(
                        success = false,
                        error = "Modello Gemini Nano non ancora scaricato ($status)"
                    )
                }
            }

            val sourceBitmap = resolveBitmap(request)
            val bitmap = sourceBitmap?.let { scaleForNano(it, maxDim = 1536) }
            val webSearchEnabled = runCatching { webSearchPolicy() }.getOrDefault(false)
            val startMs = android.os.SystemClock.elapsedRealtime()

            // Richiesta libera (es. descrizione di un ritaglio o comando AI): nessuno schema da estrarre.
            if (request.freeform) {
                val instruction = AiPromptBuilder.buildFreeformInstruction(request)
                val freeformResp = try {
                    client.generateContent(buildRequest(bitmap, instruction, emptyList(), temp = 0.2f, maxTokens = 768))
                } catch (e: GenAiException) {
                    if (bitmap != null && maxOf(bitmap.width, bitmap.height) > 1024) {
                        val fallbackBmp = scaleForNano(bitmap, maxDim = 1024)
                        client.generateContent(buildRequest(fallbackBmp, instruction, emptyList(), temp = 0.2f, maxTokens = 768))
                    } else {
                        throw e
                    }
                }
                val freeformText = freeformResp.candidates.firstOrNull()?.text.orEmpty()
                val freeformParsed = if (freeformText.isNotBlank()) {
                    AiPromptBuilder.parseFreeformResponse(freeformText)
                } else {
                    AiResponse(success = false, error = "Risposta vuota da Gemini Nano")
                }
                writeDebugTrace(
                    bitmap = bitmap,
                    promptContext = request.prompt,
                    rawResponse = freeformText,
                    startMs = startMs,
                    status = if (freeformParsed.success) "OK_FREEFORM" else "EMPTY"
                )
                return@withContext freeformParsed
            }

            // Pipeline pura AI in 2 passaggi per evitare allucinazioni sui modelli compatti:
            // Step 1: trascrizione fedele del testo visibile dall'immagine (zero formato, temp=0).
            // Step 2: ragionamento olistico SOLO sul testo trascritto -> blocchi CHIAVE: valore.
            var transcribedText = ""
            if (bitmap != null) {
                val transcribeInstruction = AiPromptBuilder.buildTranscribeInstruction()
                val transcribeResp = try {
                    client.generateContent(buildRequest(bitmap, transcribeInstruction, emptyList(), temp = 0.0f, maxTokens = 768))
                } catch (e: GenAiException) {
                    if (maxOf(bitmap.width, bitmap.height) > 1024) {
                        val fallbackBmp = scaleForNano(bitmap, maxDim = 1024)
                        client.generateContent(buildRequest(fallbackBmp, transcribeInstruction, emptyList(), temp = 0.0f, maxTokens = 768))
                    } else {
                        throw e
                    }
                }
                transcribedText = transcribeResp.candidates.firstOrNull()?.text.orEmpty().trim()
            }

            val rawText: String
            val parsed: AiResponse
            val reasoningInstruction: String

            if (transcribedText.isNotBlank()) {
                // Step 2 text-only: massima attenzione sul contesto globale, niente distrazioni visive.
                reasoningInstruction = AiPromptBuilder.buildReasoningFromTextInstruction(
                    request = request,
                    transcribedText = transcribedText,
                    includeWebSearchRule = webSearchEnabled
                )
                val reasoningResp = client.generateContent(
                    buildRequest(bitmap = null, instruction = reasoningInstruction, tools = emptyList(), temp = 0.1f, maxTokens = 768)
                )
                rawText = reasoningResp.candidates.firstOrNull()?.text.orEmpty()
                parsed = if (rawText.isNotBlank()) parseResponse(rawText) else AiResponse(
                    success = false,
                    error = "Risposta vuota da Gemini Nano"
                )
            } else {
                // Fallback diretto multimodale se la trascrizione era vuota (es. immagine senza testo).
                reasoningInstruction = buildPromptInstruction(request, webSearchEnabled)
                val directResp = client.generateContent(
                    buildRequest(bitmap, reasoningInstruction, emptyList(), temp = 0.1f, maxTokens = 768)
                )
                rawText = directResp.candidates.firstOrNull()?.text.orEmpty()
                parsed = if (rawText.isNotBlank()) parseResponse(rawText) else AiResponse(
                    success = false,
                    error = "Risposta vuota da Gemini Nano"
                )
            }

            val finalResponse = if (webSearchEnabled && parsed.success && !parsed.lookupQuery.isNullOrBlank()) {
                verifyWithWebSearch(parsed, parsed.lookupQuery)
            } else {
                parsed
            }
            writeDebugTrace(
                bitmap = bitmap,
                promptContext = request.prompt + "\n---TRANSCRIBED---\n" + transcribedText.take(800),
                rawResponse = rawText,
                startMs = startMs,
                status = if (finalResponse.success) "OK" else "PARSE_ERR"
            )
            android.util.Log.i(
                "AitapAI",
                "GeminiNano 2-step (%dx%d, %dms): %s".format(
                    bitmap?.width ?: 0,
                    bitmap?.height ?: 0,
                    android.os.SystemClock.elapsedRealtime() - startMs,
                    rawText.take(600)
                )
            )
            finalResponse
        } catch (e: GenAiException) {
            Timber.w(e, "GeminiNanoEngine GenAiException (errorCode=${e.errorCode})")
            val hint = when (e.errorCode) {
                30 -> " (BACKGROUND_USE_BLOCKED: Gemini Nano richiede l'app in primo piano)"
                606 -> " (FEATURE_NOT_FOUND: modello/manifest AICore mancante)"
                else -> ""
            }
            AiResponse(
                success = false,
                error = "Gemini Nano errore (${e.errorCode}): ${e.message}$hint"
            )
        } catch (e: Throwable) {
            Timber.e(e, "GeminiNanoEngine analisi fallita")
            AiResponse(
                success = false,
                error = e.message ?: "Errore sconosciuto Gemini Nano"
            )
        }
    }

    private fun resolveBitmap(request: AiRequest): Bitmap? {
        request.imageBitmap?.let { return it }
        val b64 = request.imageBase64 ?: return null
        return try {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    private fun scaleForNano(bitmap: Bitmap, maxDim: Int = 1536): Bitmap {
        val soft = if (bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            bitmap
        }
        val w = soft.width
        val h = soft.height
        if (w <= maxDim && h <= maxDim) return soft
        val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
        return Bitmap.createScaledBitmap(
            soft,
            (w * scale).toInt().coerceAtLeast(1),
            (h * scale).toInt().coerceAtLeast(1),
            true
        )
    }

    private fun writeDebugTrace(
        bitmap: Bitmap?,
        promptContext: String,
        rawResponse: String,
        startMs: Long,
        status: String
    ) {
        runCatching {
            val elapsed = android.os.SystemClock.elapsedRealtime() - startMs
            val text = buildString {
                append("status=").append(status)
                append("\nelapsedMs=").append(elapsed)
                append("\nbitmap=").append(bitmap?.width ?: 0).append("x").append(bitmap?.height ?: 0)
                append("\ncontext=").append(promptContext)
                append("\nrawResponse=\n").append(rawResponse)
            }
            java.io.File(context.filesDir, "last_ai_debug.txt").writeText(text)
        }
    }

    private fun buildPromptInstruction(request: AiRequest, webSearchEnabled: Boolean): String {
        return AiPromptBuilder.buildInstruction(
            request = request,
            includeWebSearchRule = webSearchEnabled
        )
    }

    /**
     * Se è stata l'AI stessa a richiedere una verifica web tramite `LOOKUP`,
     * verifica strutturalmente che la query condivida almeno una parola
     * significativa (len >= 3) con il TITLE estratto (evita ricerche casuali se
     * il modello scrive frasi generiche come "Nessuna query necessaria") e poi
     * arricchisce la risposta con uno snippet pulito su una sola riga (max 110).
     */
    private suspend fun verifyWithWebSearch(response: AiResponse, query: String): AiResponse {
        val cleanQuery = query.trim()
        val queryWords = significantWords(cleanQuery)
        if (queryWords.isEmpty()) return response

        val savedTitles = buildList {
            response.memories.forEach { add(it.title) }
            response.parsedEvents.forEach { add(it.title) }
            response.allReminders.forEach { add(it.title) }
            response.extractedKeyInfo?.let { add(it) }
        }.filter { it.isNotBlank() }
        val titleWords = savedTitles.flatMap { significantWords(it) }.toSet()

        if (titleWords.isEmpty() || queryWords.intersect(titleWords).isEmpty()) {
            Timber.i("GeminiNanoEngine: ignoro LOOKUP '%s' non coerente coi titoli %s", cleanQuery, savedTitles)
            return response
        }

        val search = runCatching { WebSearchClient.briefSearch(cleanQuery, maxResults = 2) }.getOrNull()
            ?: return response
        val top = search.results.firstOrNull() ?: return response
        val cleanTitle = top.title.replace(Regex("\\s+"), " ").trim()
        val cleanSnippet = WebSearchClient.cleanSnippet(cleanTitle, top.snippet, maxLength = 110)
        val enrichedSummary = if (cleanSnippet.isNotBlank()) {
            "$cleanTitle: $cleanSnippet"
        } else {
            cleanTitle
        }
        val extraHighlight = "Verifica web (${search.source}): ${cleanSnippet.ifBlank { cleanTitle }.take(110)}"
        val updatedMemories = response.memories.mapIndexed { idx, mem ->
            if (idx == 0) mem.copy(
                summary = enrichedSummary,
                highlights = (listOf(extraHighlight) + mem.highlights).distinct().take(4)
            ) else mem
        }
        return response.copy(
            summary = enrichedSummary,
            highlights = (listOf(extraHighlight) + response.highlights).distinct().take(4),
            memories = updatedMemories
        )
    }

    private fun significantWords(text: String): Set<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 3 }
            .toSet()

    private fun parseResponse(rawText: String): AiResponse {
        return AiPromptBuilder.parseKeyValueResponse(rawText, "Gemini Nano")
    }

    /**
     * Costruisce la richiesta per Gemini Nano. Quando [tools] non è vuoto
     * abilita la modalità agentica (function calling) con i tool dichiarati.
     */
    private fun buildRequest(
        bitmap: Bitmap?,
        instruction: String,
        tools: List<FunctionDeclaration>,
        temp: Float = 0.1f,
        maxTokens: Int = 768
    ): GenerateContentRequest {
        val configure: GenerateContentRequest.Builder.() -> Unit = {
            temperature = temp
            maxOutputTokens = maxTokens
            if (tools.isNotEmpty()) {
                setTools(tools)
            }
        }
        return if (bitmap != null) {
            generateContentRequest(ImagePart(bitmap), TextPart(instruction), configure)
        } else {
            generateContentRequest(TextPart(instruction), configure)
        }
    }

    /** Estrae un argomento testuale da una chiamata di funzione del modello. */
    private fun functionArg(call: FunctionCall, key: String): String? {
        return when (val value = call.arguments[key]) {
            is FunctionArgValue.StringValue -> value.value
            is FunctionArgValue.IntValue -> value.value.toString()
            is FunctionArgValue.LongValue -> value.value.toString()
            is FunctionArgValue.DoubleValue -> value.value.toString()
            is FunctionArgValue.BoolValue -> value.value.toString()
            else -> null
        }
    }

    /** Converte gli argomenti della chiamata di funzione `create_reminder` in [AiReminder]. */
    private fun parseReminderFromFunctionCall(call: FunctionCall): AiReminder? {
        return runCatching {
            fun raw(key: String): String? = functionArg(call, key)
            val obj = JsonObject().apply {
                raw("actionRequired")?.let { addProperty("actionRequired", it) }
                raw("title")?.let { addProperty("title", it) }
                raw("dueIsoDateTime")?.let { addProperty("dueIsoDateTime", it) }
                raw("remindIsoDateTime")?.let { addProperty("remindIsoDateTime", it) }
                raw("remindBeforeMinutes")?.let { addProperty("remindBeforeMinutes", it) }
                raw("reason")?.let { addProperty("reason", it) }
                raw("confidence")?.let { addProperty("confidence", it) }
            }
            val parsed = parseAiReminder(obj)
            if (parsed == null || !parsed.actionRequired) {
                // Se il tool è stato chiamato ma actionRequired manca, l'invocazione
                // stessa implica che il modello ha rilevato un'azione richiesta.
                parsed?.copy(actionRequired = true)
            } else {
                parsed
            }
        }.getOrNull()
    }

    /**
     * Estrae il primo oggetto JSON dalla risposta grezza del modello,
     * rimuovendo eventuali fence markdown e testo introduttivo/di chiusura.
     */
    private fun extractJsonObject(rawText: String): String {
        val withoutFences = rawText
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = withoutFences.indexOf('{')
        val end = withoutFences.lastIndexOf('}')
        return if (start >= 0 && end > start) {
            withoutFences.substring(start, end + 1)
        } else {
            withoutFences
        }
    }

    private companion object {
        const val REMINDER_FUNCTION_NAME = "create_reminder"
        const val WEB_SEARCH_FUNCTION_NAME = "web_search"

        val WEB_SEARCH_TOOL = FunctionDeclaration(
            name = WEB_SEARCH_FUNCTION_NAME,
            description = "Esegue una breve ricerca web SOLO quando non riesci a capire " +
                "cosa sia il contenuto dello schermo (logo, prodotto, sigla, persona o " +
                "luogo poco noto) e una ricerca può confermarlo. Dopo il risultato " +
                "completa l'analisi nel formato richiesto.",
            parameters = FunctionSchema(
                type = FunctionType.OBJECT,
                properties = mapOf(
                    "query" to FunctionSchema(
                        type = FunctionType.STRING,
                        description = "Query di ricerca breve (max 8 parole), solo gli " +
                            "indizi visibili senza dati personali"
                    )
                ),
                required = listOf("query")
            )
        )

        val REMINDER_TOOL = FunctionDeclaration(
            REMINDER_FUNCTION_NAME,
            "Registra un promemoria quando dallo schermo emerge che l'utente deve " +
                "fare qualcosa (pagare, rinnovare, inviare, consegnare, firmare, " +
                "prenotare, chiamare, ritirare, rispondere) con una scadenza o un " +
                "momento entro cui farlo. Argomenti: actionRequired (boolean), " +
                "title (string, azione breve e concreta), dueIsoDateTime (string " +
                "ISO 8601 'yyyy-MM-ddTHH:mm:ss' oppure null), remindBeforeMinutes " +
                "(integer, minuti di anticipo), reason (string), confidence (0-1)."
        )
    }
}
