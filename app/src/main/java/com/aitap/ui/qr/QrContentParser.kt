package com.aitap.ui.qr

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Credenziali Wi-Fi estratte da un QR `WIFI:...` o da testo libero. */
data class WifiCredentials(
    val ssid: String,
    val password: String = "",
    val security: String = "WPA", // WPA, WEP, SAE, nopass
    val hidden: Boolean = false
)

/** Evento calendario estratto da un QR iCalendar (`BEGIN:VEVENT`). */
data class QrCalendarEvent(
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val location: String? = null,
    val description: String? = null
)

/** Esito del controllo euristico di sicurezza su un URL letto da QR. */
data class UrlSafetyCheck(
    val url: String,
    val isSuspicious: Boolean,
    val reasons: List<String> = emptyList()
)

/**
 * Parser puro (testabile su JVM) per i contenuti dei QR code:
 * - Reti Wi-Fi standard (`WIFI:T:WPA;S:Nome;P:Pass;H:false;;`)
 * - Credenziali Wi-Fi in testo libero (es. "Rete: CasaMia\nPassword: xxx")
 * - Eventi calendario iCalendar (`BEGIN:VEVENT` / `VCALENDAR`)
 * - Verifica euristica di sicurezza URL (phishing/APK/IP nudi/punycode/@)
 */
object QrContentParser {

