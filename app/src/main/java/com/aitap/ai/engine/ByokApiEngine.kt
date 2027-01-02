package com.aitap.ai.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import com.aitap.ai.model.AiPromptBuilder
import com.aitap.ai.model.AiRequest
import com.aitap.ai.model.AiResponse
import com.aitap.di.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import kotlin.coroutines.resume

/**
 * Motore AI **BYOK (Bring Your Own Key)**.
 *
 * Consente all'utente di inserire la propria chiave API (archiviata cifrata
 * in [EncryptedSharedPreferences] / Android Keystore) e scegliere il provider:
 * - Gemini API (cloud)
 * - OpenAI
 * - Anthropic
 * - Endpoint custom compatibile OpenAI
 *
 * La chiave non lascia mai il dispositivo in chiaro: viene cifrata con
 * una master key generata e custodita dal Keystore di Android.
 *
 * Annotazione Hilt: fornito da [com.aitap.di.AiModule].
 */
class ByokApiEngine(
    private val context: Context
) : AiEngine {

    override val providerName: String = "BYOK API Key"

    private val prefs by lazy {
        val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
        EncryptedSharedPreferences.create(
            "aitap_byok_prefs",
            masterKeyAlias,
            context,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    override suspend fun isAvailable(): Boolean {
        val provider = prefs.getString("byok_provider", null)
        val apiKey = prefs.getString("byok_api_key", null)
        val endpoint = prefs.getString("byok_custom_endpoint", null)
        return when (provider) {
            null, "" -> false
            // Un server locale (Ollama, LM Studio, llama.cpp) in genere non
            // richiede chiave API: basta l'indirizzo.
            "local" -> !endpoint.isNullOrBlank()
            else -> !apiKey.isNullOrBlank()
        }
    }

    override suspend fun analyze(request: AiRequest): AiResponse {
        return suspendCancellableCoroutine { continuation ->
            val provider = prefs.getString("byok_provider", null) ?: "custom"
            val apiKey = prefs.getString("byok_api_key", null).orEmpty().trim()
            val customEndpoint = prefs.getString("byok_custom_endpoint", null).orEmpty().trim()

            if (provider == "local") {
                if (customEndpoint.isBlank()) {
                    continuation.resume(AiResponse(
                        success = false,
                        error = "Endpoint del server locale non configurato"
                    ))
                    return@suspendCancellableCoroutine
                }
            } else if (apiKey.isBlank()) {
                continuation.resume(AiResponse(
                    success = false,
                    error = "Chiave API BYOK non configurata"
                ))
                return@suspendCancellableCoroutine
            }

            val endpoint = buildEndpoint(provider)
            val headers = buildHeaders(provider, apiKey)
            val body = buildRequestBody(provider, request)

            var connection: HttpURLConnection? = null
            try {
                val url = URL(endpoint)
                connection = url.openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.connectTimeout = 15000
                connection.readTimeout = 30000
                headers.forEach { (k, v) -> connection.addRequestProperty(k, v) }

                connection.outputStream.use { os: OutputStream ->
                    os.write(body.toByteArray(StandardCharsets.UTF_8))
                }

                val responseCode = connection.responseCode
                val responseBody = readResponseBody(connection, responseCode)

                if (responseCode in 200..299) {
                    continuation.resume(parseProviderResponse(provider, responseBody, request.freeform))
                } else {
                    continuation.resume(AiResponse(
                        success = false,
                        error = "HTTP $responseCode: $responseBody"
                    ))
                }
            } catch (e: Exception) {
                Timber.e(e, "BYOK API Engine errore")
                continuation.resume(AiResponse(
                    success = false,
                    error = e.message ?: "Errore sconosciuto BYOK"
                ))
            } finally {
                connection?.disconnect()
            }
        }
    }

    // -----------------------------------------------------------------------
    // Costruzione richiesta per provider
    // -----------------------------------------------------------------------

    private fun buildEndpoint(provider: String): String {
        return when (provider) {
            "gemini" -> {
                val model = resolveModel("gemini")
                "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
            }
            "openai" -> "https://api.openai.com/v1/chat/completions"
            "anthropic" -> "https://api.anthropic.com/v1/messages"
            "local" -> prefs.getString("byok_custom_endpoint", "").orEmpty().trim()
            else -> prefs.getString("byok_custom_endpoint", "").takeIf { !it.isNullOrBlank() }
                ?: "https://api.example.com/v1/chat/completions"
        }
    }

    private fun buildHeaders(provider: String, apiKey: String): Map<String, String> {
        return when (provider) {
            "gemini" -> mapOf(
                "Content-Type" to "application/json",
                "X-goog-api-key" to apiKey
            )
            "openai", "custom" -> mapOf(
                "Content-Type" to "application/json",
                "Authorization" to "Bearer $apiKey"
            )
            "local" -> buildMap {
                put("Content-Type", "application/json")
                if (apiKey.isNotBlank()) put("Authorization", "Bearer $apiKey")
            }
            "anthropic" -> mapOf(
                "Content-Type" to "application/json",
                "x-api-key" to apiKey,
                "anthropic-version" to "2023-06-01"
            )
            else -> mapOf("Content-Type" to "application/json", "Authorization" to "Bearer $apiKey")
        }
    }

    /** Modello da usare nella richiesta: quello configurato o un default multimodale per provider. */
    private fun resolveModel(provider: String): String {
        val configured = prefs.getString("byok_model", null)?.trim()
        if (!configured.isNullOrEmpty()) return configured
        return when (provider) {
            "gemini" -> "gemini-2.5-flash"
            "anthropic" -> "claude-haiku-4-5-20251001"
            "local" -> "llama3.2-vision"
            "openai", "custom" -> "gpt-4o-mini"
            else -> "gpt-4o-mini"
        }
    }

    private fun buildRequestBody(provider: String, request: AiRequest): String {
        val systemPrompt = if (request.freeform) {
            AiPromptBuilder.buildFreeformInstruction(request)
        } else {
            AiPromptBuilder.buildJsonInstruction(request, includeWebSearchRule = false)
        }

        // Input multimodale: senza OCR locale l'immagine dello schermo va inviata al modello.
        val imageB64 = encodeImageForUpload(request)

        return when (provider) {
            "openai", "custom", "local" -> {
                val userContent = if (imageB64 != null) {
                    """[{"type":"text","text":"${escapeJson(request.prompt)}"},{"type":"image_url","image_url":{"url":"data:image/jpeg;base64,$imageB64"}}]"""
                } else {
                    "\"${escapeJson(request.prompt)}\""
                }
                // I server locali non supportano tutti response_format:
                // per "local" ci si affida alle istruzioni nel system prompt.
                val responseFormat = if (provider == "local") {
                    ""
                } else {
                    """,
                      "response_format": {"type": "json_object"}"""
                }
                val model = escapeJson(resolveModel(provider))
                """
                    {
                      "model": "$model",
                      "messages": [
                        {"role": "system", "content": "${escapeJson(systemPrompt)}"},
                        {"role": "user", "content": $userContent}
                      ],
                      "temperature": 0.2$responseFormat
                    }
                """.trimIndent()
            }

            "gemini" -> {
                val parts = buildString {
                    append("""{"text":"${escapeJson(systemPrompt + " Prompt: " + request.prompt)}"}""")
                    if (imageB64 != null) {
                        append(""",{"inline_data":{"mime_type":"image/jpeg","data":"$imageB64"}}""")
                    }
                }
                """
                    {
                      "contents": [
                        {"parts": [$parts]}
                      ],
                      "generationConfig": {"temperature": 0.2}
                    }
                """.trimIndent()
            }

            "anthropic" -> {
                val userContent = if (imageB64 != null) {
                    """[{"type":"text","text":"${escapeJson(request.prompt)}"},{"type":"image","source":{"type":"base64","media_type":"image/jpeg","data":"$imageB64"}}]"""
                } else {
                    "\"${escapeJson(request.prompt)}\""
                }
                val model = escapeJson(resolveModel("anthropic"))
                """
                    {
                      "model": "$model",
                      "max_tokens": 1000,
                      "temperature": 0.2,
                      "system": "${escapeJson(systemPrompt)}",
                      "messages": [{"role": "user", "content": $userContent}]
                    }
                """.trimIndent()
            }

            else -> "{}"
        }
    }

    /** Codifica l'immagine della richiesta in JPEG Base64 (max 1024px lato lungo). */
    private fun encodeImageForUpload(request: AiRequest): String? {
        return runCatching {
            val source = request.imageBitmap ?: request.imageBase64?.let { encoded ->
                runCatching {
                    val bytes = Base64.decode(encoded, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
            }
            if (source == null) return@runCatching null
            val soft = if (source.config == Bitmap.Config.HARDWARE) {
                source.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                source
            }
            val maxDim = 1024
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
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            } finally {
                if (scaled !== soft) scaled.recycle()
                if (soft !== source) soft.recycle()
            }
        }.onFailure { Timber.w(it, "BYOK: codifica immagine fallita") }.getOrNull()
    }

    private fun parseProviderResponse(provider: String, rawJson: String, freeform: Boolean = false): AiResponse {
        // Estrarre il campo "content" / "text" a seconda del provider, poi parsare la risposta interna
        val contentText = when (provider) {
            "openai", "custom", "local" -> extractJsonField(rawJson, "choices[0].message.content")
            "gemini" -> extractJsonField(rawJson, "candidates[0].content.parts[0].text")
            "anthropic" -> extractJsonField(rawJson, "content[0].text")
            else -> rawJson
        }

        if (freeform) {
            val parsed = AiPromptBuilder.parseFreeformResponse(contentText)
            return if (parsed.success) parsed else parsed.copy(rawJson = rawJson)
        }
        val parsed = AiPromptBuilder.parseResponse(contentText, "BYOK ($provider)")
        return if (parsed.success) parsed else parsed.copy(rawJson = rawJson)
    }

    /**
     * Configurazione BYOK letta/scritta in modo coerente tra la schermata
     * Impostazioni e il motore, custodita cifrata in
     * EncryptedSharedPreferences (Android Keystore) e specchiata su
     * SettingsDataStore per tenere allineati i flow delle impostazioni.
     */
    data class ByokConfig(
        val provider: String,
        val apiKey: String,
        val customEndpoint: String?,
        val model: String? = null
    )

    /** Legge la configurazione BYOK attualmente salvata nel Keystore. */
    suspend fun getConfig(): ByokConfig = withContext(Dispatchers.IO) {
        ByokConfig(
            provider = prefs.getString("byok_provider", "custom") ?: "custom",
            apiKey = prefs.getString("byok_api_key", "") ?: "",
            customEndpoint = prefs.getString("byok_custom_endpoint", null)?.takeIf { it.isNotBlank() },
            model = prefs.getString("byok_model", null)?.takeIf { it.isNotBlank() }
        )
    }

    /**
     * Salva la configurazione BYOK (provider, chiave API, endpoint custom).
     * Scrive su EncryptedSharedPreferences usata da [isAvailable] e [analyze];
     * provider ed endpoint sono specchiati su SettingsDataStore per le impostazioni UI,
     * la chiave API resta esclusivamente nelle prefs cifrate.
     */
    suspend fun saveConfig(
        provider: String,
        apiKey: String,
        customEndpoint: String?,
        model: String? = null
    ) = withContext(Dispatchers.IO) {
        val editor = prefs.edit()
        editor.putString("byok_provider", provider)
        editor.putString("byok_api_key", apiKey)
        editor.putString("byok_custom_endpoint", customEndpoint.orEmpty())
        editor.putString("byok_model", model?.trim().orEmpty())
        editor.apply()

        AppContainer.settingsDataStore.setByokProvider(provider)
        AppContainer.settingsDataStore.setByokCustomEndpoint(customEndpoint)
    }

    private fun readResponseBody(connection: HttpURLConnection, responseCode: Int): String {
        return try {
            val stream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                // Su risposte non 2xx inputStream() solleva FileNotFoundException:
                // si legge errorStream (corpo dell'errore) senza crashare.
                connection.errorStream ?: connection.inputStream
            }
            stream.bufferedReader().readText()
        } catch (e: Exception) {
            Timber.w(e, "Impossibile leggere il corpo della risposta HTTP $responseCode")
            ""
        }
    }

    private fun escapeJson(s: String): String {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
    }
}

// Naviga davvero il JSON annidato, es.:
// - OpenAI / custom: choices[0].message.content
// - Gemini: candidates[0].content.parts[0].text
// - Anthropic: content[0].text
//
// L'indice [n] si applica al figlio omonimo: per "choices[0]" si legge il
// campo "choices" dell'oggetto e poi l'elemento 0 dell'array risultante.
internal fun extractJsonField(json: String, dottedPath: String): String {
    return try {
        var element: com.google.gson.JsonElement = com.google.gson.JsonParser.parseString(json)
        for (segment in dottedPath.split(".")) {
            val (name, index) = splitPathSegment(segment)
            element = when {
                element.isJsonObject -> element.asJsonObject.get(name)
                    ?.let { if (index != null && it.isJsonArray) it.asJsonArray.get(index) else it }
                element.isJsonArray && index != null -> element.asJsonArray.get(index)
                else -> null
            } ?: break
        }
        element?.asString.orEmpty()
    } catch (e: Exception) {
        Timber.w(e, "Impossibile estrarre il campo JSON '$dottedPath'")
        ""
    }
}

private fun splitPathSegment(segment: String): Pair<String, Int?> {
    val match = Regex("""^(.+?)\[(\d+)\]$""").matchEntire(segment)
    return if (match != null) {
        match.groupValues[1] to match.groupValues[2].toInt()
    } else {
        segment to null
    }
}
