package com.aitap.domain.reminder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.aitap.di.AppContainer
import timber.log.Timber

/**
 * Worker che consegna il promemoria quando arriva il momento.
 *
 * Verifica che l'item esista ancora nel Mind Space, non sia archiviato o
 * dismesso e che il promemoria non sia stato spostato nel futuro. In tal caso
 * aggiorna `reminderNotifiedAt` e mostra la notifica heads-up con azioni
 * "Fatto" e "Tra 10 min".
 */
class ReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val itemId = inputData.getString(ReminderScheduler.KEY_ITEM_ID) ?: return Result.success()
        AppContainer.init(applicationContext)

        return try {
            val dao = AppContainer.appDatabase.mindItemDao()
            val item = dao.getById(itemId) ?: run {
                Timber.i("ReminderWorker: item %s non trovato (mai salvato o eliminato)", itemId)
                return Result.success()
            }
            if (item.reminderDone || item.isArchived) {
                Timber.i("ReminderWorker: promemoria non attivo per %s", itemId)
                return Result.success()
            }
            val title = item.reminderTitle?.takeIf { it.isNotBlank() }
            val at = item.reminderAt
            if (title == null || at == null) return Result.success()

            val now = System.currentTimeMillis()
            if (at > now + 5_000L) {
                // Promemoria spostato nel futuro dopo l'accodamento del lavoro.
                ReminderScheduler.schedule(applicationContext, itemId, at)
                return Result.success()
            }

            dao.update(item.copy(reminderNotifiedAt = now, updatedAt = now))
            ReminderNotifier.show(applicationContext, item, title)
            Timber.i("ReminderWorker: notifica inviata per %s (%s)", itemId, title)
            Result.success()
        } catch (e: Exception) {
            Timber.e(e, "ReminderWorker: errore consegna promemoria %s", itemId)
            Result.retry()
        }
    }
}
