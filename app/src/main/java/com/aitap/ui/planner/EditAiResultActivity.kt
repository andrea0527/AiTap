package com.aitap.ui.planner

import android.app.DatePickerDialog
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aitap.data.room.entities.ItemType
import com.aitap.di.AppContainer
import com.aitap.domain.reminder.ReminderScheduler
import com.aitap.domain.usecase.CreateCalendarEventUseCaseImpl
import com.aitap.domain.usecase.ScreenshotRetention
import com.aitap.services.doubletap.AiActionReceiver
import com.aitap.services.doubletap.PendingAiAction
import com.aitap.services.doubletap.PendingAiActionStore
import com.aitap.services.doubletap.PendingRetryStore
import com.aitap.services.doubletap.RetryPayload
import com.aitap.ui.theme.AitapTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Sheet di modifica rapida aperto dal pulsante "Modifica" della notifica.
 * Permette di correggere titolo, categoria, riassunto, data/ora e luogo prima
 * di salvare nel Mind Space e/o direttamente nel calendario.
 */
class EditAiResultActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        disableTransitions()
        super.onCreate(savedInstanceState)

        val notifId = intent.getIntExtra(AiActionReceiver.EXTRA_NOTIFICATION_ID, -1)
        val pending = if (notifId != -1) PendingAiActionStore.get(notifId) else null
        if (pending == null) {
            Toast.makeText(this, "Contenuto scaduto o già salvato.", Toast.LENGTH_SHORT).show()
            finish()
            disableTransitions()
            return
        }

        // Rimuove la notifica quando l'utente entra in modifica
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(pending.notificationId)

        setContent {
            AitapTheme {
                EditAiResultSheet(
                    pending = pending,
                    onSave = { updatedTitle, updatedSummary, updatedCategory, saveAsEvent, startMs, endMs, location ->
                        PendingAiActionStore.take(pending.notificationId)
                        saveEdited(
                            pending = pending,
                            title = updatedTitle,
                            summary = updatedSummary,
                            category = updatedCategory,
                            saveAsEvent = saveAsEvent,
                            startMillis = startMs,
                            endMillis = endMs,
                            location = location
                        )
                    },
                    onRetry = {
                        PendingAiActionStore.take(pending.notificationId)
                        launchRetry(pending)
                    },
                    onDiscard = {
                        PendingAiActionStore.take(pending.notificationId)
                        val path = pending.imagePath ?: pending.item.imagePath
                        path?.let { runCatching { File(it).delete() } }
                        finish()
                        disableTransitions()
                    }
                )
            }
        }
    }

    private fun saveEdited(
        pending: PendingAiAction,
        title: String,
        summary: String,
        category: String,
        saveAsEvent: Boolean,
        startMillis: Long,
        endMillis: Long,
        location: String?
    ) {
        val appContext = applicationContext
        val cleanTitle = title.trim().ifBlank { pending.item.title ?: "Elemento" }
        val cleanSummary = summary.trim().takeIf { it.isNotBlank() }
        val cleanCategory = category.trim().ifBlank { if (saveAsEvent) "Eventi" else "Note" }
        val cleanLocation = location?.trim()?.takeIf { it.isNotBlank() }

        val updatedItem = pending.item.copy(
            type = if (saveAsEvent) ItemType.EVENT else pending.item.type,
            title = cleanTitle,
            summary = cleanSummary,
            category = cleanCategory,
            eventStart = if (saveAsEvent) startMillis else null,
            eventEnd = if (saveAsEvent) endMillis else null,
            location = if (saveAsEvent) cleanLocation else pending.item.location
        )

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                AppContainer.mindItemRepository.insert(updatedItem)
                ScreenshotRetention.releaseAfterSaveIfDisabled(
                    settings = AppContainer.settingsDataStore,
                    repository = AppContainer.mindItemRepository,
                    savedItemIds = listOf(updatedItem.id),
                    fallbackPaths = listOfNotNull(pending.imagePath, pending.item.imagePath)
                )

                val toastMsg = if (saveAsEvent) {
                    val useCase = CreateCalendarEventUseCaseImpl(appContext, AppContainer.settingsDataStore)
                    val mode = useCase.insertDirectOrFallback(
                        title = cleanTitle,
                        startMillis = startMillis,
                        endMillis = endMillis,
                        location = cleanLocation,
                        notes = cleanSummary
                    )
                    when (mode) {
                        "direct" -> "Salvato nel calendario e nel Mind Space"
                        "intent" -> "Salvato nel Mind Space — conferma in Calendario"
                        else -> "Salvato nel Mind Space"
                    }
                } else {
                    updatedItem.reminderAt?.let { remindAt ->
                        runCatching { ReminderScheduler.schedule(appContext, updatedItem.id, remindAt) }
                    }
                    "Salvato nel Mind Space"
                }

                withContext(Dispatchers.Main) {
                    Toast.makeText(appContext, toastMsg, Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Timber.e(e, "EditAiResultActivity: errore salvataggio")
            }
        }

        finish()
        disableTransitions()
    }

    private fun launchRetry(pending: PendingAiAction) {
        val imagePath = pending.imagePath ?: pending.item.imagePath
        val sourceContext = pending.sourceContext
        if (imagePath.isNullOrBlank() || !File(imagePath).exists() || sourceContext == null) {
            Toast.makeText(this, "Immagine non più disponibile per riprovare.", Toast.LENGTH_SHORT).show()
            finish()
            disableTransitions()
            return
        }

        val payload = RetryPayload(
            imagePath = imagePath,
            sourceContext = sourceContext,
            isCropped = pending.isCropped,
            previousTitle = pending.item.title
        )

        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).launch {
            if (AppContainer.requiresForegroundForActiveAi()) {
                val retryId = UUID.randomUUID().toString()
                PendingRetryStore.put(retryId, payload)
                val retryIntent = android.content.Intent(applicationContext, RetryAiActivity::class.java).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    putExtra(RetryAiActivity.EXTRA_RETRY_ID, retryId)
                }
                applicationContext.startActivity(retryIntent)
            } else {
                AppContainer.doubleTapController.runRetryAndWait(
                    payload = payload,
                    userHint = null,
                    openMultiSelectIfForeground = false
                )
            }
        }
        finish()
        disableTransitions()
    }

    private fun disableTransitions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}

