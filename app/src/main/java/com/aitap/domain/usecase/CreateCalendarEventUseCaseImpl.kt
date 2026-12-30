package com.aitap.domain.usecase

import android.content.ContentValues
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.aitap.data.datastore.SettingsDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.*

/**
 * Implementazione reale di [CreateCalendarEventUseCase].
 *
 * Supporta due modalità configurabili dalle impostazioni:
 *
 * 1. **Modalità sicura (default)** — apre l'URI di inserimento del calendario
 *    di sistema tramite [Intent.ACTION_INSERT] su
 *    [CalendarContract.Events.CONTENT_URI]. L'utente vede la schermata di
 *    creazione evento predefinita (Google Calendar / Calendario di sistema) e
 *    conferma in 1 tap. L'app non scrive direttamente sul calendario.
 *
 * 2. **Modalità diretta** — inserimento diretto tramite
 *    [ContentResolver.insert] su [CalendarContract.Events], richiede i permessi
 *    [android.permission.WRITE_CALENDAR] e [android.permission.READ_CALENDAR].
 *    L'evento viene salvato silenziosamente; l'azione "Annulla" nella pillola
 *    o nella notifica consente di rimuoverlo entro breve tempo.
 *
 * Ciclo di vita e permessi:
 * - Su Android 14+ (API 34+) l'accesso al calendario è "granulare": l'utente
 *   può concedere l'accesso a singoli eventi. L'app gestisce il caso in cui
 *   il permesso non sia ancora concesso e apre l'Intent di sistema (safe mode)
 *   come fallback.
 * - L'inserimento diretto avviene su un dispatcher IO (non sul main thread).
 *
 * Annotazione Hilt: fornito da [com.aitap.di.DomainModule].
 */