    fun parseWifiQr(raw: String): WifiCredentials? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("WIFI:", ignoreCase = true)) return null
        val body = trimmed.substring(5).removeSuffix(";;").removeSuffix(";")

        val fields = mutableMapOf<String, String>()
        var currentKey = StringBuilder()
        var currentVal = StringBuilder()
        var readingValue = false
        var escaped = false

        for (ch in body) {
            if (escaped) {
                if (readingValue) currentVal.append(ch) else currentKey.append(ch)
                escaped = false
                continue
            }
            if (ch == '\\') {
                escaped = true
                continue
            }
            when {
                ch == ':' && !readingValue -> readingValue = true
                ch == ';' -> {
                    val key = currentKey.toString().trim().uppercase(Locale.ROOT)
                    if (key.isNotEmpty()) {
                        fields[key] = currentVal.toString()
                    }
                    currentKey = StringBuilder()
                    currentVal = StringBuilder()
                    readingValue = false
                }
                readingValue -> currentVal.append(ch)
                else -> currentKey.append(ch)
            }
        }
        val lastKey = currentKey.toString().trim().uppercase(Locale.ROOT)
        if (lastKey.isNotEmpty()) {
            fields[lastKey] = currentVal.toString()
        }

        val ssid = fields["S"]?.trim().orEmpty()
        if (ssid.isEmpty()) return null
        val security = fields["T"]?.trim()?.uppercase(Locale.ROOT).orEmpty().ifBlank {
            if (fields["P"].isNullOrEmpty()) "NOPASS" else "WPA"
        }
        val password = fields["P"].orEmpty()
        val hidden = fields["H"]?.trim()?.equals("true", ignoreCase = true) == true

        return WifiCredentials(
            ssid = ssid,
            password = password,
            security = security,
            hidden = hidden
        )
    }

    /** Estrae eventuali credenziali Wi-Fi scritte in testo libero dentro un QR. */
    fun parseWifiFromText(text: String): WifiCredentials? {
        val ssidRegex = Regex(
            """(?im)\b(?:ssid|rete(?:\s*wi[- ]?fi)?|wi[- ]?fi|network(?:\s*name)?|nome\s*rete)\s*[:=\-]\s*([^\r\n;]+)"""
        )
        val passRegex = Regex(
            """(?im)\b(?:password|pass(?:phrase)?|pwd|chiave|key|wpa)\s*[:=\-]\s*([^\r\n;]+)"""
        )
        val ssid = ssidRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.trim('"', '\'')
            ?.takeIf { it.isNotBlank() && it.length <= 64 }
            ?: return null
        val password = passRegex.find(text)?.groupValues?.getOrNull(1)?.trim()?.trim('"', '\'')
            .orEmpty()
        return WifiCredentials(
            ssid = ssid,
            password = password,
            security = if (password.isBlank()) "NOPASS" else "WPA"
        )
    }

    /** Parsa un blocco iCalendar (`BEGIN:VEVENT ... END:VEVENT`). */
    fun parseCalendarEvent(raw: String): QrCalendarEvent? {
        val normalized = raw.replace("\r\n", "\n").replace("\r", "\n")
        if (!normalized.contains("BEGIN:VEVENT", ignoreCase = true)) return null

        val block = normalized.substringAfter("BEGIN:VEVENT").substringBefore("END:VEVENT")
        val values = mutableMapOf<String, String>()
        for (line in block.lines()) {
            val idx = line.indexOf(':')
            if (idx <= 0) continue
            val keyPart = line.substring(0, idx).trim().substringBefore(';').uppercase(Locale.ROOT)
            val valPart = line.substring(idx + 1).trim()
                .replace("\\n", "\n")
                .replace("\\,", ",")
                .replace("\\;", ";")
            if (keyPart.isNotEmpty() && valPart.isNotEmpty()) {
                values[keyPart] = valPart
            }
        }

        val startMillis = values["DTSTART"]?.let(::parseIcalDateTime) ?: return null
        val endMillis = values["DTEND"]?.let(::parseIcalDateTime) ?: (startMillis + 3600_000L)
        val title = values["SUMMARY"]?.takeIf { it.isNotBlank() } ?: "Evento"

        return QrCalendarEvent(
            title = title,
            startMillis = startMillis,
            endMillis = if (endMillis >= startMillis) endMillis else startMillis + 3600_000L,
            location = values["LOCATION"]?.takeIf { it.isNotBlank() },
            description = values["DESCRIPTION"]?.takeIf { it.isNotBlank() }
        )
    }

    private fun parseIcalDateTime(raw: String): Long? {
        val clean = raw.trim()
        val formats = listOf(
            "yyyyMMdd'T'HHmmss'Z'" to true,
            "yyyyMMdd'T'HHmmss" to false,
            "yyyyMMdd" to false
        )
        for ((pattern, isUtc) in formats) {
            val sdf = SimpleDateFormat(pattern, Locale.ROOT).apply {
                isLenient = false
                timeZone = if (isUtc) TimeZone.getTimeZone("UTC") else TimeZone.getDefault()
            }
            runCatching { sdf.parse(clean)?.time }.getOrNull()?.let { return it }
        }
        return null
    }

    /**
     * Rileva un appuntamento espresso in testo libero italiano dentro un QR
     * (es. "Riunione domani alle 10:30 in ufficio", "Cena 15/01 ore 20 da Mario").
     * Richiede un segnale chiaro di data; restituisce null per testo generico.
     */
    fun parseNaturalCalendarEvent(
        raw: String,
        nowMillis: Long = System.currentTimeMillis()
    ): QrCalendarEvent? {
        val text = raw.trim()
        if (text.length < 6 || text.length > 500) return null
        val lower = text.lowercase(Locale.ITALIAN)

        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        var foundDate = false
        val currentYear = cal.get(Calendar.YEAR)

        // 1. Date numeriche (es. 31/12/2026 o 15-01)
        val numericDate = Regex("""\b(\d{1,2})[/\-](\d{1,2})(?:[/\-](\d{2,4}))?\b""").find(lower)
        if (numericDate != null) {
            val day = numericDate.groupValues[1].toIntOrNull()
            val month = numericDate.groupValues[2].toIntOrNull()
            val yearRaw = numericDate.groupValues[3].toIntOrNull()
            if (day != null && month != null && day in 1..31 && month in 1..12) {
                val year = when {
                    yearRaw == null -> currentYear
                    yearRaw < 100 -> 2000 + yearRaw
                    else -> yearRaw
                }
                cal.set(Calendar.YEAR, year)
                cal.set(Calendar.MONTH, month - 1)
                cal.set(Calendar.DAY_OF_MONTH, day)
                if (yearRaw == null && cal.timeInMillis < nowMillis - 86_400_000L) {
                    cal.add(Calendar.YEAR, 1)
                }
                foundDate = true
            }
        }

        // 2. Mesi testuali italiani (es. "15 gennaio" / "3 mag 2027")
        if (!foundDate) {
            val months = mapOf(
                "gennaio" to 0, "gen" to 0,
                "febbraio" to 1, "feb" to 1,
                "marzo" to 2, "mar" to 2,
                "aprile" to 3, "apr" to 3,
                "maggio" to 4, "mag" to 4,
                "giugno" to 5, "giu" to 5,
                "luglio" to 6, "lug" to 6,
                "agosto" to 7, "ago" to 7,
                "settembre" to 8, "set" to 8, "sett" to 8,
                "ottobre" to 9, "ott" to 9,
                "novembre" to 10, "nov" to 10,
                "dicembre" to 11, "dic" to 11
            )
            val monthPattern = months.keys.sortedByDescending { it.length }.joinToString("|")
            val textDate = Regex("""\b(\d{1,2})\s+($monthPattern)\b(?:\s+(\d{4}))?""").find(lower)
            if (textDate != null) {
                val day = textDate.groupValues[1].toIntOrNull()
                val month = months[textDate.groupValues[2]]
                val year = textDate.groupValues[3].toIntOrNull() ?: currentYear
                if (day != null && month != null && day in 1..31) {
                    cal.set(Calendar.YEAR, year)
                    cal.set(Calendar.MONTH, month)
                    cal.set(Calendar.DAY_OF_MONTH, day)
                    if (textDate.groupValues[3].isEmpty() && cal.timeInMillis < nowMillis - 86_400_000L) {
                        cal.add(Calendar.YEAR, 1)
                    }
                    foundDate = true
                }
            }
        }

        // 3. Parole relative: dopodomani / domani / oggi
        if (!foundDate) {
            when {
                Regex("""\bdopodomani\b""").containsMatchIn(lower) -> {
                    cal.add(Calendar.DAY_OF_MONTH, 2)
                    foundDate = true
                }
                Regex("""\bdomani\b""").containsMatchIn(lower) -> {
                    cal.add(Calendar.DAY_OF_MONTH, 1)
                    foundDate = true
                }
                Regex("""\boggi\b""").containsMatchIn(lower) -> {
                    foundDate = true
                }
            }
        }

        if (!foundDate) return null

        // 4. Ora opzionale (es. "alle 10", "ore 14:30", "20.15")
        val timeMatch = Regex("""\b(?:alle|ore|h)\s*(\d{1,2})(?:[:.](\d{2}))?\b|\b(\d{1,2})[:.](\d{2})\b""").find(lower)
        val hasTime = timeMatch != null
        val hour = if (timeMatch != null) {
            (timeMatch.groupValues[1].ifEmpty { timeMatch.groupValues[3] }).toIntOrNull()
        } else 9
        val minute = if (timeMatch != null) {
            (timeMatch.groupValues[2].ifEmpty { timeMatch.groupValues[4] }).toIntOrNull() ?: 0
        } else 0
        if (hour == null || hour !in 0..23 || minute !in 0..59) return null

        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        val startMillis = cal.timeInMillis
        val endMillis = startMillis + 3600_000L

        // Se c'è solo "oggi"/"domani" senza orario né parola di appuntamento, evita falsi positivi
        val eventKeywords = Regex("""\b(appuntamento|riunione|cena|pranzo|colazione|incontro|visita|lezione|call|meeting|concerto|spettacolo|treno|volo|dentista|medico|festa|compleanno|scadenza|colloquio)\b""")
        if (!hasTime && !eventKeywords.containsMatchIn(lower)) return null

        // 5. Luogo opzionale (dopo "presso ", "luogo:", "in ", "a ")
        val locationMatch = Regex("""(?im)\b(?:luogo|location|presso)\s*[:\-]?\s*([^\r\n,.;]+)""").find(text)
        val location = locationMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.length in 2..80 }

        val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        val title = firstLine
            .replace(Regex("""(?i)\b(dopodomani|domani|oggi)\b"""), "")
            .replace(Regex("""(?i)\b(?:alle|ore|h)\s*\d{1,2}(?:[:.]\d{2})?\b"""), "")
            .replace(Regex("""\b\d{1,2}[:.]\d{2}\b"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', ',', '.', '-', ':')
            .take(60)
            .ifBlank { "Appuntamento" }

        return QrCalendarEvent(
            title = title,
            startMillis = startMillis,
            endMillis = endMillis,
            location = location,
            description = text
        )
    }

    /**
     * Controllo euristico lato client su URL letti da QR: non sostituisce un
     * antivirus, ma blocca l'apertura automatica dei pattern più comuni di
     * phishing o download rischiosi mostrando una conferma esplicita.
     */
    fun checkUrlSafety(rawUrl: String): UrlSafetyCheck {
        val url = rawUrl.trim()
        val lower = url.lowercase(Locale.ROOT)
        val reasons = mutableListOf<String>()

        if (!lower.startsWith("https://") && !lower.startsWith("http://")) {
            reasons.add("Schema non standard")
            return UrlSafetyCheck(url, isSuspicious = true, reasons = reasons)
        }

        val withoutScheme = url.substringAfter("://")
        val authority = withoutScheme.substringBefore('/').substringBefore('?').substringBefore('#')
        val host = authority.substringAfter('@').substringBefore(':').lowercase(Locale.ROOT)
        val path = withoutScheme.substringAfter('/', "").substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)

        if (authority.contains('@')) {
            reasons.add("Indirizzo mascherato con '@'")
        }
        if (host.startsWith("xn--") || host.contains(".xn--")) {
            reasons.add("Dominio internazionale sospetto (punycode)")
        }
        if (Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(host)) {
            reasons.add("Punta direttamente a un indirizzo IP")
        }
        val riskyExtensions = listOf(".apk", ".xapk", ".apkm", ".exe", ".msi", ".bat", ".scr", ".sh", ".zip")
        if (riskyExtensions.any { path.endsWith(it) }) {
            reasons.add("Download diretto di un file eseguibile o archivio")
        }
        val shorteners = setOf("bit.ly", "tinyurl.com", "t.co", "is.gd", "rb.gy", "cutt.ly", "shorturl.at")
        if (host in shorteners) {
            reasons.add("Link abbreviato (destinazione nascosta)")
        }
        if (lower.startsWith("http://") && (reasons.isNotEmpty() || lower.contains("login") || lower.contains("bank") || lower.contains("paypal"))) {
            reasons.add("Connessione HTTP non cifrata")
        }

        return UrlSafetyCheck(
            url = url,
            isSuspicious = reasons.isNotEmpty(),
            reasons = reasons
        )
    }
}