@Composable
private fun EditAiResultSheet(
    pending: PendingAiAction,
    onSave: (String, String, String, Boolean, Long, Long, String?) -> Unit,
    onRetry: () -> Unit,
    onDiscard: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current

    var title by remember { mutableStateOf(pending.calendarTitle ?: pending.item.title.orEmpty()) }
    var summary by remember { mutableStateOf(pending.item.summary.orEmpty()) }
    var category by remember { mutableStateOf(pending.item.category ?: if (pending.calendarTitle != null) "Eventi" else "Note") }
    var saveAsEvent by remember { mutableStateOf(pending.calendarTitle != null) }
    var startMillis by remember {
        mutableStateOf(pending.calendarStartMillis ?: (System.currentTimeMillis() + 3600_000L))
    }
    var endMillis by remember {
        mutableStateOf(pending.calendarEndMillis ?: (startMillis + 3600_000L))
    }
    var location by remember { mutableStateOf(pending.calendarLocation ?: pending.item.location.orEmpty()) }

    val dateFmt = remember { SimpleDateFormat("EEE d MMM yyyy", Locale.ITALIAN) }
    val timeFmt = remember { SimpleDateFormat("HH:mm", Locale.ITALIAN) }

    fun pickDate(current: Long, onPicked: (Long) -> Unit) {
        val cal = Calendar.getInstance().apply { timeInMillis = current }
        DatePickerDialog(
            context,
            { _, year, month, day ->
                val updated = Calendar.getInstance().apply {
                    timeInMillis = current
                    set(year, month, day)
                }
                onPicked(updated.timeInMillis)
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    fun pickTime(current: Long, onPicked: (Long) -> Unit) {
        val cal = Calendar.getInstance().apply { timeInMillis = current }
        TimePickerDialog(
            context,
            { _, hour, minute ->
                val updated = Calendar.getInstance().apply {
                    timeInMillis = current
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                }
                onPicked(updated.timeInMillis)
            },
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            true
        ).show()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.52f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .clickable(onClick = onDiscard),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            color = cs.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = false) {}
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(42.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(cs.outlineVariant)
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(cs.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Modifica prima di salvare",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = cs.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDiscard) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Chiudi",
                            tint = cs.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Titolo") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Categoria") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = { Text("Descrizione / Note") },
                    maxLines = 4,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = cs.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarMonth,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Aggiungi al calendario",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = saveAsEvent,
                            onCheckedChange = { saveAsEvent = it }
                        )
                    }
                }

                if (saveAsEvent) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                pickDate(startMillis) { newStart ->
                                    val duration = (endMillis - startMillis).coerceAtLeast(1800_000L)
                                    startMillis = newStart
                                    endMillis = newStart + duration
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(dateFmt.format(Date(startMillis)), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                pickTime(startMillis) { newStart ->
                                    val duration = (endMillis - startMillis).coerceAtLeast(1800_000L)
                                    startMillis = newStart
                                    endMillis = newStart + duration
                                }
                            },
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(timeFmt.format(Date(startMillis)), maxLines = 1)
                        }
                    }
                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text("Luogo (opzionale)") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onRetry,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.weight(0.38f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Riprova", maxLines = 1)
                    }
                    Button(
                        onClick = {
                            onSave(title, summary, category, saveAsEvent, startMillis, endMillis, location)
                        },
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.weight(0.62f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (saveAsEvent) "Salva evento" else "Salva", maxLines = 1)
                    }
                }
            }
        }
    }
}
