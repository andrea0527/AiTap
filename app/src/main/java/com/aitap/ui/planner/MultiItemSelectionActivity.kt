package com.aitap.ui.planner

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aitap.data.room.entities.MindItem
import com.aitap.di.AppContainer
import com.aitap.domain.reminder.ReminderScheduler
import com.aitap.domain.usecase.CreateCalendarEventUseCaseImpl
import com.aitap.domain.usecase.ScreenshotRetention
import com.aitap.domain.usecase.SourceContext
import com.aitap.ui.theme.AitapTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class CandidateKind(val label: String) {
    EVENT("Evento"),
    REMINDER("Promemoria"),
    MEMORY("Mind Space")
}

data class SelectableAiCandidate(
    val id: String = UUID.randomUUID().toString(),
    val kind: CandidateKind,
    val item: MindItem,
    val calendarTitle: String? = null,
    val calendarStartMillis: Long? = null,
    val calendarEndMillis: Long? = null,
    val calendarLocation: String? = null,
    val subtitle: String? = null,
    val detailLine: String? = null,
    val selected: Boolean = true,
    val isRegenerating: Boolean = false
)

data class PendingMultiSelection(
    val selectionId: String,
    val notificationId: Int? = null,
    val imagePath: String?,
    val sourceContext: SourceContext,
    val engineLabel: String,
    val isCropped: Boolean,
    val candidates: List<SelectableAiCandidate>
)

object PendingMultiSelectionStore {
    private val map = ConcurrentHashMap<String, PendingMultiSelection>()

    fun put(selection: PendingMultiSelection) {
        map[selection.selectionId] = selection
    }

    fun get(selectionId: String): PendingMultiSelection? = map[selectionId]

    fun remove(selectionId: String): PendingMultiSelection? = map.remove(selectionId)
}

/**
 * Schermata di scelta multipla quando l'AI trova più elementi nello stesso
 * screenshot (es. 2 appuntamenti, 1 evento + 1 cosa da ricordare, 1 nota + 2 promemoria).
 * Consente di spuntare cosa salvare o rigenerare un singolo elemento in primo piano.
 */
class MultiItemSelectionActivity : ComponentActivity() {

    companion object {
        const val EXTRA_SELECTION_ID = "extra_selection_id"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        disableTransitions()
        super.onCreate(savedInstanceState)

        val selectionId = intent.getStringExtra(EXTRA_SELECTION_ID)
        val initial = selectionId?.let { PendingMultiSelectionStore.get(it) }
        if (initial == null || selectionId == null) {
            finish()
            disableTransitions()
            return
        }

        // Cancella la notifica associata una volta aperta la schermata
        initial.notificationId?.let { notifId ->
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(notifId)
        }

        setContent {
            AitapTheme {
                MultiItemSelectionScreen(
                    initial = initial,
                    onRegenerateItem = { candidate, hint ->
                        AppContainer.doubleTapController.regenerateCandidate(
                            candidate = candidate,
                            imagePath = initial.imagePath,
                            sourceContext = initial.sourceContext,
                            isCropped = initial.isCropped,
                            userHint = hint
                        )
                    },
                    onSaveSelected = { selected ->
                        saveSelected(initial, selected)
                        PendingMultiSelectionStore.remove(selectionId)
                    },
                    onCancel = {
                        PendingMultiSelectionStore.remove(selectionId)
                        initial.imagePath?.let { path -> runCatching { File(path).delete() } }
                        finish()
                        disableTransitions()
                    }
                )
            }
        }
    }

