package com.aitap.ui.qr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrContentParserTest {

    @Test
    fun parsesStandardWifiQrWithEscapes() {
        val raw = """WIFI:T:WPA;S:Casa\:Andrea;P:pass\;123;H:true;;"""
        val wifi = QrContentParser.parseWifiQr(raw)
        assertNotNull(wifi)
        assertEquals("Casa:Andrea", wifi!!.ssid)
        assertEquals("pass;123", wifi.password)
        assertEquals("WPA", wifi.security)
        assertTrue(wifi.hidden)
    }

    @Test
    fun parsesWifiCredentialsFromPlainText() {
        val raw = "Benvenuto!\nRete WiFi: OspitiBar\nPassword: ciao2026"
        val wifi = QrContentParser.parseWifiFromText(raw)
        assertNotNull(wifi)
        assertEquals("OspitiBar", wifi!!.ssid)
        assertEquals("ciao2026", wifi.password)
    }

    @Test
    fun parsesVEventQr() {
        val raw = """
            BEGIN:VCALENDAR
            BEGIN:VEVENT
            SUMMARY:Concerto Rock
            DTSTART:20261231T210000
            DTEND:20261231T233000
            LOCATION:Piazza Duomo
            END:VEVENT
            END:VCALENDAR
        """.trimIndent()
        val ev = QrContentParser.parseCalendarEvent(raw)
        assertNotNull(ev)
        assertEquals("Concerto Rock", ev!!.title)
        assertEquals("Piazza Duomo", ev.location)
    }

    @Test
    fun flagsSuspiciousUrlsAndAllowsCleanHttps() {
        assertFalse(QrContentParser.checkUrlSafety("https://www.wikipedia.org/wiki/Roma").isSuspicious)
        assertTrue(QrContentParser.checkUrlSafety("https://google.com@evil.example/login").isSuspicious)
        assertTrue(QrContentParser.checkUrlSafety("http://192.168.1.50/app.apk").isSuspicious)
        assertTrue(QrContentParser.checkUrlSafety("https://bit.ly/3abc123").isSuspicious)
        assertTrue(QrContentParser.checkUrlSafety("https://xn--pple-43d.com/").isSuspicious)
    }

    @Test
    fun parsesNaturalLanguageItalianAppointmentAndIgnoresPlainText() {
        val cal = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 30, 12, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val ev = QrContentParser.parseNaturalCalendarEvent(
            "Riunione domani alle 10:30\nLuogo: Via Roma 5",
            nowMillis = cal.timeInMillis
        )
        assertNotNull(ev)
        assertEquals("Via Roma 5", ev!!.location)
        val startCal = java.util.Calendar.getInstance().apply { timeInMillis = ev.startMillis }
        assertEquals(31, startCal.get(java.util.Calendar.DAY_OF_MONTH))
        assertEquals(10, startCal.get(java.util.Calendar.HOUR_OF_DAY))
        assertEquals(30, startCal.get(java.util.Calendar.MINUTE))

        assertNull(QrContentParser.parseNaturalCalendarEvent("Codice sconto ESTATE20", cal.timeInMillis))
    }
}
