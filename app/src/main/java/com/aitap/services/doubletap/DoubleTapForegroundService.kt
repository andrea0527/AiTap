package com.aitap.services.doubletap

import android.app.Service
import android.content.Intent
import android.os.IBinder
import timber.log.Timber

/**
 * Servizio legacy mantenuto solo per compatibilità con il manifest.
 *
 * Il rilevamento del doppio tap e l'analisi AI sono ora ospitati da
 * [com.aitap.services.accessibility.AitapAccessibilityService] tramite
 * [DoubleTapController]: non è più necessario un foreground service, quindi
 * non viene mostrata alcuna notifica persistente.
 */
class DoubleTapForegroundService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Se il sistema tenta di riavviare la vecchia istanza sticky, la chiudiamo subito.
        Timber.i("DoubleTapForegroundService legacy avviato: chiusura immediata senza notifica")
        stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
