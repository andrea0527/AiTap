package com.aitap.ui.mindspace

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HideImage
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aitap.R
import com.aitap.data.room.entities.Collection
import com.aitap.data.room.entities.CollectionWithCount
import com.aitap.data.room.entities.MindItem
import com.aitap.di.AppContainer
import com.aitap.domain.usecase.CreateCalendarEventUseCaseImpl
import com.aitap.domain.usecase.decodeMindHighlights
import com.aitap.ui.theme.AitapShapes
import com.aitap.ui.theme.components.WavyProgressIndicator
import com.aitap.ui.theme.expressive.BadgePill
import com.aitap.ui.theme.expressive.ExpressiveActionPill
import com.aitap.ui.theme.expressive.ExpressiveMotion
import com.aitap.ui.theme.expressive.ExpressiveSectionLabel
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class AttributeEditTarget(
    val originalKey: String?,
    val key: String,
    val value: String
)

/**
 * Scheda dettaglio espressiva del Mind Space: bottom sheet con angoli
 * superiori a 36.dp, maniglia flottante e apertura elastica.
 *
 * Mostra anteprima screenshot (con "Ri-cerchia" e "Rimuovi solo foto"), titolo,
 * riassunto, highlights, attributi dinamici come chip editabili, raccolte
 * assegnate, app/link sorgente cliccabili e azioni smart in FlowRow di pillole
 * tattili. Preserva il promemoria proattivo e la modifica manuale inline.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MindItemDetailDialog(
    item: MindItem,
    onClose: () -> Unit,
    onDelete: () -> Unit,
    onUpdate: (MindItem) -> Unit,
    onSetArchived: (MindItem, Boolean) -> Unit,
    isAnalyzing: Boolean = false,
    onReanalyze: () -> Unit = {},
    collections: List<CollectionWithCount> = emptyList(),
    assignedCollectionIds: Set<String> = emptySet(),
    onToggleCollection: (Collection, Boolean) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val calendarUseCase = remember(context) {
        CreateCalendarEventUseCaseImpl(context, AppContainer.settingsDataStore)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val localScope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = { message ->
        localScope.launch { snackbarHostState.showSnackbar(message) }
    }

    val fullImage by produceState<ImageBitmap?>(initialValue = null, item.imagePath) {
        value = withContext(Dispatchers.IO) {
            val path = item.imagePath ?: return@withContext null
            if (!File(path).exists()) return@withContext null
            runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull()
        }
    }
    val hasImageFile = remember(item.imagePath, item.thumbPath) {
        val path = item.imagePath?.takeIf { it.isNotBlank() }
            ?: item.thumbPath?.takeIf { it.isNotBlank() }
        path != null && runCatching { File(path).exists() }.getOrDefault(false)
    }
    val tagList = remember(item.tags) { decodeMindTags(item.tags) }
    val attributes = remember(item.attributesJson) { parseDetailAttributes(item.attributesJson) }
    val hasImageRef = !item.imagePath.isNullOrBlank() || !item.thumbPath.isNullOrBlank()
    val showTypographicHero = !hasImageRef
    val highlights = remember(item.highlights) { decodeMindHighlights(item.highlights) }

    // Rimuove solo il riferimento e il file foto, mantenendo intatta la nota.
    val removePhoto: () -> Unit = {
        localScope.launch {
            val paths = listOfNotNull(item.imagePath, item.thumbPath)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            val referencedElsewhere = withContext(Dispatchers.IO) {
                if (paths.isEmpty()) {
                    emptySet()
                } else {
                    runCatching {
                        val others = AppContainer.mindItemRepository.getAllOnce()
                            .filter { it.id != item.id }
                        paths.filterTo(mutableSetOf()) { path ->
                            others.any { other ->
                                other.imagePath == path || other.thumbPath == path
                            }
                        }
                    }.getOrDefault(paths.toSet())
                }
            }
            onUpdate(
                item.copy(
                    imagePath = null,
                    thumbPath = null,
                    hasImageOnDisk = false,
                    updatedAt = System.currentTimeMillis()
                )
            )
            val deletable = paths.filter { it !in referencedElsewhere }
            if (deletable.isNotEmpty()) {
                withContext(Dispatchers.IO) {
                    deletable.forEach { path -> runCatching { File(path).delete() } }
                }
            }
            showMessage(context.getString(R.string.detail_remove_photo_done))
        }
    }

    // Stato modifica manuale inline.
    var editing by remember(item.id) { mutableStateOf(false) }
    var editTitle by remember(item.id) { mutableStateOf("") }
    var editCategory by remember(item.id) { mutableStateOf("") }
    var editTags by remember(item.id) { mutableStateOf("") }
    var editText by remember(item.id) { mutableStateOf("") }

    // Stato overlay "Ri-cerchia" e dialog attributi.
    var showRelasso by remember(item.id) { mutableStateOf(false) }
    var attributeTarget by remember(item.id) { mutableStateOf<AttributeEditTarget?>(null) }

    // Animazione elastica di comparsa dell'anteprima nel sheet.
    var appeared by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(item.id) { appeared = true }
    val previewScale by animateFloatAsState(
        targetValue = if (appeared) 1f else 0.92f,
        animationSpec = ExpressiveMotion.SpatialBouncy(),
        label = "detail_preview_scale"
    )

    val locationText = item.location?.trim().orEmpty()
    val sourceUrl = item.sourceUrl?.trim().orEmpty()
    val eventStart = item.eventStart
    val searchQuery = listOf(item.title, item.summary)
        .firstOrNull { !it.isNullOrBlank() }
        ?.trim()
    val relassoImagePath = item.imagePath?.takeIf { it.isNotBlank() }
        ?: item.thumbPath?.takeIf { it.isNotBlank() }
    val appLaunchIntent = remember(item.packageName) {
        runCatching {
            item.packageName?.takeIf { it.isNotBlank() }?.let {
                context.packageManager.getLaunchIntentForPackage(it)
            }
        }.getOrNull()
    }

    val startExternalIntent: (Intent) -> Boolean = { intent ->
        runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
    }

    val saveAttribute: (String?, String, String) -> Unit = { oldKey, newKey, newValue ->
        val updated = LinkedHashMap(attributes)
        if (oldKey != null) updated.remove(oldKey)
        val cleanKey = newKey.trim()
        val cleanValue = newValue.trim()
        if (cleanKey.isNotEmpty() && cleanValue.isNotEmpty()) updated[cleanKey] = cleanValue
        val json = if (updated.isEmpty()) null else Gson().toJson(updated)
        onUpdate(
            item.copy(
                attributesJson = json,
                updatedAt = System.currentTimeMillis()
            )
        )
        showMessage("Dettagli aggiornati.")
    }

    BackHandler(enabled = showRelasso) { showRelasso = false }

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheetState,
        shape = AitapShapes.sheet,
        containerColor = cs.surfaceContainerLow,
        tonalElevation = 2.dp,
        dragHandle = { FloatingSheetHandle() }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .imePadding()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 14.dp)
            ) {
                // --- Header ---------------------------------------------------
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (editing) {
                            stringResource(R.string.detail_edit)
                        } else {
                            item.title?.takeIf { it.isNotBlank() }
                                ?: stringResource(R.string.detail_untitled)
                        },
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 28.sp
                        ),
                        color = cs.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = CircleShape,
                        color = cs.surfaceContainerHigh,
                        contentColor = cs.onSurfaceVariant
                    ) {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.detail_close),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // --- Badge categoria / archiviato / tag -----------------------
                if (item.category != null || item.isArchived || tagList.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        item.category?.takeIf { it.isNotBlank() }?.let { category ->
                            BadgePill(text = category, color = cs.primary)
                        }
                        if (item.isArchived) {
                            BadgePill(
                                text = stringResource(R.string.detail_archived_badge),
                                color = cs.tertiary
                            )
                        }
                        tagList.take(4).forEach { tag ->
                            BadgePill(text = "#$tag", color = cs.secondary)
                        }
                        if (tagList.size > 4) {
                            BadgePill(text = "+${tagList.size - 4}", color = cs.onSurfaceVariant)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                if (editing) {
                    // --- Modifica manuale inline ------------------------------
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(11.dp)
                    ) {
                        OutlinedTextField(
                            value = editTitle,
                            onValueChange = { editTitle = it },
                            label = { Text(text = stringResource(R.string.detail_edit_title)) },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = editCategory,
                            onValueChange = { editCategory = it },
                            label = { Text(text = stringResource(R.string.detail_edit_category)) },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = editTags,
                            onValueChange = { editTags = it },
                            label = { Text(text = stringResource(R.string.detail_edit_tags)) },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = editText,
                            onValueChange = { editText = it },
                            label = { Text(text = stringResource(R.string.detail_edit_text)) },
                            minLines = 3,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ExpressiveActionPill(
                            label = stringResource(R.string.detail_cancel),
                            onClick = { editing = false },
                            containerColor = cs.surfaceContainerHigh,
                            contentColor = cs.onSurface
                        )
                        ExpressiveActionPill(
                            label = stringResource(R.string.detail_save),
                            icon = Icons.Default.Check,
                            onClick = {
                                val cleanedTags = editTags
                                    .split(",")
                                    .map { it.trim() }
                                    .filter { it.isNotEmpty() }
                                    .distinct()
                                val updated = item.copy(
                                    title = editTitle.trim().takeIf { it.isNotEmpty() },
                                    category = editCategory.trim().takeIf { it.isNotEmpty() },
                                    tags = if (cleanedTags.isEmpty()) {
                                        null
                                    } else {
                                        Gson().toJson(cleanedTags)
                                    },
                                    extractedText = editText.trim().takeIf { it.isNotEmpty() },
                                    updatedAt = System.currentTimeMillis()
                                )
                                onUpdate(updated)
                                editing = false
                                showMessage(context.getString(R.string.detail_saved))
                            },
                            containerColor = cs.primary,
                            contentColor = cs.onPrimary
                        )
                    }
                } else {
                    // --- Contenuto scrollabile --------------------------------
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (hasImageRef) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        scaleX = previewScale
                                        scaleY = previewScale
                                    }
                                    .height(232.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(cs.surfaceContainerHighest),
                                contentAlignment = Alignment.Center
                            ) {
                                val bmp = fullImage
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = stringResource(R.string.detail_preview_desc),
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Fit
                                    )
                                } else {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.HideImage,
                                            contentDescription = null,
                                            tint = cs.onSurfaceVariant,
                                            modifier = Modifier.size(34.dp)
                                        )
                                        Text(
                                            text = "Anteprima non disponibile",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = cs.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val canRelasso = hasImageFile && relassoImagePath != null
                                if (canRelasso) {
                                    ExpressiveActionPill(
                                        label = stringResource(R.string.detail_relasso),
                                        icon = Icons.Default.CropFree,
                                        onClick = { showRelasso = true },
                                        containerColor = cs.primaryContainer,
                                        contentColor = cs.onPrimaryContainer,
                                        compact = true
                                    )
                                }
                                ExpressiveActionPill(
                                    label = stringResource(R.string.detail_remove_photo),
                                    icon = Icons.Default.HideImage,
                                    onClick = removePhoto,
                                    containerColor = cs.surfaceContainerHigh,
                                    contentColor = cs.onSurfaceVariant,
                                    compact = true
                                )
                            }
                        } else {
                            AnimatedVisibility(
                                visible = appeared,
                                enter = fadeIn(tween(200)) +
                                    scaleIn(initialScale = 0.94f, animationSpec = ExpressiveMotion.SpatialBouncy())
                            ) {
                                TypographicDetailHero(
                                    item = item,
                                    category = item.category?.trim()?.takeIf { it.isNotBlank() }
                                )
                            }
                        }

                        if (isAnalyzing) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = cs.secondaryContainer,
                                contentColor = cs.onSecondaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    WavyProgressIndicator(
                                        modifier = Modifier.width(46.dp),
                                        colore = cs.onSecondaryContainer,
                                        altezza = 12.dp,
                                        numOnde = 2,
                                        spessore = 2.5.dp
                                    )
                                    Column {
                                        Text(
                                            text = stringResource(R.string.detail_analyzing_ai),
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = cs.onSecondaryContainer
                                        )
                                        Text(
                                            text = stringResource(R.string.detail_analyzing_subtitle),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSecondaryContainer.copy(alpha = 0.8f)
                                        )
                                    }
                                }
                            }
                        }

                        if (highlights.isNotEmpty()) {
                            ExpressiveSectionLabel(text = stringResource(R.string.detail_highlights_label))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = cs.primaryContainer,
                                contentColor = cs.onPrimaryContainer
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    highlights.forEach { point ->
                                        Row(
                                            verticalAlignment = Alignment.Top,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.AutoAwesome,
                                                contentDescription = null,
                                                tint = cs.primary,
                                                modifier = Modifier
                                                    .padding(top = 2.dp)
                                                    .size(15.dp)
                                            )
                                            SelectionContainer {
                                                Text(
                                                    text = point,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = cs.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (!showTypographicHero) {
                            item.summary?.takeIf { it.isNotBlank() }?.let { summary ->
                                ExpressiveSectionLabel(text = stringResource(R.string.detail_summary_label))
                                SelectionContainer {
                                    Text(
                                        text = summary,
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = cs.onSurface,
                                        lineHeight = 23.sp
                                    )
                                }
                            }
                        }

                        // --- Promemoria proattivo rilevato dall'AI -----------
                        item.reminderTitle?.takeIf { it.isNotBlank() }?.let { reminderTitle ->
                            val reminderDone = item.reminderDone
                            ExpressiveSectionLabel(text = stringResource(R.string.detail_reminder_label))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = if (reminderDone) {
                                    cs.surfaceContainerHigh
                                } else {
                                    cs.tertiaryContainer
                                },
                                contentColor = if (reminderDone) {
                                    cs.onSurfaceVariant
                                } else {
                                    cs.onTertiaryContainer
                                }
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.NotificationsActive,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = reminderTitle,
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.Bold
                                            ),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    item.reminderDueAt?.let { dueAt ->
                                        Text(
                                            text = stringResource(
                                                R.string.detail_reminder_due,
                                                formatReminderDateTime(dueAt)
                                            ),
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    item.reminderAt?.let { remindAt ->
                                        Text(
                                            text = stringResource(
                                                R.string.detail_reminder_alert_at,
                                                formatReminderDateTime(remindAt)
                                            ),
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    if (reminderDone) {
                                        Text(
                                            text = stringResource(R.string.detail_reminder_completed),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (!reminderDone) {
                                            ExpressiveActionPill(
                                                label = stringResource(R.string.detail_reminder_done),
                                                icon = Icons.Default.Check,
                                                onClick = {
                                                    onUpdate(
                                                        item.copy(
                                                            reminderDone = true,
                                                            updatedAt = System.currentTimeMillis()
                                                        )
                                                    )
                                                },
                                                containerColor = cs.primary,
                                                contentColor = cs.onPrimary,
                                                compact = true
                                            )
                                            ExpressiveActionPill(
                                                label = stringResource(R.string.detail_reminder_snooze),
                                                onClick = {
                                                    val now = System.currentTimeMillis()
                                                    val snoozedAt = now + 10 * 60_000L
                                                    onUpdate(
                                                        item.copy(
                                                            reminderAt = snoozedAt,
                                                            reminderDone = false,
                                                            reminderNotifiedAt = null,
                                                            updatedAt = now
                                                        )
                                                    )
                                                },
                                                containerColor = cs.surfaceContainerLowest.copy(alpha = 0.6f),
                                                contentColor = cs.onTertiaryContainer,
                                                compact = true
                                            )
                                        } else {
                                            ExpressiveActionPill(
                                                label = stringResource(R.string.detail_reminder_restore),
                                                onClick = {
                                                    val now = System.currentTimeMillis()
                                                    val nextAt = if (item.reminderAt == null || item.reminderAt <= now) {
                                                        now + 60_000L
                                                    } else {
                                                        item.reminderAt
                                                    }
                                                    onUpdate(
                                                        item.copy(
                                                            reminderDone = false,
                                                            reminderAt = nextAt,
                                                            reminderNotifiedAt = null,
                                                            updatedAt = now
                                                        )
                                                    )
                                                },
                                                containerColor = cs.secondaryContainer,
                                                contentColor = cs.onSecondaryContainer,
                                                compact = true
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // --- Attributi dinamici come chip editabili -----------
                        ExpressiveSectionLabel(text = stringResource(R.string.detail_attributes_label))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            attributes.forEach { (key, value) ->
                                ExpressiveActionPill(
                                    label = "${formatAttributeKey(key)}: $value",
                                    icon = Icons.Default.Edit,
                                    onClick = {
                                        attributeTarget = AttributeEditTarget(
                                            originalKey = key,
                                            key = key,
                                            value = value
                                        )
                                    },
                                    containerColor = cs.secondaryContainer,
                                    contentColor = cs.onSecondaryContainer,
                                    compact = true
                                )
                            }
                            ExpressiveActionPill(
                                label = "Aggiungi",
                                icon = Icons.Default.Add,
                                onClick = {
                                    attributeTarget = AttributeEditTarget(
                                        originalKey = null,
                                        key = "",
                                        value = ""
                                    )
                                },
                                containerColor = cs.surfaceContainerHigh,
                                contentColor = cs.onSurfaceVariant,
                                compact = true
                            )
                        }

                        // --- Raccolte assegnate --------------------------------
                        if (collections.isNotEmpty()) {
                            ExpressiveSectionLabel(text = "Raccolte")
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                collections.forEach { entry ->
                                    val collection = entry.collection
                                    val assigned = collection.id in assignedCollectionIds
                                    ExpressiveActionPill(
                                        label = collection.name,
                                        icon = if (assigned) {
                                            Icons.Default.Check
                                        } else {
                                            collectionIconFor(collection.iconKey, collection.name)
                                        },
                                        onClick = { onToggleCollection(collection, !assigned) },
                                        containerColor = if (assigned) {
                                            cs.primaryContainer
                                        } else {
                                            cs.surfaceContainerHigh
                                        },
                                        contentColor = if (assigned) {
                                            cs.onPrimaryContainer
                                        } else {
                                            cs.onSurface
                                        },
                                        compact = true
                                    )
                                }
                            }
                        }

                        // --- Link / app sorgente cliccabili -------------------
                        if (sourceUrl.isNotEmpty() || appLaunchIntent != null) {
                            ExpressiveSectionLabel(text = "Sorgente")
                            if (sourceUrl.isNotEmpty()) {
                                val displayUrl = remember(sourceUrl) { extractDisplayUrl(sourceUrl) }
                                val sourceInteraction = remember { MutableInteractionSource() }
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable(
                                            interactionSource = sourceInteraction,
                                            indication = null,
                                            onClick = {
                                                val started = openExternalUrl(context, sourceUrl)
                                                if (!started) {
                                                    showMessage(
                                                        context.getString(R.string.detail_link_open_failed)
                                                    )
                                                }
                                            }
                                        ),
                                    shape = RoundedCornerShape(20.dp),
                                    color = cs.primaryContainer.copy(alpha = 0.65f),
                                    contentColor = cs.onPrimaryContainer
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Link,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(R.string.detail_source_link_label),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onPrimaryContainer.copy(alpha = 0.78f)
                                            )
                                            Text(
                                                text = displayUrl,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }
                            appLaunchIntent?.let { launchIntent ->
                                val appInteraction = remember { MutableInteractionSource() }
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable(
                                            interactionSource = appInteraction,
                                            indication = null,
                                            onClick = {
                                                val started = startExternalIntent(launchIntent)
                                                if (!started) {
                                                    showMessage(
                                                        context.getString(R.string.detail_app_unavailable)
                                                    )
                                                }
                                            }
                                        ),
                                    shape = RoundedCornerShape(20.dp),
                                    color = cs.surfaceContainerHigh,
                                    contentColor = cs.onSurface
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "App sorgente",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = cs.onSurfaceVariant
                                            )
                                            Text(
                                                text = item.appLabel?.takeIf { it.isNotBlank() }
                                                    ?: stringResource(R.string.detail_open_app_source),
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // --- Azioni smart contestuali in pillole tattili ------
                        ExpressiveSectionLabel(text = stringResource(R.string.detail_smart_actions))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ExpressiveActionPill(
                                label = stringResource(R.string.detail_reanalyze),
                                icon = Icons.Default.AutoAwesome,
                                onClick = onReanalyze,
                                enabled = !isAnalyzing,
                                containerColor = cs.primaryContainer,
                                contentColor = cs.onPrimaryContainer,
                                compact = true
                            )
                            if (locationText.isNotEmpty()) {
                                ExpressiveActionPill(
                                    label = stringResource(R.string.detail_open_maps),
                                    icon = Icons.Default.Place,
                                    onClick = {
                                        val mapsUri = Uri.parse("geo:0,0?q=" + Uri.encode(locationText))
                                        val started = startExternalIntent(Intent(Intent.ACTION_VIEW, mapsUri))
                                        if (!started) {
                                            showMessage(context.getString(R.string.detail_maps_unavailable))
                                        }
                                    },
                                    compact = true
                                )
                            }
                            if (eventStart != null) {
                                ExpressiveActionPill(
                                    label = stringResource(R.string.detail_open_calendar),
                                    icon = Icons.Default.CalendarMonth,
                                    onClick = {
                                        val started = startExternalIntent(
                                            calendarUseCase.buildSafeInsertIntent(
                                                title = item.title?.takeIf { it.isNotBlank() }
                                                    ?: context.getString(R.string.detail_event_fallback),
                                                startMillis = eventStart,
                                                endMillis = item.eventEnd
                                                    ?: (eventStart + 60L * 60L * 1000L),
                                                location = item.location
                                            )
                                        )
                                        if (!started) {
                                            showMessage(context.getString(R.string.detail_calendar_unavailable))
                                        }
                                    },
                                    compact = true
                                )
                            }
                            if (sourceUrl.isNotEmpty()) {
                                ExpressiveActionPill(
                                    label = stringResource(R.string.detail_open_link),
                                    icon = Icons.Default.Link,
                                    onClick = {
                                        val started = openExternalUrl(context, sourceUrl)
                                        if (!started) {
                                            showMessage(context.getString(R.string.detail_link_open_failed))
                                        }
                                    },
                                    compact = true
                                )
                            }
                            searchQuery?.let { query ->
                                ExpressiveActionPill(
                                    label = stringResource(R.string.detail_search_google),
                                    icon = Icons.Default.Search,
                                    onClick = {
                                        val started = searchGoogle(context, query)
                                        if (!started) {
                                            showMessage(context.getString(R.string.detail_search_failed))
                                        }
                                    },
                                    compact = true
                                )
                            }
                            ExpressiveActionPill(
                                label = "Modifica rapida",
                                icon = Icons.Default.Edit,
                                onClick = {
                                    editTitle = item.title.orEmpty()
                                    editCategory = item.category.orEmpty()
                                    editTags = tagList.joinToString(", ")
                                    editText = item.extractedText.orEmpty()
                                    editing = true
                                },
                                containerColor = cs.secondaryContainer,
                                contentColor = cs.onSecondaryContainer,
                                compact = true
                            )
                            ExpressiveActionPill(
                                label = stringResource(R.string.detail_share),
                                icon = Icons.Default.Share,
                                onClick = {
                                    val shareText = composeMindItemShareText(item)
                                    if (shareText.isBlank()) {
                                        showMessage(context.getString(R.string.detail_no_text_share))
                                    } else if (!sharePlainText(
                                            context,
                                            shareText,
                                            context.getString(R.string.detail_share)
                                        )
                                    ) {
                                        showMessage(context.getString(R.string.detail_share_failed))
                                    }
                                },
                                compact = true
                            )
                            ExpressiveActionPill(
                                label = stringResource(R.string.detail_copy_text),
                                icon = Icons.Default.ContentCopy,
                                onClick = {
                                    val copyText = composeMindItemShareText(item)
                                    if (copyText.isBlank()) {
                                        showMessage(context.getString(R.string.detail_no_text_share))
                                    } else {
                                        val copied = copyTextToClipboard(context, copyText)
                                        showMessage(
                                            context.getString(
                                                if (copied) R.string.detail_copied else R.string.crop_generic_error
                                            )
                                        )
                                    }
                                },
                                compact = true
                            )
                            ExpressiveActionPill(
                                label = stringResource(
                                    if (item.isArchived) R.string.detail_restore else R.string.detail_archive
                                ),
                                icon = if (item.isArchived) Icons.Default.Unarchive else Icons.Default.Archive,
                                onClick = {
                                    val archiving = !item.isArchived
                                    onSetArchived(item, archiving)
                                    showMessage(
                                        context.getString(
                                            if (archiving) R.string.detail_archived_msg else R.string.detail_restored_msg
                                        )
                                    )
                                },
                                containerColor = cs.tertiaryContainer,
                                contentColor = cs.onTertiaryContainer,
                                compact = true
                            )
                            ExpressiveActionPill(
                                label = stringResource(R.string.detail_delete),
                                icon = Icons.Default.Delete,
                                onClick = onDelete,
                                containerColor = cs.errorContainer,
                                contentColor = cs.onErrorContainer,
                                compact = true
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }
            }

            // Snackbar locale visibile sopra il foglio dettaglio.
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            )

        }
    }

    // Overlay "Ri-cerchia" a schermo intero sopra lo sheet dettaglio.
    if (showRelasso) {
        Dialog(
            onDismissRequest = { showRelasso = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            ScreenshotRelassoOverlay(
                imagePath = relassoImagePath,
                sourceTitle = item.title,
                onClose = { showRelasso = false }
            )
        }
    }

    attributeTarget?.let { target ->
        AttributeEditorDialog(
            target = target,
            onDismiss = { attributeTarget = null },
            onConfirm = { oldKey, newKey, newValue ->
                saveAttribute(oldKey, newKey, newValue)
                attributeTarget = null
            }
        )
    }
}

@Composable
private fun AttributeEditorDialog(
    target: AttributeEditTarget,
    onDismiss: () -> Unit,
    onConfirm: (oldKey: String?, newKey: String, newValue: String) -> Unit
) {
    var key by remember(target) { mutableStateOf(target.key) }
    var value by remember(target) { mutableStateOf(target.value) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                text = if (target.originalKey == null) "Nuovo dettaglio" else "Modifica dettaglio",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it },
                    label = { Text(text = "Nome (es. genere)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(text = "Valore (es. Thriller)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(target.originalKey, key, value) },
                enabled = key.trim().isNotEmpty() && value.trim().isNotEmpty()
            ) {
                Text(text = "Salva", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (target.originalKey != null) {
                    TextButton(
                        onClick = { onConfirm(target.originalKey, target.originalKey, "") }
                    ) {
                        Text(
                            text = "Rimuovi",
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(text = "Annulla")
                }
            }
        }
    )
}

/**
 * Hero tipografico per gli elementi senza screenshot: icona della categoria e
 * testo narrativo (riassunto o testo della nota).
 */
