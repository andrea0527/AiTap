package com.aitap

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.aitap.di.AppContainer
import com.aitap.work.WorkManagerUtil
import timber.log.Timber

/**
 * Classe Application principale dell'app Aitap.
 *
 * Inizializza il container di Dependency Injection manuale [AppContainer]
 * (sostituisce Hilt per compatibilità con AGP 9.x) e Timber.
 *
 * Ciclo di vita e responsabilità:
 * - onCreate(): inizializza Timber, AppContainer (DI manuale) e installa un handler
 *   globale per eccezioni non catturate.
 * - non espone più database() direttamente: accedere tramite AppContainer.appDatabase.
 */
class AitapApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        // Timber per logging strutturato. In debug stampa su logcat.
        if (BuildConfig.DEBUG) {
            Timber.plant(Timber.DebugTree())
        }

        // Inizializzazione container DI manuale (AppDatabase, DataStore, repository, servizi, ecc.)
        AppContainer.init(this)

        // Pulizia delle vecchie notifiche del foreground service doppio tap
        // (id 1001 persistente, id 1002 di avanzamento) e dei risultati AI
        // rimasti da un processo precedente (le azioni sono solo in memoria).
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm != null) {
                nm.cancel(1001)
                nm.cancel(1002)
                nm.activeNotifications
                    .filter { it.id in 2000..2999 }
                    .forEach { nm.cancel(it.id) }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    nm.deleteNotificationChannel("aitap_double_tap_sensors")
                }
            }
        }

        // Registra il worker periodico di indicizzazione semantica (Mind Space + AppSearch).
        // Esegue ogni 6 ore in background tramite WorkManager.
        WorkManagerUtil.enqueueSemanticIndexWorker(this)

        // Handler globale per eccezioni non catturate (crash su thread principali).
        // Delega all'handler precedente affinché il processo termini regolarmente.
        val previousExceptionHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Timber.e(throwable, "Eccezione non gestita rilevata")
            previousExceptionHandler?.uncaughtException(thread, throwable)
        }
    }
}
