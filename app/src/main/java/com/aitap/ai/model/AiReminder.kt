package com.aitap.ai.model

import com.google.gson.JsonObject

/**
 * Promemoria rilevato dall'AI quando lo schermo implica un'azione concreta
 * che l'utente deve svolgere (pagare, rinnovare, chiamare, prenotare,
 * inviare, ritirare, ricordarsi qualcosa entro una scadenza).
 *
 * @param actionRequired true se l'AI ritiene che l'utente debba fare qualcosa
 * @param title azione breve da mostrare nel promemoria (es. "Pagare la bolletta")
 * @param dueIsoDateTime scadenza in ISO 8601 locale (opzionale)
 * @param remindIsoDateTime quando inviare il promemoria (opzionale)
 * @param remindBeforeMinutes minuti di anticipo rispetto alla scadenza (opzionale)
 * @param reason motivo breve del promemoria
 * @param confidence confidenza del modello (0.0 - 1.0)
 */
data class AiReminder(
    val actionRequired: Boolean = false,
    val title: String = "",
    val dueIsoDateTime: String? = null,
    val remindIsoDateTime: String? = null,
    val remindBeforeMinutes: Int? = null,
    val reason: String? = null,
    val confidence: Float = 0.5f
)

/**
 * Parsing tollerante del blocco JSON `reminder` restituito dai motori AI
 * (Gemini Nano, BYOK). Restituisce null se il blocco non è presente o non è
 * un oggetto valido.
 */
fun parseAiReminder(obj: JsonObject?): AiReminder? {
    if (obj == null || obj.isJsonNull) return null
    return runCatching {
        val action = obj.get("actionRequired")
            ?.takeIf { !it.isJsonNull && it.isJsonPrimitive }
            ?.let { prim ->
                runCatching { prim.asBoolean }.getOrNull()
                    ?: prim.asString.trim().equals("true", ignoreCase = true)
            }
            ?: false
        val title = obj.get("title")
            ?.takeIf { it.isJsonPrimitive }
            ?.asString
            ?.trim()
            .orEmpty()
        val due = obj.get("dueIsoDateTime")
            ?.takeIf { it.isJsonPrimitive }
            ?.asString
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val remind = obj.get("remindIsoDateTime")
            ?.takeIf { it.isJsonPrimitive }
            ?.asString
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val lead = obj.get("remindBeforeMinutes")
            ?.takeIf { it.isJsonPrimitive }
            ?.let { prim ->
                runCatching { prim.asInt }.getOrNull()
                    ?: prim.asString.trim().toIntOrNull()
            }
        val reason = obj.get("reason")
            ?.takeIf { it.isJsonPrimitive }
            ?.asString
            ?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        val confidence = obj.get("confidence")
            ?.takeIf { it.isJsonPrimitive }
            ?.let { prim ->
                runCatching { prim.asFloat }.getOrNull()
                    ?: prim.asString.trim().toFloatOrNull()
            }
            ?: 0.5f

        AiReminder(
            actionRequired = action,
            title = title,
            dueIsoDateTime = due,
            remindIsoDateTime = remind,
            remindBeforeMinutes = lead,
            reason = reason,
            confidence = confidence.coerceIn(0f, 1f)
        )
    }.getOrNull()
}