@Composable
private fun TypographicDetailHero(
    item: MindItem,
    category: String?
) {
    val cs = MaterialTheme.colorScheme
    val (categoryIcon, categoryColor) = categoryVisual(category ?: item.type.name)
    val narrative = item.summary?.trim()?.takeIf { it.isNotBlank() }
        ?: item.extractedText?.trim()?.takeIf { it.isNotBlank() }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainerHigh,
        contentColor = cs.onSurface
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = categoryColor.copy(alpha = 0.16f),
                    contentColor = categoryColor,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = categoryIcon,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.detail_typo_badge).uppercase(Locale.ITALIAN),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp
                        ),
                        color = categoryColor
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = category ?: "Mind Space",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (narrative != null) {
                SelectionContainer {
                    Text(
                        text = narrative,
                        style = MaterialTheme.typography.bodyLarge,
                        color = cs.onSurface,
                        lineHeight = 24.sp
                    )
                }
            }
        }
    }
}

private fun parseDetailAttributes(raw: String?): Map<String, String> {
    val json = raw?.takeIf { it.isNotBlank() } ?: return emptyMap()
    return runCatching {
        val obj = JsonParser.parseString(json).asJsonObject
        val map = LinkedHashMap<String, String>()
        obj.entrySet().forEach { (key, value) ->
            if (key.isNotBlank() && value.isJsonPrimitive) {
                val text = value.asString.trim()
                if (text.isNotEmpty()) map[key] = text
            }
        }
        map
    }.getOrDefault(emptyMap())
}

