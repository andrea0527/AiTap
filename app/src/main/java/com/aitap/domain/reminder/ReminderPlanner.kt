package com.aitap.domain.reminder

import com.aitap.ai.model.AiReminder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * Promemoria risolto e pronto per essere salvato su MindItem.
 *
 * @param title azione breve da mostrare nella notifica
 * @param reminderAt epoch ms in cui inviare la notifica (sempre nel futuro)
 * @param dueAt epoch ms della scadenza, se nota
 * @param leadMinutes minuti di anticipo rispetto alla scadenza, se noto
 */
data class PlannedReminder(
    val title: String,
    val reminderAt: Long,
    val dueAt: Long?,
    val leadMinutes: Int?
)

/**
 * Converte il blocco `reminder` prodotto dall'AI in orari concreti,
 * applicando regole di buon senso:
 * - se c'è una scadenza, ricorda prima (anticipo indicato dall'AI oppure
 *   60 minuti se entro 24h, 1440 minuti se oltre);
 * - se c'è un orario di promemoria esplicito nel futuro, usa quello;
 * - se l'azione non ha una scadenza, suggerisce il prossimo momento utile
 *   (oggi alle 18:00 se prima delle 17:00, altrimenti domani alle 09:00);
 * - scarta promemoria con bassa confidenza o scadenze già passate.
 */
object ReminderPlanner {

    private const val HOUR_MS = 60L * 60L * 1000L
    private const val DAY_MS = 24L * HOUR_MS
    private const val MIN_CONFIDENCE = 0.35f
    private const val MIN_LEAD_FALLBACK = 60
    private const val MAX_LEAD_MINUTES = 7 * 24 * 60

    /** Parsing tollerante di date ISO 8601 locali o con fuso. */
    fun parseIsoToMillis(raw: String?): Long? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty() || value.equals("null", ignoreCase = true)) return null
        return runCatching { Instant.parse(value).toEpochMilli() }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching {
                LocalDateTime.parse(value)
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
            ?: runCatching {
                LocalDate.parse(value)
                    .atTime(DEFAULT_DUE_TIME)
                    .atZone(ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli()
            }.getOrNull()
    }

    fun plan(
        reminder: AiReminder?,
        nowMillis: Long = System.currentTimeMillis(),
        fallbackTitle: String = "Promemoria"
    ): PlannedReminder? {
        if (reminder == null) return null
        if (!reminder.actionRequired) return null
        if (reminder.confidence > 0f && reminder.confidence < MIN_CONFIDENCE) return null

        val cleanFallback = fallbackTitle.trim().take(80)
            .ifEmpty { "Promemoria" }
        val title = reminder.title.trim().take(80).ifEmpty { cleanFallback }

        val dueAt = parseIsoToMillis(reminder.dueIsoDateTime)
        val explicitRemindAt = parseIsoToMillis(reminder.remindIsoDateTime)

        // Scadenza già passata: non ha senso creare un promemoria.
        if (dueAt != null && dueAt <= nowMillis) return null

        if (dueAt != null) {
            val leadMinutes = chooseLeadMinutes(reminder.remindBeforeMinutes, dueAt, nowMillis)
            val computedRemindAt = dueAt - leadMinutes * 60_000L
            val explicitValid = explicitRemindAt != null &&
                explicitRemindAt > nowMillis &&
                explicitRemindAt <= dueAt
            val reminderAt = when {
                explicitValid -> explicitRemindAt!!
                computedRemindAt > nowMillis -> computedRemindAt
                // Scadenza molto vicina: ricorda il prima possibile.
                else -> nowMillis + 60_000L
            }
            return PlannedReminder(
                title = title,
                reminderAt = reminderAt.coerceAtMost(dueAt),
                dueAt = dueAt,
                leadMinutes = leadMinutes
            )
        }

        if (explicitRemindAt != null && explicitRemindAt > nowMillis) {
            return PlannedReminder(
                title = title,
                reminderAt = explicitRemindAt,
                dueAt = null,
                leadMinutes = null
            )
        }

        // Nessuna data: promemoria al prossimo momento utile della giornata.
        return PlannedReminder(
            title = title,
            reminderAt = nextUsefulMoment(nowMillis),
            dueAt = null,
            leadMinutes = null
        )
    }

    /** Minuti di anticipo: espliciti se sensati, altrimenti 60 min entro 24h / 1440 oltre. */
    private fun chooseLeadMinutes(explicit: Int?, dueAt: Long, nowMillis: Long): Int {
        if (explicit != null && explicit > 0) {
            return explicit.coerceAtMost(MAX_LEAD_MINUTES)
        }
        val horizon = dueAt - nowMillis
        return if (horizon <= DAY_MS) MIN_LEAD_FALLBACK else 24 * 60
    }

    private fun nextUsefulMoment(nowMillis: Long): Long {
        val zone = ZoneId.systemDefault()
        val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
        val todayEvening = now.toLocalDate().atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        if (nowMillis < todayEvening - HOUR_MS) return todayEvening
        val tomorrowMorning = now.toLocalDate().plusDays(1)
            .atTime(LocalTime.of(9, 0))
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
        return tomorrowMorning
    }

    private val DEFAULT_DUE_TIME: LocalTime = LocalTime.of(18, 0)
}
