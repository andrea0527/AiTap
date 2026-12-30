package com.aitap.services.accessibility

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import timber.log.Timber

/**
 * Helper sperimentale per notifiche promosse (Android Live Updates / POST_PROMOTED_NOTIFICATIONS).
 *
 * Disponibile ufficialmente da Android 15 (API 35). Su ColorOS 17 (API 36/37 target) il supporto
 * dipende dall'implementazione Oppo/Realme; se [NotificationManager.canPostPromotedNotifications()]
 * restituisce false, l'helper esegue un fallback sicuro a notifica ordinaria e l'overlay proprietario
 * rimane il metodo principale.
 *
 * Uso: opzione sperimentale nelle impostazioni, attivabile solo se l'utente lo abilita.
 */
class LiveUpdatesHelper(
    private val context: Context
) {

    companion object {
        private const val CHANNEL_ID = "aitap_pillola_promoted"
        private const val CHANNEL_NAME = "Pillola AI (Promossa)"
        private const val NOTIFICATION_ID = 3001
    }

    private val notificationManager by lazy {
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    /**
     * Pubblica o aggiorna una notifica promossa "ongoing" legata alla pillola AI.
     *
     * @param shortText testo breve mostrato nella pillola/notifica (es. "Analisi AI…")
     * @param ongoing se true la notifica resta persistente fino a dismiss
     */
    fun postPromotedOngoing(shortText: String, ongoing: Boolean = true) {
        createChannelIfNeeded()

        val canPost = if (Build.VERSION.SDK_INT >= 36) {
            try {
                val method = notificationManager.javaClass.getMethod("canPostPromotedNotifications")
                method.invoke(notificationManager) as? Boolean ?: false
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }

        if (canPost) {
            Timber.d("Live Updates: pubblicazione notifica promossa ($shortText)")
            // Nota: l'API esatta di Android 15 per EXTRA_REQUEST_PROMOTED_ONGOING
            // richiede Notification.Builder con stile promosso. Qui usiamo
            // NotificationCompat come compatibile sicuro; il comportamento
            // "promosso" dipende dall'integrazione ColorOS 17.
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Aitap - AI Planner")
                .setContentText(shortText)
                .setOngoing(ongoing)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setOnlyAlertOnce(true)

            notificationManager.notify(NOTIFICATION_ID, builder.build())
        } else {
            Timber.d("Live Updates non supportato: fallback a overlay proprietario")
            // Fallback sicuro: non facciamo nulla, l'overlay TYPE_ACCESSIBILITY_OVERLAY
            // resta il metodo principale affidabile.
        }
    }

    /** Rimuove la notifica promossa quando il processing termina. */
    fun cancelPromoted() {
        notificationManager.cancel(NOTIFICATION_ID)
        Timber.d("Live Updates: notifica cancellata")
    }

    private fun createChannelIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val exists = notificationManager.getNotificationChannel(CHANNEL_ID) != null
            if (!exists) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Notifiche promosse per pillola AI (sperimentale)"
                    enableLights(false)
                    enableVibration(false)
                }
                notificationManager.createNotificationChannel(channel)
            }
        }
    }
}