    private fun saveSelected(
        selection: PendingMultiSelection,
        selected: List<SelectableAiCandidate>
    ) {
        if (selected.isEmpty()) {
            selection.imagePath?.let { path -> runCatching { File(path).delete() } }
            finish()
            disableTransitions()
            return
        }

        val appContext = applicationContext
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + Dispatchers.IO
        )
        scope.launch {
            var eventsAdded = 0
            var remindersSaved = 0
            var notesSaved = 0
            val savedIds = mutableListOf<String>()
            val calendarUseCase = CreateCalendarEventUseCaseImpl(
                appContext,
                AppContainer.settingsDataStore
            )

            selected.forEach { candidate ->
                try {
                    val toSave = candidate.item.copy(
                        id = UUID.randomUUID().toString(),
                        hasImageOnDisk = !candidate.item.imagePath.isNullOrBlank()
                    )
                    AppContainer.mindItemRepository.insert(toSave)
                    savedIds += toSave.id

                    if (candidate.kind == CandidateKind.EVENT &&
                        candidate.calendarTitle != null &&
                        candidate.calendarStartMillis != null &&
                        candidate.calendarEndMillis != null
                    ) {
                        val ok = calendarUseCase.insert(
                            title = candidate.calendarTitle,
                            startMillis = candidate.calendarStartMillis,
                            endMillis = candidate.calendarEndMillis,
                            location = candidate.calendarLocation
                        )
                        if (ok) eventsAdded++
                    } else if (candidate.kind == CandidateKind.REMINDER) {
                        toSave.reminderAt?.let { remindAt ->
                            runCatching { ReminderScheduler.schedule(appContext, toSave.id, remindAt) }
                        }
                        remindersSaved++
                    } else {
                        notesSaved++
                    }
                } catch (e: Exception) {
                    Timber.e(e, "MultiItemSelectionActivity: errore salvataggio ${candidate.kind}")
                }
            }

            // Tutti i candidati della selezione condividono lo stesso PNG:
            // se la conservazione è disattivata, azzeriamo i riferimenti sugli
            // item salvati ed eliminiamo il file solo se nessuno lo usa più.
            runCatching {
                ScreenshotRetention.releaseAfterSaveIfDisabled(
                    settings = AppContainer.settingsDataStore,
                    repository = AppContainer.mindItemRepository,
                    savedItemIds = savedIds,
                    fallbackPaths = listOfNotNull(selection.imagePath)
                )
            }.onFailure { error ->
                Timber.w(error, "MultiItemSelectionActivity: pulizia screenshot non riuscita")
            }

            withContext(Dispatchers.Main) {
                val summary = buildList {
                    if (eventsAdded > 0) add("$eventsAdded eventi")
                    if (remindersSaved > 0) add("$remindersSaved promemoria")
                    if (notesSaved > 0) add("$notesSaved note")
                }.joinToString(", ").ifBlank { "${selected.size} elementi" }
                Toast.makeText(appContext, "Salvati: $summary", Toast.LENGTH_SHORT).show()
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
private fun MultiItemSelectionScreen(
    initial: PendingMultiSelection,
    onRegenerateItem: suspend (SelectableAiCandidate, String?) -> SelectableAiCandidate?,
    onSaveSelected: (List<SelectableAiCandidate>) -> Unit,
    onCancel: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var candidates by remember { mutableStateOf(initial.candidates) }
    var regenTarget by remember { mutableStateOf<SelectableAiCandidate?>(null) }
    var regenHint by remember { mutableStateOf("") }
    var errorBanner by remember { mutableStateOf<String?>(null) }

    val selectedCount = candidates.count { it.selected }
    val anyRegenerating = candidates.any { it.isRegenerating }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.52f))
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            color = cs.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                // Maniglia
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(42.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(cs.outlineVariant)
                )
                Spacer(modifier = Modifier.height(14.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(cs.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = cs.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Trovati ${candidates.size} elementi",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = cs.onSurface
                        )
                        Text(
                            text = "${initial.engineLabel}${if (initial.isCropped) " · area cerchiata" else ""} · Spunta cosa salvare",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant
                        )
                    }
                }

                if (!errorBanner.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = cs.errorContainer
                    ) {
                        Text(
                            text = errorBanner.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onErrorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    items(candidates, key = { it.id }) { candidate ->
                        CandidateSelectionCard(
                            candidate = candidate,
                            onToggle = {
                                candidates = candidates.map {
                                    if (it.id == candidate.id) it.copy(selected = !it.selected) else it
                                }
                            },
                            onRegenerateClick = {
                                regenTarget = candidate
                                regenHint = ""
                                errorBanner = null
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onCancel,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.weight(0.4f)
                    ) {
                        Text("Annulla", maxLines = 1)
                    }
                    Button(
                        onClick = { onSaveSelected(candidates.filter { it.selected }) },
                        enabled = selectedCount > 0 && !anyRegenerating,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.weight(0.6f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Salva ($selectedCount)", maxLines = 1)
                    }
                }
            }
        }
    }

    regenTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { regenTarget = null },
            title = { Text("Rigenera ${target.kind.label}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Lascia vuoto per una rilettura più accurata oppure scrivi cosa vuoi estrarre meglio da questo elemento.",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = regenHint,
                        onValueChange = { regenHint = it },
                        label = { Text("Indicazione (facoltativa)") },
                        placeholder = { Text("es. estrai il titolo esatto / l'orario") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val hint = regenHint.trim().takeIf { it.isNotBlank() }
                        regenTarget = null
                        candidates = candidates.map {
                            if (it.id == target.id) it.copy(isRegenerating = true) else it
                        }
                        scope.launch {
                            val updated = onRegenerateItem(target, hint)
                            candidates = candidates.map { current ->
                                if (current.id != target.id) current
                                else if (updated != null) updated.copy(id = current.id, selected = true, isRegenerating = false)
                                else current.copy(isRegenerating = false)
                            }
                            if (updated == null) {
                                errorBanner = "Impossibile rigenerare questo elemento. Riprova."
                            }
                        }
                    }
                ) {
                    Text("Rigenera")
                }
            },
            dismissButton = {
                TextButton(onClick = { regenTarget = null }) {
                    Text("Annulla")
                }
            }
        )
    }
}

