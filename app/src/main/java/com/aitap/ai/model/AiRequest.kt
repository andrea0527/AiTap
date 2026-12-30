package com.aitap.ai.model

import android.graphics.Bitmap

/**
 * Richiesta generica inviata al motore AI.
 *
 * @param prompt prompt di sistema + utente (linguaggio naturale)
 * @param imageBase64 immagine opzionale codificata in Base64
 * @param imageBitmap immagine opzionale in memoria (preferita per modelli multimodali on-device)
 * @param languageCode codice lingua di sistema (es. "it-IT") per date/localizzazione
 * @param currentDateTime data/ora locale corrente in ISO 8601 senza fuso (riferimento per il modello)
 * @param systemTimezone fuso orario di sistema (es. "Europe/Rome")
 * @param feature attività che ha richiesto l'analisi (per le statistiche d'uso)
 * @param freeform true per richieste di testo libero (descrizione, comandi AI):
 *   il motore risponde senza lo schema di estrazione strutturata
 */
data class AiRequest(
    val prompt: String,
    val imageBase64: String? = null,
    val imageBitmap: Bitmap? = null,
    val languageCode: String = "it-IT",
    val currentDateTime: String = java.time.LocalDateTime.now()
        .withNano(0)
        .format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME),
    val systemTimezone: String = java.time.ZoneId.systemDefault().id,
    val feature: String = "Analisi",
    val freeform: Boolean = false
)
