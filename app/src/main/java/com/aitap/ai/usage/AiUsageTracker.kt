package com.aitap.ai.usage

import android.content.Context
import android.os.SystemClock
import com.aitap.ai.model.AiRequest
import com.aitap.ai.model.AiResponse
import com.google.gson.Gson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Statistiche aggregate per un singolo motore o attività. */
data class AiUsageBucket(
    val calls: Int = 0,
    val successes: Int = 0,
    val failures: Int = 0,
    val lastUsedAt: Long = 0L
)

/** Statistiche complessive d'uso dei modelli AI, persistenti tra i riavvii. */
data class AiUsageStats(
    val totalCalls: Int = 0,
    val successes: Int = 0,
    val failures: Int = 0,
    val totalDurationMs: Long = 0L,
    val lastUsedAt: Long = 0L,
    val lastEngine: String? = null,
    val todayDate: String = "",
    val todayCalls: Int = 0,
    val byEngine: Map<String, AiUsageBucket> = emptyMap(),
    val byFeature: Map<String, AiUsageBucket> = emptyMap()
) {
    val averageDurationMs: Long
        get() = if (totalCalls > 0) totalDurationMs / totalCalls else 0L

    val successRate: Float
        get() = if (totalCalls > 0) successes.toFloat() / totalCalls.toFloat() else 0f

    val wasUsed: Boolean get() = totalCalls > 0
}

/**
 * Registro d'uso dei motori AI (Gemini Nano, BYOK).
 *
 * Ogni chiamata a [AiEngine.analyze] passa da [track], che misura durata ed
 * esito e aggiorna [stats]. Le statistiche sono salvate in SharedPreferences
 * come JSON e sopravvivono al riavvio dell'app.
 */
object AiUsageTracker {

    const val ENGINE_GEMINI_NANO = "Gemini Nano"
    const val ENGINE_LOCAL_MODEL = "Modello locale"
    const val ENGINE_BYOK = "BYOK API"

    /** Etichetta storica del vecchio motore OCR, rimossa dalle statistiche all'avvio. */
    private const val LEGACY_OCR_ENGINE = "OCR locale"

    private const val PREFS_NAME = "aitap_ai_usage"
    private const val KEY_STATS = "stats_json"

    private val gson = Gson()
    private var appContext: Context? = null

    private val _stats = MutableStateFlow(AiUsageStats())
    val stats: StateFlow<AiUsageStats> = _stats.asStateFlow()

    /** Inizializza il tracker caricando le statistiche salvate. Idempotente. */
    fun init(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        try {
            val raw = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_STATS, null)
            if (!raw.isNullOrBlank()) {
                gson.fromJson(raw, AiUsageStats::class.java)?.let { loaded ->
                    val cleaned = stripLegacyOcr(loaded)
                    _stats.value = markTodayIfNeeded(cleaned)
                    if (cleaned != loaded) persist(cleaned)
                }
            }
        } catch (e: Exception) {
            Timber.w(e, "AiUsageTracker: impossibile caricare le statistiche")
        }
    }

    /**
     * Esegue [block] misurandone durata ed esito e aggiorna le statistiche.
     * L'eventuale eccezione viene rilanciata dopo la registrazione.
     */
    suspend fun track(
        engineName: String,
        request: AiRequest,
        block: suspend () -> AiResponse
    ): AiResponse {
        val start = SystemClock.elapsedRealtime()
        return try {
            val response = block()
            record(
                engineName = engineName,
                feature = request.feature,
                durationMs = SystemClock.elapsedRealtime() - start,
                success = response.success
            )
            response
        } catch (e: Throwable) {
            record(
                engineName = engineName,
                feature = request.feature,
                durationMs = SystemClock.elapsedRealtime() - start,
                success = false
            )
            throw e
        }
    }

    @Synchronized
    private fun record(
        engineName: String,
        feature: String,
        durationMs: Long,
        success: Boolean
    ) {
        val now = System.currentTimeMillis()
        val today = todayKey(now)
        val current = _stats.value
        val updated = current.copy(
            totalCalls = current.totalCalls + 1,
            successes = current.successes + if (success) 1 else 0,
            failures = current.failures + if (success) 0 else 1,
            totalDurationMs = current.totalDurationMs + durationMs.coerceAtLeast(0L),
            lastUsedAt = now,
            lastEngine = engineName,
            todayDate = today,
            todayCalls = (if (current.todayDate == today) current.todayCalls else 0) + 1,
            byEngine = updateBucket(current.byEngine, engineName, now, success),
            byFeature = updateBucket(
                current.byFeature,
                feature.ifBlank { "Analisi" },
                now,
                success
            )
        )
        _stats.value = updated
        persist(updated)
    }

    private fun updateBucket(
        source: Map<String, AiUsageBucket>,
        key: String,
        now: Long,
        success: Boolean
    ): Map<String, AiUsageBucket> {
        val old = source[key] ?: AiUsageBucket()
        val updated = old.copy(
            calls = old.calls + 1,
            successes = old.successes + if (success) 1 else 0,
            failures = old.failures + if (success) 0 else 1,
            lastUsedAt = now
        )
        return source + (key to updated)
    }

    /** Rimuove dai dati persistiti l'eventuale voce del vecchio motore OCR. */
    private fun stripLegacyOcr(stats: AiUsageStats): AiUsageStats {
        if (!stats.byEngine.containsKey(LEGACY_OCR_ENGINE) &&
            stats.lastEngine != LEGACY_OCR_ENGINE
        ) {
            return stats
        }
        return stats.copy(
            byEngine = stats.byEngine - LEGACY_OCR_ENGINE,
            lastEngine = stats.lastEngine?.takeIf { it != LEGACY_OCR_ENGINE }
        )
    }

    private fun markTodayIfNeeded(stats: AiUsageStats): AiUsageStats {
        val today = todayKey(System.currentTimeMillis())
        return if (stats.todayDate == today) stats
        else stats.copy(todayDate = today, todayCalls = 0)
    }

    private fun persist(stats: AiUsageStats) {
        val context = appContext ?: return
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_STATS, gson.toJson(stats))
                .apply()
        }.onFailure { Timber.w(it, "AiUsageTracker: salvataggio fallito") }
    }

    /** Azzera tutte le statistiche d'uso. */
    fun reset() {
        _stats.value = AiUsageStats(todayDate = todayKey(System.currentTimeMillis()))
        val context = appContext ?: return
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_STATS)
                .apply()
        }
    }

    private fun todayKey(now: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(now))
}
