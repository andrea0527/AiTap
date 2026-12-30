package com.aitap.domain.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.aitap.R
import com.aitap.data.room.entities.MindItem
import com.aitap.ui.MainActivity
import com.aitap.ui.reminder.ReminderActionActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Canale, costruzione e invio delle notifiche di promemoria.
 *
 * Il canale "aitap_reminders" viene creato pigramente (nessuna modifica al
 * manifest) ad alta priorità, così il promemoria compare come heads-up.
 */
object ReminderNotifier {

    const val CHANNEL_ID = "aitap_reminders"
    private const val CHANNEL_NAME = "Promemoria intelligenti"

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Promemoria proattivi su azioni e scadenze rilevate dall'AI"
            enableLights(true)
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    /** ID stabile e positivo per la notifica di un item. */
    fun notificationId(itemId: String): Int =
        7000 + (itemId.hashCode() and 0x0FFFFFFF) % 100000

    fun show(context: Context, item: MindItem, title: String) {
        ensureChannel(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notifId = notificationId(item.id)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            action = ReminderActionActivity.ACTION_OPEN_REMINDER
            putExtra(ReminderActionActivity.EXTRA_ITEM_ID, item.id)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val doneIntent = Intent(context, ReminderActionActivity::class.java).apply {
            action = ReminderActionActivity.ACTION_DONE
            putExtra(ReminderActionActivity.EXTRA_ITEM_ID, item.id)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION
        }
        val donePending = PendingIntent.getActivity(
            context,
            notifId * 3 + 1,
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, ReminderActionActivity::class.java).apply {
            action = ReminderActionActivity.ACTION_SNOOZE
            putExtra(ReminderActionActivity.EXTRA_ITEM_ID, item.id)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION
        }
        val snoozePending = PendingIntent.getActivity(
            context,
            notifId * 3 + 2,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dueLine = item.reminderDueAt?.let { dueAt ->
            "Scadenza: ${formatDateTime(dueAt)}"
        }
        val body = buildString {
            append(dueLine ?: "Azione da svolgere")
            item.summary?.takeIf { it.isNotBlank() }?.let { summary ->
                append("\n").append(summary.take(160))
            }
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(dueLine ?: "Promemoria: $title")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .addAction(0, "Fatto", donePending)
            .addAction(0, "Tra 10 min", snoozePending)
            .build()

        runCatching { manager.notify(notifId, notification) }
    }

    fun cancel(context: Context, itemId: String) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { manager.cancel(notificationId(itemId)) }
    }

    fun formatDateTime(millis: Long): String {
        val locale = Locale.ITALIAN
        val today = SimpleDateFormat("yyyyMMdd", locale).format(Date())
        val day = SimpleDateFormat("yyyyMMdd", locale).format(Date(millis))
        return if (today == day) {
            "oggi alle ${SimpleDateFormat("HH:mm", locale).format(Date(millis))}"
        } else {
            SimpleDateFormat("EEE d MMM, HH:mm", locale)
                .format(Date(millis))
                .replaceFirstChar { it.titlecase(locale) }
        }
    }
}