class CreateCalendarEventUseCaseImpl(
    private val context: Context,
    private val settingsDataStore: SettingsDataStore
) : CreateCalendarEventUseCase {

    private val lock = Any()

    /** ID dell'evento creato in modalità diretta (per annullamento successivo). */
    @Volatile private var lastDirectEventId: Long? = null

    override suspend fun insert(
        title: String,
        startMillis: Long,
        endMillis: Long,
        location: String?
    ): Boolean {
        return withContext(Dispatchers.IO) {
            val mode = settingsDataStore.calendarMode.firstOrNull() ?: "safe"

            when (mode) {
                "direct" -> insertDirect(title, startMillis, endMillis, location)
                else -> insertSafe(title, startMillis, endMillis, location)
            }
        }
    }

    /**
     * Inserisce direttamente nel calendario di sistema se il permesso
     * [android.permission.WRITE_CALENDAR] è concesso e trova un calendario
     * scrivibile; altrimenti apre l'intent di sistema (`ACTION_INSERT`).
     *
     * Restituisce `"direct"`, `"intent"` o `"failed"`.
     */
    suspend fun insertDirectOrFallback(
        title: String,
        startMillis: Long,
        endMillis: Long,
        location: String?,
        notes: String? = null
    ): String = withContext(Dispatchers.IO) {
        if (insertDirect(title, startMillis, endMillis, location, notes)) {
            "direct"
        } else if (insertSafe(title, startMillis, endMillis, location, notes)) {
            "intent"
        } else {
            "failed"
        }
    }

    // ========================================================================
    // Modalità sicura: Intent.ACTION_INSERT
    // ========================================================================

    private fun insertSafe(
        title: String,
        startMillis: Long,
        endMillis: Long,
        location: String?,
        notes: String? = null
    ): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
                putExtra(CalendarContract.Events.TITLE, title)
                location?.takeIf { it.isNotBlank() }?.let {
                    putExtra(CalendarContract.Events.EVENT_LOCATION, it)
                }
                notes?.takeIf { it.isNotBlank() }?.let {
                    putExtra(CalendarContract.Events.DESCRIPTION, it)
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }

            val resolvable = context.packageManager.resolveActivity(intent, 0) != null
            if (resolvable) {
                // FLAG_ACTIVITY_NEW_TASK è già impostato: avvio valido anche da Service.
                context.startActivity(intent)
                Timber.i("Modalità sicura: intent calendario avviato (title=$title, start=$startMillis)")
            } else {
                Timber.w("Modalità sicura: nessuna activity risolve l'intent calendario")
            }
            resolvable
        } catch (e: Exception) {
            Timber.e(e, "Errore apertura intent calendario (safe mode)")
            false
        }
    }

    /**
     * Restituisce l'Intent pronto per l'avvio in modalità sicura, da eseguire
     * nell'Activity chiamante (es. bottom-sheet di conferma).
     */
    fun buildSafeInsertIntent(
        title: String,
        startMillis: Long,
        endMillis: Long,
        location: String?
    ): Intent {
        return Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
            putExtra(CalendarContract.Events.TITLE, title)
            location?.let { putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    // ========================================================================
    // Modalità diretta: ContentResolver.insert
    // ========================================================================

    private fun insertDirect(
        title: String,
        startMillis: Long,
        endMillis: Long,
        location: String?,
        notes: String? = null
    ): Boolean {
        return synchronized(lock) {
            try {
                val cr: ContentResolver = context.contentResolver

                // Verifica permessi (calendario richiede WRITE_CALENDAR / READ_CALENDAR)
                if (!hasCalendarPermission(cr)) {
                    Timber.w("Permesso calendario non concesso: impossibile inserimento diretto")
                    return@synchronized false
                }

                val calendarId = findPrimaryWritableCalendarId(cr)
                if (calendarId == null) {
                    Timber.w("Nessun calendario scrivibile trovato sul dispositivo")
                    return@synchronized false
                }

                val values = ContentValues().apply {
                    put(CalendarContract.Events.CALENDAR_ID, calendarId)
                    put(CalendarContract.Events.TITLE, title)
                    put(CalendarContract.Events.DTSTART, startMillis)
                    put(CalendarContract.Events.DTEND, endMillis)
                    location?.takeIf { it.isNotBlank() }?.let {
                        put(CalendarContract.Events.EVENT_LOCATION, it)
                    }
                    notes?.takeIf { it.isNotBlank() }?.let {
                        put(CalendarContract.Events.DESCRIPTION, it)
                    }
                    put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                    put(CalendarContract.Events.HAS_ALARM, 0)
                }

                val uri: Uri = cr.insert(CalendarContract.Events.CONTENT_URI, values)
                    ?: throw IllegalStateException("Inserimento calendario restituito null")

                val eventId = uri.lastPathSegment?.toLongOrNull()
                lastDirectEventId = eventId

                Timber.i("Evento calendario inserito direttamente. calendarId=$calendarId, ID=$eventId")
                return@synchronized true
            } catch (e: Exception) {
                Timber.e(e, "Errore inserimento diretto calendario")
                return@synchronized false
            }
        }
    }

    /** Trova il calendario principale scrivibile (preferendo `IS_PRIMARY = 1`). */
    private fun findPrimaryWritableCalendarId(cr: ContentResolver): Long? {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        )
        val selection = "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?"
        val selectionArgs = arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString())

        return runCatching {
            cr.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${CalendarContract.Calendars.IS_PRIMARY} DESC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else null
            }
        }.onFailure {
            Timber.w(it, "Errore query calendari scrivibili")
        }.getOrNull()
    }

    /**
     * Annulla l'ultimo evento creato in modalità diretta (azione "Annulla" nella pillola).
     * Valido solo per pochi secondi dopo la creazione.
     */
    fun undoLastDirectEvent(): Boolean {
        return synchronized(lock) {
            lastDirectEventId?.let { eventId ->
                try {
                    val cr: ContentResolver = context.contentResolver
                    val deleteUri = ContentUris.withAppendedId(
                        CalendarContract.Events.CONTENT_URI,
                        eventId
                    )
                    val rows = cr.delete(deleteUri, null, null)
                    lastDirectEventId = null
                    Timber.i("Evento calendario annullato. ID=$eventId, righe=$rows")
                    rows > 0
                } catch (e: Exception) {
                    Timber.e(e, "Errore annullamento evento diretto")
                    false
                }
            } ?: false
        }
    }

    /** Verifica se i permessi calendario sono concessi. */
    private fun hasCalendarPermission(cr: ContentResolver): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.WRITE_CALENDAR
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    /** Formatta una data ISO 8601 in epoch millis (helper per i caller). */
    fun parseIsoToMillis(isoDateTime: String): Long? {
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault())
            sdf.timeZone = TimeZone.getDefault()
            sdf.parse(isoDateTime)?.time
        } catch (e: Exception) {
            null
        }
    }
}
