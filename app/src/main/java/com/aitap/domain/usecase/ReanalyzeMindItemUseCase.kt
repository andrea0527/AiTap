package com.aitap.domain.usecase

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.aitap.ai.engine.AiEngine
import com.aitap.ai.model.AiRequest
import com.aitap.ai.model.AiResponse
import com.aitap.data.room.entities.ItemType
import com.aitap.data.room.entities.MindItem
import com.aitap.domain.reminder.ReminderPlanner
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * Rianalizza un elemento del Mind Space con il motore AI attivo
 * (Gemini Nano → BYOK) per estrarre solo i punti rilevanti
 * e scartare il rumore dell'interfaccia.
 *
 * Usata sia per gli elementi non ancora processati sia per "ripulire"
 * i vecchi riassunti che contenevano testo grezzo.
 */
class ReanalyzeMindItemUseCase(
    private val aiEngine: AiEngine,
    private val gson: Gson = Gson()
) {

    /**
     * Esegue l'analisi AI e restituisce l'item aggiornato, oppure null se
     * l'analisi non è andata a buon fine (in tal caso l'item resta invariato).
     */
    suspend fun execute(item: MindItem): MindItem? {
        val bitmap = decodeImage(item)
        return try {
            val prompt = buildPrompt(item)
            val response = withContext(Dispatchers.IO) {
                aiEngine.analyze(
                    AiRequest(
                        prompt = prompt,
                        imageBitmap = bitmap,
                        feature = "Rianalisi"
                    )
                )
            }
            if (!response.success) {
                Timber.w(
                    "ReanalyzeMindItemUseCase: analisi fallita per %s: %s",
                    item.id,
                    response.error
                )
                return null
            }
            applyResponse(item, response)
        } catch (e: Exception) {
            Timber.e(e, "ReanalyzeMindItemUseCase: errore per ${item.id}")
            null
        } finally {
            runCatching { bitmap?.recycle() }
        }
    }

    private suspend fun decodeImage(item: MindItem): Bitmap? {
        val path = item.imagePath?.takeIf { it.isNotBlank() } ?: return null
        return withContext(Dispatchers.IO) {
            runCatching {
                File(path).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(path) }
            }.getOrNull()
        }
    }

    private fun buildPrompt(item: MindItem): String = buildString {
        item.appLabel?.takeIf { it.isNotBlank() }?.let {
            append("App: ").append(it).append('\n')
        }
        item.sourceUrl?.takeIf { it.isNotBlank() }?.let {
            append("URL: ").append(it).append('\n')
        }
        val text = item.extractedText?.takeIf { it.isNotBlank() }
            ?: item.summary?.takeIf { it.isNotBlank() }
        // Contesto testuale salvato (es. note manuali); per gli screenshot l'AI
        // analizza direttamente l'immagine passata nella richiesta.
        append("Contenuto:\n").append(text?.take(1500).orEmpty())
    }.trim()

    private fun applyResponse(item: MindItem, response: AiResponse): MindItem {
        val now = System.currentTimeMillis()

        val aiTitle = response.extractedKeyInfo
            ?.lineSequence()
            ?.map { it.trim() }
            ?.firstOrNull { it.isNotBlank() }
            ?.take(70)

        val cleanedHighlights = response.highlights
            .mapNotNull { it.trim().takeIf { text -> text.isNotEmpty() } }
            .distinct()
            .take(4)

        var updated = item.copy(
            title = item.title?.takeIf { it.isNotBlank() } ?: aiTitle,
            summary = response.summary?.takeIf { it.isNotBlank() } ?: item.summary,
            highlights = if (cleanedHighlights.isNotEmpty()) {
                gson.toJson(cleanedHighlights)
            } else {
                item.highlights
            },
            category = response.categorySuggested?.takeIf { it.isNotBlank() } ?: item.category,
            tags = if (response.tags.isNotEmpty()) {
                gson.toJson(response.tags)
            } else {
                item.tags
            },
            detectedLinks = if (response.detectedLinks.isNotEmpty()) {
                gson.toJson(response.detectedLinks)
            } else {
                item.detectedLinks
            },
            isProcessed = true,
            updatedAt = now
        )

        val firstEvent = response.parsedEvents.firstOrNull()
        if (response.hasFutureEvents && firstEvent != null) {
            val startMillis = parseIsoToMillis(firstEvent.startIsoDateTime)
            if (startMillis != null) {
                updated = updated.copy(
                    type = ItemType.EVENT,
                    title = updated.title?.takeIf { it.isNotBlank() } ?: firstEvent.title,
                    eventStart = startMillis,
                    eventEnd = firstEvent.endIsoDateTime
                        ?.let { parseIsoToMillis(it) }
                        ?: (startMillis + 3_600_000L),
                    location = firstEvent.location?.takeIf { it.isNotBlank() } ?: updated.location,
                    confidence = maxOf(updated.confidence, firstEvent.confidence)
                )
            }
        }

        val planned = ReminderPlanner.plan(
            reminder = response.reminder,
            nowMillis = now,
            fallbackTitle = updated.title?.takeIf { it.isNotBlank() }?.take(60) ?: "Promemoria"
        )
        Timber.i(
            "ReanalyzeMindItemUseCase: reminder AI=%s → pianificato=%s",
            response.reminder,
            planned
        )
        if (planned != null) {
            updated = updated.copy(
                reminderTitle = planned.title,
                reminderAt = planned.reminderAt,
                reminderDueAt = planned.dueAt,
                reminderLeadMinutes = planned.leadMinutes,
                reminderDone = false,
                reminderNotifiedAt = null
            )
        }

        return updated
    }

    private fun parseIsoToMillis(isoDateTime: String): Long? {
        val value = isoDateTime.trim()
        if (value.isEmpty()) return null
        return runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching {
                LocalDateTime.parse(value)
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
    }
}

/**
 * True quando l'elemento non è ancora stato catalogato dall'AI oppure quando
 * il riassunto sembra essere solo testo grezzo (lungo o con molte righe
 * incollate), quindi merita una rianalisi immediata.
 */
fun MindItem.needsAiReanalysis(): Boolean {
    if (!isProcessed) return true
    val sum = summary?.trim().orEmpty()
    if (sum.isEmpty()) return true
    val hasHighlights = !highlights.isNullOrBlank() && highlights != "[]"
    if (hasHighlights) return false
    // Le vecchie summary incollavano 3-4 righe di testo con " · ".
    val separators = sum.count { it == '·' }
    return sum.length > 140 || separators >= 2 || sum.contains('\n')
}

/** Decodifica i highlights JSON in una lista pulita di punti chiave. */
fun decodeMindHighlights(highlightsJson: String?): List<String> {
    if (highlightsJson.isNullOrBlank()) return emptyList()
    return runCatching {
        Gson().fromJson(highlightsJson, List::class.java)
            ?.mapNotNull { it?.toString()?.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
    }.getOrDefault(emptyList())
}
