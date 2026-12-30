package com.aitap.domain.reminder

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.aitap.data.room.entities.MindItem
import java.util.concurrent.TimeUnit

/**
 * Pianificazione dei promemoria tramite WorkManager.
 *
 * Ogni item con un promemoria attivo ha un lavoro univoco `reminder_<itemId>`
 * con ritardo calcolato su `reminderAt`. Non servono receiver o modifiche al
 * manifest: WorkManager registra internamente i propri componenti.
 */
object ReminderScheduler {

    const val KEY_ITEM_ID = "itemId"
    const val SNOOZE_MINUTES = 10

    private fun workName(itemId: String): String = "reminder_$itemId"

    /** Pianifica (o ri-pianifica) la notifica per [reminderAt] (epoch ms). */
    fun schedule(context: Context, itemId: String, reminderAt: Long) {
        val now = System.currentTimeMillis()
        val delay = (reminderAt - now).coerceAtLeast(0L)
        runCatching {
            val request = OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setInputData(workDataOf(KEY_ITEM_ID to itemId))
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                workName(itemId),
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    fun cancel(context: Context, itemId: String) {
        runCatching {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(workName(itemId))
        }
    }

    /**
     * Allinea lo stato del promemoria di [item] con WorkManager e la notifica:
     * - se attivo e futuro, pianifica il lavoro;
     * - se attivo ma già scaduto e mai notificato (es. item accettato in ritardo
     *   o pianificazione persa), lo esegue subito;
     * - se completato/archiviato/rimosso, annulla lavoro e notifica.
     */
    fun sync(context: Context, item: MindItem) {
        val appContext = context.applicationContext
        val title = item.reminderTitle?.takeIf { it.isNotBlank() }
        val at = item.reminderAt
        val active = title != null && at != null && !item.reminderDone && !item.isArchived
        if (active) {
            if (at!! > System.currentTimeMillis() || item.reminderNotifiedAt == null) {
                schedule(appContext, item.id, at)
            }
        } else {
            cancel(appContext, item.id)
            if (item.reminderDone || item.isArchived || at == null) {
                ReminderNotifier.cancel(appContext, item.id)
            }
        }
    }
}