private fun formatAttributeKey(key: String): String =
    key.replace('_', ' ')
        .trim()
        .replaceFirstChar { it.titlecase(Locale.ITALIAN) }

private fun extractDisplayUrl(url: String): String {
    val cleaned = url.trim()
        .removePrefix("https://")
        .removePrefix("http://")
        .removePrefix("www.")
    return if (cleaned.length > 44) cleaned.take(41) + "…" else cleaned
}

/** Formatta la data/ora di un promemoria in modo leggibile (es. "Mar 23 Dic, 18:00"). */
private fun formatReminderDateTime(millis: Long): String {
    val locale = Locale.ITALIAN
    val pattern = if (SimpleDateFormat("yyyy", locale).format(Date(millis)) ==
        SimpleDateFormat("yyyy", locale).format(Date(System.currentTimeMillis()))
    ) {
        "EEE d MMM, HH:mm"
    } else {
        "d MMM yyyy, HH:mm"
    }
    return SimpleDateFormat(pattern, locale)
        .format(Date(millis))
        .replaceFirstChar { it.titlecase(locale) }
}

/** Decodifica i tag JSON di un [MindItem] in una lista pulita. */
internal fun decodeMindTags(tagsJson: String?): List<String> {
    if (tagsJson.isNullOrBlank()) return emptyList()
    return runCatching {
        Gson().fromJson(tagsJson, List::class.java)
            ?.mapNotNull { it?.toString()?.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
    }.getOrDefault(emptyList())
}

/** Compone il testo condivisibile/copiabile di un elemento. */
internal fun composeMindItemShareText(item: MindItem): String = buildString {
    item.title?.takeIf { it.isNotBlank() }?.let { append(it) }
    item.summary?.takeIf { it.isNotBlank() }?.let {
        if (isNotEmpty()) append("\n\n")
        append(it)
    }
    item.extractedText?.takeIf { it.isNotBlank() }?.let {
        if (isNotEmpty()) append("\n\n")
        append(it)
    }
    item.sourceUrl?.takeIf { it.isNotBlank() }?.let {
        if (isNotEmpty()) append("\n\n")
        append(it)
    }
}.trim()

/** Copia testo negli appunti; restituisce false in caso di errore. */
internal fun copyTextToClipboard(context: Context, text: String): Boolean = runCatching {
    val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        ?: return@runCatching false
    manager.setPrimaryClip(ClipData.newPlainText("Aitap", text))
    true
}.getOrDefault(false)

/** Avvia il chooser di condivisione testo; restituisce false se non risolvibile. */
internal fun sharePlainText(context: Context, text: String, chooserTitle: String): Boolean =
    runCatching {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(
            Intent.createChooser(send, chooserTitle)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    }.getOrDefault(false)

/** Riconosce se una stringa (es. contenuto QR) è un URL web. */
internal fun looksLikeWebUrl(raw: String): Boolean {
    val value = raw.trim()
    if (value.isEmpty() || value.contains(' ')) return false
    if (value.startsWith("http://", ignoreCase = true) ||
        value.startsWith("https://", ignoreCase = true) ||
        value.startsWith("www.", ignoreCase = true)
    ) {
        return true
    }
    return Regex("^[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+(/\\S*)?$").matches(value)
}

/** Aggiunge lo schema https:// se mancante. */
internal fun normalizeWebUrl(raw: String): String {
    val value = raw.trim()
    return if (value.startsWith("http://", ignoreCase = true) ||
        value.startsWith("https://", ignoreCase = true)
    ) {
        value
    } else {
        "https://$value"
    }
}

/** Apre un URL nel browser; restituisce false se nessuna app lo risolve. */
internal fun openExternalUrl(context: Context, rawUrl: String): Boolean = runCatching {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return@runCatching false
    val hasScheme = trimmed.contains("://") ||
        trimmed.startsWith("mailto:", ignoreCase = true) ||
        trimmed.startsWith("tel:", ignoreCase = true) ||
        trimmed.startsWith("sms:", ignoreCase = true) ||
        trimmed.startsWith("geo:", ignoreCase = true)
    val finalUrl = if (hasScheme) trimmed else normalizeWebUrl(trimmed)
    context.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse(finalUrl))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    true
}.getOrDefault(false)

/** Cerca una query su Google nel browser; restituisce false in caso di errore. */
internal fun searchGoogle(context: Context, query: String): Boolean = runCatching {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return@runCatching false
    val url = "https://www.google.com/search?q=" + Uri.encode(trimmed)
    context.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse(url))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    true
}.getOrDefault(false)
