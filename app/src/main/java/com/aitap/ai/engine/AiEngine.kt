package com.aitap.ai.engine

import com.aitap.ai.model.AiRequest
import com.aitap.ai.model.AiResponse

/**
 * Interfaccia comune per tutti i motori AI supportati (Provider Pattern).
 *
 * Implementazioni:
 * - [GeminiNanoEngine]: ML Kit GenAI / Gemini Nano on-device (AICore) — default
 * - [ByokApiEngine]: chiave API personale (Gemini cloud, OpenAI, Anthropic, custom)
 *
 * Non esiste alcun motore OCR locale: l'analisi è sempre affidata a un modello AI.
 */
interface AiEngine {

    /**
     * Nome leggibile del provider (es. "Gemini Nano", "OpenAI BYOK").
     */
    val providerName: String

    /**
     * Indica se il motore è attualmente disponibile e pronto a rispondere.
     *
     * Per Gemini Nano questo include il controllo runtime di AICore e della
     * versione del modello installata.
     */
    suspend fun isAvailable(): Boolean

    /**
     * Esegue l'analisi AI su una richiesta e restituisce una risposta strutturata.
     *
     * @throws AiEngineException in caso di errore non recuperabile
     *   (es. chiave API mancante, modello non installato, errore di rete).
     */
    suspend fun analyze(request: AiRequest): AiResponse
}

/**
 * Eccezione specifica del layer AI.
 *
 * @param message messaggio leggibile
 * @param isRecoverable se true l'utente può risolvere (es. configurare chiave API)
 * @param cause eccezione originale
 */
class AiEngineException(
    message: String,
    val isRecoverable: Boolean = false,
    cause: Throwable? = null
) : Exception(message, cause)
