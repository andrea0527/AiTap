package com.aitap.reminder

import com.aitap.ai.model.AiReminder
import com.aitap.ai.model.parseAiReminder
import com.aitap.domain.reminder.ReminderPlanner
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ReminderLogicTest {

    private val nowIso = "2026-12-22T12:00:00"

    @Test
    fun planner_schedules_before_near_deadline() {
        val now = millis(nowIso)
        val planned = ReminderPlanner.plan(
            reminder = AiReminder(
                actionRequired = true,
                title = "Pagare bolletta",
                dueIsoDateTime = "2026-12-22T12:02:00",
                confidence = 0.72f
            ),
            nowMillis = now
        )
        assertNotNull(planned)
        assertEquals(now + 60_000L, planned!!.reminderAt)
        assertEquals(millis("2026-12-22T12:02:00"), planned.dueAt)
        assertEquals(60, planned.leadMinutes)
    }

    @Test
    fun planner_uses_day_lead_for_far_deadlines_and_skips_past() {
        val now = millis(nowIso)
        val planned = ReminderPlanner.plan(
            reminder = AiReminder(
                actionRequired = true,
                title = "Rinnovare abbonamento",
                dueIsoDateTime = "2026-12-25T12:00:00",
                confidence = 0.8f
            ),
            nowMillis = now
        )
        assertNotNull(planned)
        assertEquals(24 * 60, planned!!.leadMinutes)
        assertEquals(millis("2026-12-24T12:00:00"), planned.reminderAt)

        assertNull(
            ReminderPlanner.plan(
                AiReminder(
                    actionRequired = true,
                    title = "Vecchia scadenza",
                    dueIsoDateTime = "2026-12-21T12:00:00",
                    confidence = 0.9f
                ),
                nowMillis = now
            )
        )
        assertNull(
            ReminderPlanner.plan(
                AiReminder(actionRequired = true, title = "Poco sicuro", confidence = 0.2f),
                nowMillis = now
            )
        )
    }

    @Test
    fun planner_without_due_picks_next_useful_moment() {
        val noon = millis(nowIso)
        val plannedNoon = ReminderPlanner.plan(
            AiReminder(actionRequired = true, title = "Azione", confidence = 0.6f),
            nowMillis = noon
        )
        assertNotNull(plannedNoon)
        assertEquals(millis("2026-12-22T18:00:00"), plannedNoon!!.reminderAt)

        val evening = millis("2026-12-22T17:30:00")
        val plannedEvening = ReminderPlanner.plan(
            AiReminder(actionRequired = true, title = "Azione", confidence = 0.6f),
            nowMillis = evening
        )
        assertNotNull(plannedEvening)
        assertEquals(millis("2026-12-23T09:00:00"), plannedEvening!!.reminderAt)
    }

    @Test
    fun parseAiReminder_is_tolerant_to_strings_and_nulls() {
        val obj = JsonParser.parseString(
            """{"actionRequired":"true","title":"  Paga bolletta  ","dueIsoDateTime":null,"remindBeforeMinutes":"30","confidence":"0.8"}"""
        ).asJsonObject
        val parsed = parseAiReminder(obj)
        assertNotNull(parsed)
        assertTrue(parsed!!.actionRequired)
        assertEquals("Paga bolletta", parsed.title)
        assertNull(parsed.dueIsoDateTime)
        assertEquals(30, parsed.remindBeforeMinutes)
        assertEquals(0.8f, parsed.confidence, 0.0001f)
        assertNull(parseAiReminder(null))
    }

    private fun millis(iso: String): Long =
        LocalDateTime.parse(iso).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
}
