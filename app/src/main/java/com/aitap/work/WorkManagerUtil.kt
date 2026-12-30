package com.aitap.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Utilità per la registrazione dei worker di WorkManager.
 *
 * Include:
 * - l'enqueo periodico di [SemanticIndexWorker] (ogni 6 ore) per la
 *   catalogazione AI e l'indicizzazione semantica degli item del Mind Space;
 * - l'enqueo immediato (una tantum) dopo il salvataggio di una nota o da un
 *   comando, così l'elaborazione AI avviene subito in background senza mai
 *   bloccare l'apertura o l'uso dell'app.
 *
 * Viene chiamato da [com.aitap.AitapApplication], dalla UI e dalle impostazioni utente.
 */
object WorkManagerUtil {

    private val noNetworkConstraint: Constraints
        get() = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .build()

    /**
     * Registra l'esecuzione periodica di SemanticIndexWorker (ogni 6 ore).
     *
     * Il worker cataloga in background gli item Room non ancora processati
     * tramite il motore AI configurato (Gemini Nano → BYOK),
     * archiviando nel frattempo gli eventi passati.
     *
     * Non richiede vincolo di rete (l'elaborazione on-device non ne ha bisogno,
     * BYOK la usa solo se configurato), ma può essere posticipato dal sistema in
     * risparmio batteria. L'utente può esentare Aitap dall'ottimizzazione
     * batteria ColorOS (onboarding M1).
     */
    fun enqueueSemanticIndexWorker(context: Context) {
        val request = PeriodicWorkRequest.Builder(
            SemanticIndexWorker::class.java,
            6, TimeUnit.HOURS
        )
            .setConstraints(noNetworkConstraint)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(
                SemanticIndexWorker.WORKER_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
    }

    /**
     * Avvia subito, in background, una passata di catalogazione AI di
     * [SemanticIndexWorker] sugli item non ancora processati.
     *
     * Da richiamare al salvataggio di una nota (o da un comando). Se una
     * esecuzione è già in corso, la nuova richiesta viene accodata
     * (`APPEND_OR_REPLACE`) invece di essere scartata, così nessun item appena
     * salvato resta in attesa fino al prossimo ciclo periodico.
     */
    fun enqueueImmediateIndexing(context: Context) {
        val request = OneTimeWorkRequestBuilder<SemanticIndexWorker>()
            .setConstraints(noNetworkConstraint)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(
                SemanticIndexWorker.IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            )
    }
}
