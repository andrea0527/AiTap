package com.aitap.ai.model

/**
 * Risposta strutturata restituita dal motore AI.
 *
 * @param rawJson JSON grezzo restituito dal modello (prima del parsing)
 * @param parsedEvents eventi parseati con successo (se il modello li ha prodotti)
 * @param categorySuggested categoria suggerita per il Mind Space
 * @param tags tag suggeriti
 * @param summary riassunto leggibile dall'utente
 * @param highlights punti chiave rilevanti estratti dall'AI (max ~4, brevi)
 * @param extractedKeyInfo informazioni chiave estratte (testo breve)
 * @param detectedLinks link rilevati nel contenuto
 * @param success se l'analisi è andata a buon fine
 * @param error messaggio di errore (se success == false)
 */
data class AiResponse(
    val rawJson: String? = null,
    val parsedEvents: List<AiEvent> = emptyList(),
    val categorySuggested: String? = null,
    val tags: List<String> = emptyList(),
    val summary: String? = null,
    val highlights: List<String> = emptyList(),
    val extractedKeyInfo: String? = null,
    val detectedLinks: List<String> = emptyList(),
    val reminder: AiReminder? = null,
    val reminders: List<AiReminder> = emptyList(),
    val memories: List<AiMemoryItem> = emptyList(),
    val lookupQuery: String? = null,
    val success: Boolean = true,
    val error: String? = null
) {

    /** Verifica se nella risposta ci sono almeno un evento futuro rilevato. */
    val hasFutureEvents: Boolean get() = parsedEvents.isNotEmpty()

    /** Elenco completo dei promemoria azionabili (unifica campo singolo e lista). */
    val allReminders: List<AiReminder>
        get() = buildList {
            reminders.filter { it.actionRequired && it.title.isNotBlank() }.forEach { add(it) }
            reminder?.takeIf { r ->
                r.actionRequired && r.title.isNotBlank() &&
                    none { it.title.equals(r.title, ignoreCase = true) }
            }?.let { add(it) }
        }
}

/**
 * Singola cosa da ricordare estratta dallo screenshot (utile quando nello stesso
 * schermo compaiono più elementi distinti: es. un film consigliato e una ricetta,
 * oppure un evento e una nota separata).
 */
data class AiMemoryItem(
    val title: String,
    val summary: String? = null,
    val highlights: List<String> = emptyList(),
    val categorySuggested: String? = null,
    val tags: List<String> = emptyList(),
    val extractedKeyInfo: String? = null
)

/**
 * Evento rilevato dall'AI nel contenuto analizzato.
 *
 * @param title titolo dell'evento
 * @param startIsoDateTime data/ora inizio in ISO 8601 (fuso locale di sistema)
 * @param endIsoDateTime data/ora fine opzionale
 * @param location luogo (opzionale)
 * @param notes note aggiuntive (opzionale)
 * @param confidence confidenza del modello (0.0 - 1.0)
 */
data class AiEvent(
    val title: String,
    val startIsoDateTime: String,
    val endIsoDateTime: String? = null,
    val location: String? = null,
    val notes: String? = null,
    val confidence: Float = 0.0f
)