@Composable
private fun CandidateSelectionCard(
    candidate: SelectableAiCandidate,
    onToggle: () -> Unit,
    onRegenerateClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val (icon: ImageVector, badgeBg: Color, badgeFg: Color) = when (candidate.kind) {
        CandidateKind.EVENT -> Triple(Icons.Rounded.CalendarMonth, cs.tertiaryContainer, cs.onTertiaryContainer)
        CandidateKind.REMINDER -> Triple(Icons.Rounded.Alarm, cs.secondaryContainer, cs.onSecondaryContainer)
        CandidateKind.MEMORY -> Triple(Icons.Rounded.Bookmark, cs.primaryContainer, cs.onPrimaryContainer)
    }
    val shape = RoundedCornerShape(22.dp)

    Surface(
        shape = shape,
        color = if (candidate.selected) cs.surfaceContainerHigh else cs.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(
                width = if (candidate.selected) 1.5.dp else 1.dp,
                color = if (candidate.selected) cs.primary else cs.outlineVariant.copy(alpha = 0.6f),
                shape = shape
            )
            .clickable(enabled = !candidate.isRegenerating, onClick = onToggle)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = candidate.selected,
                    onCheckedChange = { onToggle() },
                    enabled = !candidate.isRegenerating
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = badgeBg
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = badgeFg,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = candidate.kind.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = badgeFg
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                if (candidate.isRegenerating) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(18.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    FilledTonalButton(
                        onClick = onRegenerateClick,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Rigenera", fontSize = 12.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = candidate.item.title.orEmpty().ifBlank { "Elemento rilevato" },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            candidate.detailLine?.takeIf { it.isNotBlank() }?.let { line ->
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = line,
                    style = MaterialTheme.typography.labelMedium,
                    color = cs.primary,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
            candidate.subtitle?.takeIf { it.isNotBlank() }?.let { sub ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        }
    }
}
