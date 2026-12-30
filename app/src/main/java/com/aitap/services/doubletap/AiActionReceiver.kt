package com.aitap.services.doubletap

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.app.RemoteInput
import com.aitap.data.room.entities.MindItem
import com.aitap.di.AppContainer
import com.aitap.domain.reminder.ReminderScheduler
import com.aitap.domain.usecase.CreateCalendarEventUseCaseImpl
import com.aitap.domain.usecase.ScreenshotRetention
import com.aitap.domain.usecase.SourceContext
import com.aitap.ui.planner.PendingMultiSelectionStore
import com.aitap.ui.planner.RetryAiActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Dati in attesa di conferma utente dalla notifica AI (Aggiungi / Riprova / No).
 */
data class PendingAiAction(
    val notificationId: Int,
    val item: MindItem,
    val calendarTitle: String? = null,
    val calendarStartMillis: Long? = null,
    val calendarEndMillis: Long? = null,
    val calendarLocation: String? = null,
    val imagePath: String? = null,
    val sourceContext: SourceContext? = null,
    val isCropped: Boolean = false,
    val multiSelectionId: String? = null
)

/** Payload passato al flusso di "Riprova" (background o [RetryAiActivity]). */
data class RetryPayload(
    val imagePath: String,
    val sourceContext: SourceContext,
    val isCropped: Boolean,
    val previousTitle: String? = null
)

object PendingRetryStore {
    private val map = ConcurrentHashMap<String, RetryPayload>()

    fun put(id: String, payload: RetryPayload) {
        map[id] = payload
    }

    fun take(id: String): RetryPayload? = map.remove(id)
}

object PendingAiActionStore {
    private val pending = ConcurrentHashMap<Int, PendingAiAction>()

    fun put(action: PendingAiAction) {
        pending[action.notificationId] = action
    }

    fun get(notificationId: Int): PendingAiAction? = pending[notificationId]

    fun take(notificationId: Int): PendingAiAction? = pending.remove(notificationId)
}

/**
 * Ricevitore dei pulsanti azione sulla notifica AI ("Aggiungi" / "Riprova" / "No").
 */
class AiActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_ACCEPT = "com.aitap.ACTION_AI_ACCEPT"
        const val ACTION_RETRY = "com.aitap.ACTION_AI_RETRY"
        const val ACTION_DISMISS = "com.aitap.ACTION_AI_DISMISS"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_MULTI_SELECTION_ID = "extra_multi_selection_id"
        const val REMOTE_INPUT_RETRY_HINT = "remote_input_retry_hint"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        if (notificationId == -1) return

        val appContext = context.applicationContext
        AppContainer.init(appContext)

        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(notificationId)

        val pending = PendingAiActionStore.take(notificationId)
        val multiId = intent.getStringExtra(EXTRA_MULTI_SELECTION_ID) ?: pending?.multiSelectionId

        when (intent.action) {
            ACTION_ACCEPT -> {
                if (pending == null) {
                    Timber.w("AiActionReceiver: azione scaduta o non trovata (id=$notificationId)")
                    return
                }
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        AppContainer.mindItemRepository.insert(pending.item)

                        // Ciclo di vita separato: se l'utente non conserva gli
                        // screenshot, il PNG viene eliminato subito dopo il
                        // salvataggio e l'item resta completo ma senza immagine.
                        ScreenshotRetention.releaseAfterSaveIfDisabled(
                            settings = AppContainer.settingsDataStore,
                            repository = AppContainer.mindItemRepository,
                            savedItemIds = listOf(pending.item.id),
                            fallbackPaths = listOfNotNull(
                                pending.imagePath,
                                pending.item.imagePath
                            )
                        )

                        val title = pending.calendarTitle
                        val start = pending.calendarStartMillis
                        val end = pending.calendarEndMillis
                        val toastMsg = if (title != null && start != null && end != null) {
                            val useCase = CreateCalendarEventUseCaseImpl(
                                appContext,
                                AppContainer.settingsDataStore
                            )
                            val mode = useCase.insertDirectOrFallback(
                                title = title,
                                startMillis = start,
                                endMillis = end,
                                location = pending.calendarLocation,
                                notes = pending.item.summary
                            )
                            Timber.i("AiActionReceiver: evento calendario aggiunto=$mode ($title)")
                            when (mode) {
                                "direct" -> "Salvato nel calendario e nel Mind Space"
                                "intent" -> "Salvato nel Mind Space — conferma in Calendario"
                                else -> "Salvato nel Mind Space"
                            }
                        } else {
                            pending.item.reminderAt?.let { remindAt ->
                                runCatching { ReminderScheduler.schedule(appContext, pending.item.id, remindAt) }
                            }
                            Timber.i("AiActionReceiver: elemento salvato nel Mind Space (${pending.item.title})")
                            "Aggiunto al Mind Space"
                        }

                        CoroutineScope(Dispatchers.Main).launch {
                            Toast.makeText(appContext, toastMsg, Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: Exception) {
                        Timber.e(e, "AiActionReceiver: errore salvataggio")
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            ACTION_RETRY -> {
                val userHint = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(REMOTE_INPUT_RETRY_HINT)
                    ?.toString()
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }

                val multi = multiId?.let { PendingMultiSelectionStore.remove(it) }
                val imagePath = pending?.imagePath ?: pending?.item?.imagePath ?: multi?.imagePath
                val sourceContext = pending?.sourceContext ?: multi?.sourceContext
                    ?: SourceContext(
                        packageName = pending?.item?.packageName,
                        appLabel = pending?.item?.appLabel,
                        url = pending?.item?.sourceUrl,
                        isHome = false,
                        isBrowser = false,
                        isSocial = false
                    )
                val isCropped = pending?.isCropped ?: multi?.isCropped ?: false

                if (imagePath.isNullOrBlank() || !File(imagePath).exists()) {
                    Toast.makeText(appContext, "Immagine non più disponibile per riprovare.", Toast.LENGTH_SHORT).show()
                    return
                }

                val payload = RetryPayload(
                    imagePath = imagePath,
                    sourceContext = sourceContext,
                    isCropped = isCropped,
                    previousTitle = pending?.item?.title
                )

                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
                    try {
                        val needsForeground = AppContainer.requiresForegroundForActiveAi()
                        if (needsForeground) {
                            val retryId = UUID.randomUUID().toString()
                            PendingRetryStore.put(retryId, payload)
                            val retryIntent = Intent(appContext, RetryAiActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                                putExtra(RetryAiActivity.EXTRA_RETRY_ID, retryId)
                                if (userHint != null) {
                                    putExtra(RetryAiActivity.EXTRA_USER_HINT, userHint)
                                }
                            }
                            appContext.startActivity(retryIntent)
                        } else {
                            AppContainer.doubleTapController.runRetryAndWait(
                                payload = payload,
                                userHint = userHint,
                                openMultiSelectIfForeground = false
                            )
                        }
                    } catch (e: Exception) {
                        Timber.e(e, "AiActionReceiver: errore avvio riprova")
                    } finally {
                        pendingResult.finish()
                    }
                }
            }

            ACTION_DISMISS -> {
                val multi = multiId?.let { PendingMultiSelectionStore.remove(it) }
                val path = pending?.imagePath ?: pending?.item?.imagePath ?: multi?.imagePath
                path?.let { runCatching { File(it).delete() } }
                Timber.i("AiActionReceiver: elemento scartato (id=$notificationId)")
            }
        }
    }
}
