package com.aitap.ui.reminder

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.aitap.di.AppContainer
import com.aitap.domain.reminder.ReminderNotifier
import com.aitap.domain.reminder.ReminderScheduler
import com.aitap.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Piccolo bus in-process per aprire il dettaglio di un item quando l'utente
 * tocca la notifica di promemoria.
 */
object ReminderNavigation {
    private val _openItemId = MutableStateFlow<String?>(null)
    val openItemId: StateFlow<String?> = _openItemId.asStateFlow()

    fun requestOpen(itemId: String) {
        _openItemId.value = itemId
    }

    fun consume(itemId: String) {
        if (_openItemId.value == itemId) _openItemId.value = null
    }
}

/**
 * Activity trasparente (senza UI) che gestisce le azioni della notifica di
 * promemoria: "Fatto" ([ACTION_DONE]) e "Tra 10 min" ([ACTION_SNOOZE]).
 *
 * È registrata nel manifest come nuova Activity con tema translucido e
 * termina appena l'operazione sul database è stata completata.
 */
class ReminderActionActivity : ComponentActivity() {

    companion object {
        const val ACTION_OPEN_REMINDER = "com.aitap.ACTION_OPEN_REMINDER"
        const val ACTION_DONE = "com.aitap.ACTION_REMINDER_DONE"
        const val ACTION_SNOOZE = "com.aitap.ACTION_REMINDER_SNOOZE"
        const val EXTRA_ITEM_ID = "extra_reminder_item_id"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppContainer.init(applicationContext)

        val itemId = intent?.getStringExtra(EXTRA_ITEM_ID)
        if (itemId.isNullOrBlank()) {
            finish()
            return
        }

        when (intent?.action) {
            ACTION_DONE -> {
                ReminderNotifier.cancel(this, itemId)
                ReminderScheduler.cancel(this, itemId)
                Toast.makeText(this, "Promemoria completato", Toast.LENGTH_SHORT).show()
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val dao = AppContainer.appDatabase.mindItemDao()
                            val item = dao.getById(itemId) ?: return@runCatching
                            val now = System.currentTimeMillis()
                            dao.update(
                                item.copy(
                                    reminderDone = true,
                                    reminderNotifiedAt = item.reminderNotifiedAt ?: now,
                                    updatedAt = now
                                )
                            )
                        }.onFailure { Timber.w(it, "ReminderActionActivity: errore completamento") }
                    }
                    finish()
                }
            }

            ACTION_SNOOZE -> {
                ReminderNotifier.cancel(this, itemId)
                Toast.makeText(this, "Promemoria rinviato di 10 minuti", Toast.LENGTH_SHORT).show()
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val dao = AppContainer.appDatabase.mindItemDao()
                            val item = dao.getById(itemId) ?: return@runCatching
                            val now = System.currentTimeMillis()
                            val snoozedAt = now + ReminderScheduler.SNOOZE_MINUTES * 60_000L
                            dao.update(
                                item.copy(
                                    reminderAt = snoozedAt,
                                    reminderDone = false,
                                    reminderNotifiedAt = null,
                                    updatedAt = now
                                )
                            )
                            ReminderScheduler.schedule(applicationContext, itemId, snoozedAt)
                        }.onFailure { Timber.w(it, "ReminderActionActivity: errore snooze") }
                    }
                    finish()
                }
            }

            else -> {
                ReminderNavigation.requestOpen(itemId)
                startActivity(
                    Intent(this, MainActivity::class.java).apply {
                        action = ACTION_OPEN_REMINDER
                        putExtra(EXTRA_ITEM_ID, itemId)
                        flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                )
                finish()
            }
        }
    }
}
