package com.aitap.ui.mindspace

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items as gridItems
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.aitap.R
import com.aitap.data.room.entities.Collection
import com.aitap.data.room.entities.CollectionWithCount
import com.aitap.data.room.entities.ItemType
import com.aitap.data.room.entities.MindItem
import com.aitap.di.AppContainer
import com.aitap.domain.model.PillolaState
import com.aitap.domain.reminder.ReminderNotifier
import com.aitap.domain.reminder.ReminderScheduler
import com.aitap.domain.repository.MindItemRepository
import com.aitap.domain.usecase.ComposedAnswer
import com.aitap.domain.usecase.CreateCalendarEventUseCaseImpl
import com.aitap.domain.usecase.MindSpaceCommandProcessor
import com.aitap.domain.usecase.MindSpaceCommandResult
import com.aitap.domain.usecase.ReanalyzeMindItemUseCase
import com.aitap.domain.usecase.SearchMindItemsUseCase
import com.aitap.domain.usecase.needsAiReanalysis
import com.aitap.services.accessibility.AitapAccessibilityService
import com.aitap.ui.reminder.ReminderNavigation
import com.aitap.ui.screenshots.ScreenshotManagerActivity
import com.aitap.ui.screenshots.formatScreenshotSize
import com.aitap.ui.settings.SettingsActivity
import com.aitap.ui.theme.AitapShapes
import com.aitap.ui.theme.AitapTheme
import com.aitap.ui.theme.components.ProgressiveBlur
import com.aitap.ui.theme.components.WavyProgressIndicator
import com.aitap.ui.theme.expressive.ExpressiveActionPill
import com.aitap.ui.theme.expressive.ExpressiveBackground
import com.aitap.ui.theme.expressive.ExpressiveMotion
import com.aitap.ui.theme.expressive.pressScale
import com.aitap.work.SemanticIndexWorker
import com.aitap.work.WorkManagerUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Schermata principale del Mind Space — Material 3 Expressive.
 */
class MindSpaceActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AitapTheme {
                MindSpaceScreen()
            }
        }
    }
}

private enum class IncomingKind { Event, Reminder }

private data class IncomingEntry(
    val item: MindItem,
    val kind: IncomingKind
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MindSpaceScreen() {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val viewModel = remember { MindSpaceViewModel(AppContainer.mindItemRepository) }
    val calendarUseCase = remember {
        CreateCalendarEventUseCaseImpl(context, AppContainer.settingsDataStore)
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val items by viewModel.items.collectAsStateWithLifecycle(initialValue = emptyList())
    val categories by viewModel.categories.collectAsStateWithLifecycle(initialValue = emptyList())
    val upcomingEvents by viewModel.upcomingEvents.collectAsStateWithLifecycle(initialValue = emptyList())
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle(initialValue = false)
    val selectedItem by viewModel.selectedItem.collectAsStateWithLifecycle(initialValue = null)
    val showDetail by viewModel.showDetail.collectAsStateWithLifecycle(initialValue = false)
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle(initialValue = null)
    val archiveMode by viewModel.archiveMode.collectAsStateWithLifecycle(initialValue = false)
    val analyzingItemId by viewModel.analyzingItemId.collectAsStateWithLifecycle(initialValue = null)
    val collections by viewModel.collections.collectAsStateWithLifecycle(initialValue = emptyList())
    val selectedCollectionId by viewModel.selectedCollectionId.collectAsStateWithLifecycle(initialValue = null)
    val collectionItemIds by viewModel.collectionItemIds.collectAsStateWithLifecycle(initialValue = emptySet())
    val commandProgress by viewModel.commandProgress.collectAsStateWithLifecycle(initialValue = null)
    val semanticTerms by viewModel.semanticTerms.collectAsStateWithLifecycle(initialValue = emptyList())
    val composedAnswer by viewModel.composedAnswer.collectAsStateWithLifecycle(initialValue = null)
    val isIndexing by viewModel.isIndexing.collectAsStateWithLifecycle(initialValue = false)
    val screenshotBytes by viewModel.screenshotBytes.collectAsStateWithLifecycle(initialValue = 0L)
    val selectedItemCollectionIds by viewModel.selectedItemCollectionIds
        .collectAsStateWithLifecycle(initialValue = emptySet())

    val query = viewModel.query
    val askInput = viewModel.askInput

    // Stato locale della barra AI e dello sheet "Nuova nota".
    var promptMode by remember { mutableStateOf(PromptMode.Search) }
    var showNoteComposer by remember { mutableStateOf(false) }
    var noteTitle by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var noteCategory by remember { mutableStateOf("") }

    // Apertura del dettaglio quando si tocca una notifica di promemoria.
    val openReminderItemId by ReminderNavigation.openItemId.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(openReminderItemId, items) {
        val targetId = openReminderItemId ?: return@LaunchedEffect
        val target = items.firstOrNull { it.id == targetId }
        if (target != null) {
            viewModel.selectItem(target)
            ReminderNavigation.consume(targetId)
        }
    }

    // Stato del servizio di accessibilità, aggiornato a ogni ON_RESUME.
    var accessibilityService by remember { mutableStateOf(AitapAccessibilityService.instance) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        accessibilityService = AitapAccessibilityService.instance
        viewModel.refreshScreenshotSize()
    }
    LaunchedEffect(Unit) { viewModel.refreshScreenshotSize() }
    val showAccessibilityBanner = accessibilityService == null

    var showPurgeDialog by remember { mutableStateOf(false) }
    val archivedCount = remember(items) { items.count { it.isArchived } }
    val activeCount = remember(items) { items.count { !it.isArchived } }
    val categoryCounts = remember(items) {
        items.asSequence()
            .filter { !it.isArchived }
            .mapNotNull { it.category?.trim()?.takeIf(String::isNotBlank) }
            .groupingBy { it }
            .eachCount()
    }
    val uncategorizedCount = remember(items) {
        items.count { !it.isArchived && it.category.isNullOrBlank() }
    }

    // Filtro live combinato: modalità archivio, raccolta/categoria selezionata e
    // query (title, summary, extractedText, appLabel, category, tag, attributi,
    // highlights, date formattate) + termini espansi semanticamente su invio.
    val filteredItems = items.filter { item ->
        val matchesArchive = if (archiveMode) item.isArchived else !item.isArchived
        val matchesCategory = when (selectedCategory) {
            null -> true
            UNCATEGORIZED_CATEGORY -> item.category.isNullOrBlank()
            else -> item.category?.trim() == selectedCategory
        }
        val matchesCollection = selectedCollectionId == null || item.id in collectionItemIds
        val matchesQuery = viewModel.matchesQuery(item, semanticTerms)
        matchesArchive && matchesCategory && matchesCollection && matchesQuery
    }

    val collectionNamesLower = remember(collections) {
        collections.map { it.collection.name.trim().lowercase(Locale.ITALIAN) }.toSet()
    }
    val legacyCategories = remember(categories, collectionNamesLower) {
        categories.filter { it.trim().lowercase(Locale.ITALIAN) !in collectionNamesLower }
    }

    // "In arrivo": eventi futuri + promemoria attivi derivati dagli item reali.
    val incomingEntries = remember(upcomingEvents, items) {
        val eventIds = upcomingEvents.mapTo(mutableSetOf()) { it.id }
        val events = upcomingEvents.map { IncomingEntry(it, IncomingKind.Event) }
        val reminders = items.asSequence()
            .filter { item ->
                !item.isArchived &&
                    !item.reminderDone &&
                    !item.reminderTitle.isNullOrBlank() &&
                    item.id !in eventIds
            }
            .sortedBy { it.reminderAt ?: it.reminderDueAt ?: Long.MAX_VALUE }
            .map { IncomingEntry(it, IncomingKind.Reminder) }
            .toList()
        events + reminders
    }

    // Suggerimenti rapidi derivati SOLO da categorie/raccolte realmente presenti.
    val suggestions = remember(categories, collections, items, uncategorizedCount) {
        val out = mutableListOf<PromptSuggestion>()
        collections.take(3).forEach { entry ->
            val name = entry.collection.name
            if (name.isNotBlank()) {
                out += PromptSuggestion(
                    label = "Riassumi $name",
                    prompt = "Riassumi la raccolta $name",
                    icon = Icons.Default.AutoAwesome
                )
            }
        }
        categories.take(3).forEach { category ->
            if (category.isNotBlank()) {
                out += PromptSuggestion(
                    label = "Cosa ho in $category?",
                    prompt = "Cosa ho nella categoria $category? Riassumi i punti principali.",
                    icon = Icons.Default.Search
                )
            }
        }
        if (out.isEmpty()) {
            items.firstOrNull { !it.isArchived }?.let { first ->
                val shortTitle = (first.title ?: first.summary ?: "ultimo elemento")
                    .trim()
                    .take(26)
                if (shortTitle.isNotBlank()) {
                    out += PromptSuggestion(
                        label = "Riassumi $shortTitle",
                        prompt = "Riassumi: $shortTitle",
                        icon = Icons.Default.AutoAwesome
                    )
                }
            }
        }
        if (uncategorizedCount > 0) {
            out += PromptSuggestion(
                label = "Organizza elementi",
                prompt = "organizza",
                icon = Icons.Default.AutoAwesome
            )
        }
        out.distinctBy { it.prompt }.take(6)
    }

    // --- Azioni swipe con Snackbar + Annulla ---------------------------------
    val onDeleteItem: (MindItem) -> Unit = { item ->
        viewModel.deleteItem(item)
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = "Elemento eliminato",
                actionLabel = "Annulla",
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.restoreItem(item)
            } else {
                // Solo dopo la finestra di undo eliminiamo i file su disco.
                viewModel.cleanupItemFiles(item)
                viewModel.refreshScreenshotSize()
            }
        }
    }

    val onArchiveToggle: (MindItem) -> Unit = { item ->
        val archiving = !item.isArchived
        viewModel.setArchived(item, archiving)
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = if (archiving) "Elemento archiviato" else "Elemento ripristinato",
                actionLabel = "Annulla",
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) {
                viewModel.setArchived(item, !archiving)
            }
        }
    }

    val onIncomingDone: (IncomingEntry) -> Unit = { entry ->
        val item = entry.item
        when (entry.kind) {
            IncomingKind.Event -> {
                viewModel.setArchived(item, true)
                scope.launch {
                    val result = snackbarHostState.showSnackbar(
                        message = "Evento archiviato",
                        actionLabel = "Annulla",
                        duration = SnackbarDuration.Long
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.setArchived(item, false)
                    }
                }
            }
            IncomingKind.Reminder -> {
                viewModel.setReminderDone(item, true)
                scope.launch {
                    val result = snackbarHostState.showSnackbar(
                        message = "Promemoria completato",
                        actionLabel = "Annulla",
                        duration = SnackbarDuration.Long
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.updateItem(
                            item.copy(updatedAt = System.currentTimeMillis())
                        )
                    }
                }
            }
        }
    }

    val openInCalendar: (MindItem) -> Unit = { event ->
        val start = event.eventStart
        if (start != null) {
            scope.launch {
                val launched = runCatching {
                    context.startActivity(
                        calendarUseCase.buildSafeInsertIntent(
                            title = event.title ?: "Evento",
                            startMillis = start,
                            endMillis = event.eventEnd ?: (start + 60L * 60L * 1000L),
                            location = event.location
                        )
                    )
                }.isSuccess
                if (!launched) {
                    snackbarHostState.showSnackbar("Nessuna app calendario disponibile.")
                }
            }
        }
    }

    val handleCommandResult: suspend (MindSpaceCommandResult) -> Unit = { result ->
        when (result) {
            is MindSpaceCommandResult.Executed -> {
                if (result.requestIndexing) {
                    WorkManagerUtil.enqueueImmediateIndexing(context)
                }
                val actionLabel = if (result.canUndo) "Annulla" else null
                val snackbarResult = snackbarHostState.showSnackbar(
                    message = result.message,
                    actionLabel = actionLabel,
                    duration = if (result.canUndo) SnackbarDuration.Long else SnackbarDuration.Short
                )
                if (snackbarResult == SnackbarResult.ActionPerformed) {
                    val undoResult = viewModel.undoLast()
                    val feedback = when (undoResult) {
                        is MindSpaceCommandResult.Executed -> undoResult.message
                        is MindSpaceCommandResult.Failed -> undoResult.message
                        is MindSpaceCommandResult.Search -> null
                    }
                    if (feedback != null) {
                        snackbarHostState.showSnackbar(feedback)
                    }
                }
            }
            is MindSpaceCommandResult.Failed -> {
                snackbarHostState.showSnackbar(result.message)
            }
            is MindSpaceCommandResult.Search -> Unit
        }
    }

    val runProcessorCommand: (String) -> Unit = { input ->
        scope.launch {
            val result = viewModel.runCommand(input)
            handleCommandResult(result)
        }
    }

    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(topAppBarState)
    val gridState = rememberLazyStaggeredGridState()

    // Alza la snackbar quando la barra AI è espansa (risposta, suggerimenti o
    // composer) così non copre i pulsanti dello sheet "Nuova nota".
    val snackbarLift by animateDpAsState(
        targetValue = when {
            showNoteComposer -> 580.dp
            composedAnswer != null -> 470.dp
            promptMode == PromptMode.Ask -> 236.dp
            else -> 148.dp
        },
        animationSpec = ExpressiveMotion.EffectsSmooth(),
        label = "snackbar_lift"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        ExpressiveBackground(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    // Barra a riga singola: il titolo "Mind Space" sta in alto,
                    // allineato con le azioni, senza il grande vuoto del
                    // LargeTopAppBar espanso.
                    TopAppBar(
                        title = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Mind Space",
                                    style = MaterialTheme.typography.headlineLarge.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = (-0.8).sp
                                    ),
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = cs.primaryContainer,
                                    contentColor = cs.onPrimaryContainer
                                ) {
                                    Text(
                                        text = activeCount.toString(),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        },
                        actions = {
                            if (isIndexing) {
                                WavyProgressIndicator(
                                    modifier = Modifier
                                        .width(32.dp)
                                        .padding(end = 4.dp),
                                    colore = cs.primary,
                                    altezza = 12.dp,
                                    numOnde = 2,
                                    spessore = 2.5.dp
                                )
                            }
                            ScreenshotActionButton(
                                bytes = screenshotBytes,
                                onClick = {
                                    context.startActivity(
                                        Intent(context, ScreenshotManagerActivity::class.java)
                                    )
                                }
                            )
                            IconButton(
                                onClick = {
                                    context.startActivity(
                                        Intent(context, SettingsActivity::class.java)
                                    )
                                },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Settings,
                                    contentDescription = "Impostazioni",
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        },
                        scrollBehavior = scrollBehavior,
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = cs.surfaceContainerLowest,
                            scrolledContainerColor = cs.surfaceContainerLow,
                            navigationIconContentColor = cs.onSurface,
                            titleContentColor = cs.onSurface,
                            actionIconContentColor = cs.onSurfaceVariant
                        )
                    )
                }
            ) { innerPadding ->
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(2),
                    state = gridState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = innerPadding.calculateTopPadding()),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 8.dp,
                        bottom = 214.dp
                    ),
                    verticalItemSpacing = 12.dp,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (showAccessibilityBanner) {
                        item(key = "a11y_banner", span = StaggeredGridItemSpan.FullLine) {
                            AccessibilityBanner(
                                onEnable = {
                                    context.startActivity(
                                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                },
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                    }

                    if (!archiveMode && incomingEntries.isNotEmpty()) {
                        item(key = "incoming_strip", span = StaggeredGridItemSpan.FullLine) {
                            IncomingStrip(
                                entries = incomingEntries,
                                onDone = onIncomingDone,
                                onOpen = { viewModel.selectItem(it) },
                                onOpenCalendar = openInCalendar,
                                modifier = Modifier
                                    .animateItem(
                                        placementSpec = ExpressiveMotion.SpatialBouncy(),
                                        fadeInSpec = ExpressiveMotion.SpatialBouncy(),
                                        fadeOutSpec = ExpressiveMotion.EffectsSmooth()
                                    )
                                    .padding(bottom = 2.dp)
                            )
                        }
                    }

                    item(key = "filter_chips", span = StaggeredGridItemSpan.FullLine) {
                        MindSpaceFilterChips(
                            activeCount = activeCount,
                            collections = collections,
                            legacyCategories = legacyCategories,
                            categoryCounts = categoryCounts,
                            uncategorizedCount = uncategorizedCount,
                            archivedCount = archivedCount,
                            selectedCollectionId = selectedCollectionId,
                            selectedCategory = selectedCategory,
                            archiveMode = archiveMode,
                            onShowAll = { viewModel.showAll() },
                            onCollectionClick = { collection ->
                                viewModel.filterByCollection(collection.id)
                            },
                            onCategoryClick = { category ->
                                viewModel.filterByCategory(category)
                            },
                            onArchiveClick = { viewModel.toggleArchiveMode() },
                            onNewCollection = { name ->
                                scope.launch {
                                    val created = viewModel.createCollection(name)
                                    snackbarHostState.showSnackbar(
                                        if (created) {
                                            "Raccolta \"$name\" creata."
                                        } else {
                                            "Esiste già una raccolta con questo nome."
                                        }
                                    )
                                }
                            },
                            onOrganize = { runProcessorCommand("organizza") },
                            onRenameCollection = { collection, newName ->
                                viewModel.renameCollection(collection, newName)
                                scope.launch {
                                    snackbarHostState.showSnackbar("Raccolta rinominata.")
                                }
                            },
                            onTogglePinCollection = { collection ->
                                viewModel.togglePinCollection(collection)
                                scope.launch {
                                    snackbarHostState.showSnackbar(
                                        if (collection.isPinned) {
                                            "Raccolta non più fissata."
                                        } else {
                                            "Raccolta fissata in testa."
                                        }
                                    )
                                }
                            },
                            onEnrichCollection = { collection ->
                                runProcessorCommand("arricchisci genere e anno a ${collection.name}")
                            },
                            onDeleteCollection = { collection ->
                                viewModel.deleteCollection(collection)
                                scope.launch {
                                    snackbarHostState.showSnackbar("Raccolta eliminata.")
                                }
                            },
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }

                    if (archiveMode && archivedCount > 0) {
                        item(key = "purge_archive", span = StaggeredGridItemSpan.FullLine) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                ExpressiveActionPill(
                                    label = "Pulisci archivio",
                                    icon = Icons.Default.DeleteSweep,
                                    onClick = { showPurgeDialog = true },
                                    containerColor = cs.errorContainer,
                                    contentColor = cs.onErrorContainer,
                                    compact = true
                                )
                            }
                        }
                    }

                    val progressText = commandProgress
                    if (progressText != null) {
                        item(key = "command_progress", span = StaggeredGridItemSpan.FullLine) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = cs.secondaryContainer,
                                contentColor = cs.onSecondaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    WavyProgressIndicator(
                                        modifier = Modifier.width(40.dp),
                                        colore = cs.onSecondaryContainer,
                                        altezza = 10.dp,
                                        numOnde = 2,
                                        spessore = 2.dp
                                    )
                                    Text(
                                        text = progressText,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    } else if (semanticTerms.isNotEmpty() && query.isNotBlank()) {
                        item(key = "semantic_terms", span = StaggeredGridItemSpan.FullLine) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = cs.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Ricerca estesa: ${semanticTerms.take(4).joinToString(", ")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    when {
                        isLoading -> {
                            item(key = "loading_state", span = StaggeredGridItemSpan.FullLine) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 56.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    WavyProgressIndicator(
                                        modifier = Modifier.width(150.dp),
                                        colore = cs.primary,
                                        altezza = 20.dp,
                                        numOnde = 3,
                                        spessore = 3.dp
                                    )
                                    Text(
                                        text = "Caricamento…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = cs.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        filteredItems.isEmpty() -> {
                            val (emptyTitle, emptySubtitle) = when {
                                query.isNotBlank() -> "Nessun risultato" to
                                    "Prova a modificare la ricerca o i filtri."
                                archiveMode -> "Archivio vuoto" to
                                    "Gli elementi archiviati compariranno qui."
                                selectedCollectionId != null -> "Raccolta vuota" to
                                    "Aggiungi elementi con un comando nella barra in basso."
                                else -> "Il Mind Space è vuoto" to
                                    "Acquisisci il primo screenshot con il doppio tap sul retro."
                            }
                            val emptyIcon = when {
                                query.isNotBlank() -> Icons.Default.Search
                                archiveMode -> Icons.Default.Archive
                                else -> Icons.Default.Inbox
                            }
                            item(key = "empty_state", span = StaggeredGridItemSpan.FullLine) {
                                ExpressiveEmptyState(
                                    title = emptyTitle,
                                    subtitle = emptySubtitle,
                                    icon = emptyIcon
                                )
                            }
                        }

                        else -> {
                            gridItems(filteredItems, key = { it.id }) { item ->
                                SwipeableItemCard(
                                    item = item,
                                    isSelected = selectedItem?.id == item.id,
                                    onClick = { viewModel.selectItem(item) },
                                    onLongClick = { viewModel.selectItem(item) },
                                    onDelete = { onDeleteItem(item) },
                                    onArchiveToggle = { onArchiveToggle(item) },
                                    processing = analyzingItemId == item.id || !item.isProcessed,
                                    modifier = Modifier.animateItem(
                                        placementSpec = ExpressiveMotion.SpatialGentle(),
                                        fadeInSpec = ExpressiveMotion.SpatialGentle(),
                                        fadeOutSpec = ExpressiveMotion.EffectsSmooth()
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        // --- Velo progressivo dietro la barra AI (segue anche la tastiera) ---
        // --- Scrim progressivo dietro la barra AI (arriva fino al bordo inferiore) -
        ProgressiveBlur(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.ime),
            color = cs.surfaceContainerLowest,
            height = 190.dp
        )

        // --- Barra AI flottante + sheet nuova nota ---------------------------
        PromptBar(
            modifier = Modifier.align(Alignment.BottomCenter),
            mode = promptMode,
            onModeChange = { promptMode = it },
            searchQuery = query,
            onSearchQueryChange = { viewModel.updateQuery(it) },
            askText = askInput,
            onAskTextChange = { viewModel.updateAskInput(it) },
            onSubmit = {
                val currentMode = promptMode
                scope.launch {
                    if (currentMode == PromptMode.Search) {
                        val result = viewModel.submitPrompt()
                        if (result !is MindSpaceCommandResult.Search) {
                            handleCommandResult(result)
                        }
                    } else {
                        val result = viewModel.submitAsk()
                        if (result is MindSpaceCommandResult.Search && result.query.isNotBlank()) {
                            promptMode = PromptMode.Search
                        } else {
                            handleCommandResult(result)
                        }
                    }
                }
            },
            onNewNoteClick = { showNoteComposer = !showNoteComposer },
            isProcessing = commandProgress != null,
            progressText = commandProgress,
            composedAnswer = composedAnswer,
            onDismissAnswer = { viewModel.dismissComposedAnswer() },
            onSaveAnswer = {
                val answer = composedAnswer ?: return@PromptBar
                scope.launch {
                    when (val result = viewModel.saveComposedAnswer(answer)) {
                        is MindSpaceCommandResult.Executed -> {
                            WorkManagerUtil.enqueueImmediateIndexing(context)
                            snackbarHostState.showSnackbar(result.message)
                        }
                        is MindSpaceCommandResult.Failed -> {
                            snackbarHostState.showSnackbar(result.message)
                        }
                        is MindSpaceCommandResult.Search -> Unit
                    }
                }
            },
            suggestions = suggestions,
            onSuggestionClick = { suggestion ->
                promptMode = PromptMode.Ask
                viewModel.updateAskInput(suggestion.prompt)
                scope.launch {
                    val result = viewModel.submitAsk()
                    if (result is MindSpaceCommandResult.Search && result.query.isNotBlank()) {
                        promptMode = PromptMode.Search
                    } else {
                        handleCommandResult(result)
                    }
                }
            },
            showNoteComposer = showNoteComposer,
            noteComposer = {
                NewNoteComposer(
                    title = noteTitle,
                    onTitleChange = { noteTitle = it },
                    text = noteText,
                    onTextChange = { noteText = it },
                    category = noteCategory,
                    onCategoryChange = { noteCategory = it },
                    categories = categories,
                    onDismiss = { showNoteComposer = false },
                    onSave = {
                        if (noteTitle.isNotBlank()) {
                            viewModel.createNote(noteTitle, noteText, noteCategory)
                            WorkManagerUtil.enqueueImmediateIndexing(context)
                            noteTitle = ""
                            noteText = ""
                            noteCategory = ""
                            showNoteComposer = false
                            scope.launch {
                                snackbarHostState.showSnackbar("Nota salvata nel Mind Space.")
                            }
                        }
                    }
                )
            }
        )

        // --- Snackbar sopra barra e tastiera ---------------------------------
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = 12.dp)
                .padding(bottom = snackbarLift)
        )

        // --- Dettaglio in bottom sheet espressivo ----------------------------
        val detailItem = selectedItem
        if (detailItem != null && showDetail) {
            MindItemDetailDialog(
                item = detailItem,
                isAnalyzing = analyzingItemId == detailItem.id,
                onClose = { viewModel.closeDetail() },
                onDelete = { onDeleteItem(detailItem) },
                onUpdate = { updated -> viewModel.updateItem(updated) },
                onSetArchived = { target, archived -> viewModel.setArchived(target, archived) },
                onReanalyze = { viewModel.reanalyzeItem(detailItem) },
                collections = collections,
                assignedCollectionIds = selectedItemCollectionIds,
                onToggleCollection = { collection, add ->
                    viewModel.toggleItemInCollection(collection.id, detailItem.id, add)
                }
            )
        }
    }

    if (showPurgeDialog) {
        AlertDialog(
            onDismissRequest = { showPurgeDialog = false },
            shape = RoundedCornerShape(28.dp),
            title = { Text(text = "Pulisci archivio") },
            text = {
                Text(
                    text = "Eliminare definitivamente $archivedCount " +
                        (if (archivedCount == 1) "elemento archiviato" else "elementi archiviati") +
                        " e le relative anteprime? L'operazione non può essere annullata."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.purgeArchive()
                        showPurgeDialog = false
                        viewModel.refreshScreenshotSize()
                        scope.launch {
                            snackbarHostState.showSnackbar("Archivio pulito.")
                        }
                    }
                ) {
                    Text(
                        text = "Elimina tutto",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showPurgeDialog = false }) {
                    Text(text = "Annulla")
                }
            }
        )
    }
}

@Composable
private fun ScreenshotActionButton(
    bytes: Long,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .pressScale(interaction),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.PhotoLibrary,
            contentDescription = "Gestione screenshot",
            tint = cs.onSurfaceVariant,
            modifier = Modifier.size(23.dp)
        )
        if (bytes > 0L) {
            Surface(
                shape = CircleShape,
                color = cs.tertiaryContainer,
                contentColor = cs.onTertiaryContainer,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 1.dp, bottom = 2.dp)
            ) {
                Text(
                    text = formatScreenshotSize(bytes),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
private fun AccessibilityBanner(
    onEnable: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = cs.errorContainer,
        contentColor = cs.onErrorContainer
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.accessibility_banner_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = cs.onErrorContainer
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = stringResource(R.string.accessibility_banner_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onErrorContainer.copy(alpha = 0.86f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            ExpressiveActionPill(
                label = stringResource(R.string.accessibility_enable_button),
                onClick = onEnable,
                containerColor = cs.primary,
                contentColor = cs.onPrimary,
                compact = true
            )
        }
    }
}

/**
 * Strip orizzontale "In arrivo": contenitore con angoli 32.dp e card colorate
 * compatte per eventi futuri e promemoria attivi. La spunta "Fatto" avvia
 * un'uscita elastica prima di aggiornare il DB.
 */
@Composable
private fun IncomingStrip(
    entries: List<IncomingEntry>,
    onDone: (IncomingEntry) -> Unit,
    onOpen: (MindItem) -> Unit,
    onOpenCalendar: (MindItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = AitapShapes.incoming,
        color = cs.surfaceContainerLow,
        contentColor = cs.onSurface,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = cs.primaryContainer,
                    contentColor = cs.onPrimaryContainer,
                    modifier = Modifier.size(26.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Event,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Text(
                    text = "In arrivo",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = cs.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = CircleShape,
                    color = cs.secondaryContainer,
                    contentColor = cs.onSecondaryContainer
                ) {
                    Text(
                        text = entries.size.toString(),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(entries, key = { "${it.kind.name}_${it.item.id}" }) { entry ->
                    IncomingCardSlot(
                        entry = entry,
                        onDone = { onDone(entry) },
                        onOpen = { onOpen(entry.item) },
                        onOpenCalendar = { onOpenCalendar(entry.item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun IncomingCardSlot(
    entry: IncomingEntry,
    onDone: () -> Unit,
    onOpen: () -> Unit,
    onOpenCalendar: () -> Unit
) {
    var dismissing by remember(entry.item.id) { mutableStateOf(false) }
    LaunchedEffect(dismissing) {
        if (dismissing) {
            delay(190)
            onDone()
        }
    }
    AnimatedVisibility(
        visible = !dismissing,
        enter = fadeIn(tween(220)) +
            scaleIn(initialScale = 0.88f, animationSpec = ExpressiveMotion.SpatialBouncy()),
        exit = fadeOut(tween(160)) +
            scaleOut(targetScale = 0.84f, animationSpec = ExpressiveMotion.SpatialBouncy())
    ) {
        IncomingCard(
            entry = entry,
            onDoneClick = { if (!dismissing) dismissing = true },
            onOpen = onOpen,
            onOpenCalendar = onOpenCalendar
        )
    }
}

@Composable
private fun IncomingCard(
    entry: IncomingEntry,
    onDoneClick: () -> Unit,
    onOpen: () -> Unit,
    onOpenCalendar: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val item = entry.item
    val isEvent = entry.kind == IncomingKind.Event
    val container = if (isEvent) cs.secondaryContainer else cs.tertiaryContainer
    val content = if (isEvent) cs.onSecondaryContainer else cs.onTertiaryContainer
    val interaction = remember { MutableInteractionSource() }
    val doneInteraction = remember { MutableInteractionSource() }
    val calendarInteraction = remember { MutableInteractionSource() }

    val dateMillis = if (isEvent) item.eventStart else (item.reminderAt ?: item.reminderDueAt)
    val primaryTitle = if (isEvent) {
        item.title?.takeIf { it.isNotBlank() } ?: "Evento"
    } else {
        item.reminderTitle?.takeIf { it.isNotBlank() }
            ?: item.title?.takeIf { it.isNotBlank() }
            ?: "Promemoria"
    }
    val location = item.location?.trim()?.takeIf { it.isNotBlank() }
    val secondaryLine: String? = if (isEvent) {
        val start = item.eventStart
        if (start != null) formatEventDateTime(start, item.eventEnd) else item.summary?.take(70)
    } else {
        val prefix = item.title?.takeIf { it.isNotBlank() && it != primaryTitle }
        val whenText = dateMillis?.let { formatReminderTime(it) }
        listOfNotNull(prefix, whenText).joinToString(" · ").takeIf { it.isNotBlank() }
            ?: item.summary?.take(70)
    }

    Surface(
        modifier = Modifier
            .width(238.dp)
            .clip(RoundedCornerShape(26.dp))
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpen()
                }
            )
            .pressScale(interaction),
        shape = RoundedCornerShape(26.dp),
        color = container,
        contentColor = content,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CalendarBadge(
                    dateMillis = dateMillis,
                    isEvent = isEvent,
                    contentColor = content
                )
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isEvent) Icons.Default.Event else Icons.Default.NotificationsActive,
                            contentDescription = null,
                            tint = content.copy(alpha = 0.8f),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = if (isEvent) "EVENTO" else "PROMEMORIA",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.5.sp
                            ),
                            color = content.copy(alpha = 0.78f),
                            maxLines = 1
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = primaryTitle,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            lineHeight = 18.sp
                        ),
                        color = content,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isEvent && location != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Place,
                        contentDescription = null,
                        tint = content.copy(alpha = 0.82f),
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = location,
                        style = MaterialTheme.typography.labelSmall,
                        color = content.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (secondaryLine != null) {
                Text(
                    text = secondaryLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = content.copy(alpha = 0.84f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isEvent) {
                    Surface(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = calendarInteraction,
                                indication = LocalIndication.current,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenCalendar()
                                }
                            )
                            .pressScale(calendarInteraction),
                        shape = CircleShape,
                        color = content.copy(alpha = 0.12f),
                        contentColor = content
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.CalendarMonth,
                                contentDescription = "Aggiungi al calendario",
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Surface(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = doneInteraction,
                            indication = LocalIndication.current,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                onDoneClick()
                            }
                        )
                        .pressScale(doneInteraction),
                    shape = CircleShape,
                    color = content.copy(alpha = 0.16f),
                    contentColor = content
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Fatto",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarBadge(
    dateMillis: Long?,
    isEvent: Boolean,
    contentColor: Color
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cs.surfaceContainerLowest.copy(alpha = 0.72f),
        contentColor = contentColor
    ) {
        if (dateMillis != null) {
            val locale = Locale.ITALIAN
            val day = SimpleDateFormat("d", locale).format(Date(dateMillis))
            val month = SimpleDateFormat("MMM", locale)
                .format(Date(dateMillis))
                .replace(".", "")
                .uppercase(locale)
            Column(
                modifier = Modifier
                    .width(48.dp)
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = day,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 23.sp
                    ),
                    color = contentColor
                )
                Text(
                    text = month,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    ),
                    color = contentColor.copy(alpha = 0.75f)
                )
            }
        } else {
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isEvent) Icons.Default.Event else Icons.Default.NotificationsActive,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

private fun formatReminderTime(millis: Long): String {
    val locale = Locale.ITALIAN
    val sameYear = SimpleDateFormat("yyyy", locale).format(Date(millis)) ==
        SimpleDateFormat("yyyy", locale).format(Date(System.currentTimeMillis()))
    val pattern = if (sameYear) "EEE d MMM, HH:mm" else "d MMM yyyy, HH:mm"
    return SimpleDateFormat(pattern, locale)
        .format(Date(millis))
        .replaceFirstChar { it.titlecase(locale) }
}

/**
 * Empty state espressivo: forme organiche animate disegnate in Canvas,
 * icona centrale e testi gerarchici.
 */
@Composable
private fun ExpressiveEmptyState(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "empty_shapes")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "empty_phase"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(220.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width.toDouble()
                val h = size.height.toDouble()
                val t = phase.toDouble() * 2.0 * PI

                fun drawBlob(
                    cx: Double,
                    cy: Double,
                    rx: Double,
                    ry: Double,
                    seed: Double,
                    rotation: Double,
                    color: Color
                ) {
                    val path = Path()
                    val steps = 40
                    val cosR = cos(rotation)
                    val sinR = sin(rotation)
                    for (i in 0..steps) {
                        val a = (i.toDouble() / steps.toDouble()) * 2.0 * PI
                        val wobble = 1.0 + 0.11 * sin(3.0 * a + seed) + 0.06 * sin(5.0 * a - seed * 0.7)
                        val px = cos(a) * rx * wobble
                        val py = sin(a) * ry * wobble
                        val x = cx + px * cosR - py * sinR
                        val y = cy + px * sinR + py * cosR
                        if (i == 0) {
                            path.moveTo(x.toFloat(), y.toFloat())
                        } else {
                            path.lineTo(x.toFloat(), y.toFloat())
                        }
                    }
                    path.close()
                    drawPath(path = path, color = color)
                }

                val r1 = min(w, h) * 0.36
                drawBlob(
                    cx = w * 0.5, cy = h * 0.48,
                    rx = r1 * 1.12, ry = r1 * 0.95,
                    seed = t, rotation = t * 0.15,
                    color = cs.primaryContainer.copy(alpha = 0.78f)
                )
                drawBlob(
                    cx = w * 0.34, cy = h * 0.62,
                    rx = r1 * 0.62, ry = r1 * 0.74,
                    seed = t * 1.3 + 1.3, rotation = -t * 0.2,
                    color = cs.secondaryContainer.copy(alpha = 0.72f)
                )
                drawBlob(
                    cx = w * 0.68, cy = h * 0.36,
                    rx = r1 * 0.5, ry = r1 * 0.58,
                    seed = t * 0.8 + 2.4, rotation = t * 0.25,
                    color = cs.tertiaryContainer.copy(alpha = 0.66f)
                )
            }
            Surface(
                shape = CircleShape,
                color = cs.surfaceContainerLowest.copy(alpha = 0.92f),
                contentColor = cs.primary,
                shadowElevation = 6.dp,
                modifier = Modifier.size(86.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
            color = cs.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 28.dp)
        )
    }
}

/**
 * ViewModel del Mind Space.
 */
class MindSpaceViewModel(
    private val mindItemRepository: MindItemRepository,
    private val commandProcessor: MindSpaceCommandProcessor = AppContainer.mindSpaceCommandProcessor,
    private val searchUseCase: SearchMindItemsUseCase = AppContainer.searchMindItemsUseCase
) : ViewModel() {

    private val _items = MutableStateFlow<List<MindItem>>(emptyList())
    val items: StateFlow<List<MindItem>> = _items.asStateFlow()

    private val _collections = MutableStateFlow<List<CollectionWithCount>>(emptyList())
    val collections: StateFlow<List<CollectionWithCount>> = _collections.asStateFlow()

    private val _selectedCollectionId = MutableStateFlow<String?>(null)
    val selectedCollectionId: StateFlow<String?> = _selectedCollectionId.asStateFlow()

    private val _collectionItemIds = MutableStateFlow<Set<String>>(emptySet())
    val collectionItemIds: StateFlow<Set<String>> = _collectionItemIds.asStateFlow()

    private val _commandProgress = MutableStateFlow<String?>(null)
    val commandProgress: StateFlow<String?> = _commandProgress.asStateFlow()

    private val _semanticTerms = MutableStateFlow<List<String>>(emptyList())
    val semanticTerms: StateFlow<List<String>> = _semanticTerms.asStateFlow()

    private val _composedAnswer = MutableStateFlow<ComposedAnswer?>(null)
    val composedAnswer: StateFlow<ComposedAnswer?> = _composedAnswer.asStateFlow()

    private val _isIndexing = MutableStateFlow(false)
    val isIndexing: StateFlow<Boolean> = _isIndexing.asStateFlow()

    private val _screenshotBytes = MutableStateFlow(0L)
    val screenshotBytes: StateFlow<Long> = _screenshotBytes.asStateFlow()

    private val _selectedItemCollectionIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedItemCollectionIds: StateFlow<Set<String>> = _selectedItemCollectionIds.asStateFlow()

    private var collectionItemsJob: Job? = null
    private var selectedItemCollectionsJob: Job? = null

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _selectedItem = MutableStateFlow<MindItem?>(null)
    val selectedItem: StateFlow<MindItem?> = _selectedItem.asStateFlow()

    private val _showDetail = MutableStateFlow(false)
    val showDetail: StateFlow<Boolean> = _showDetail.asStateFlow()

    private val _selectedCategory = MutableStateFlow<String?>(null)
    val selectedCategory: StateFlow<String?> = _selectedCategory.asStateFlow()

    private val _archiveMode = MutableStateFlow(false)
    val archiveMode: StateFlow<Boolean> = _archiveMode.asStateFlow()

    private val _pillolaState = MutableStateFlow<PillolaState>(PillolaState.Idle)
    val pillolaState: StateFlow<PillolaState> = _pillolaState.asStateFlow()

    private val _analyzingItemId = MutableStateFlow<String?>(null)
    val analyzingItemId: StateFlow<String?> = _analyzingItemId.asStateFlow()

    private val reanalyzer = ReanalyzeMindItemUseCase(AppContainer.aiEngine)
    private val attemptedReanalysis = mutableSetOf<String>()
    private val syncedReminderSignatures = mutableMapOf<String, String>()

    private val _categories = MutableStateFlow<List<String>>(emptyList())
    val categories: StateFlow<List<String>> = _categories.asStateFlow()

    private val _upcomingEvents = MutableStateFlow<List<MindItem>>(emptyList())
    val upcomingEvents: StateFlow<List<MindItem>> = _upcomingEvents.asStateFlow()

    /** Query del filtro live (modalità "Cerca"). */
    var query by mutableStateOf("")
        private set

    /** Input esplicito della modalità "Chiedi AI": non filtra la griglia mentre si digita. */
    var askInput by mutableStateOf("")
        private set

    init {
        viewModelScope.launch {
            mindItemRepository.getAll().collect { list ->
                _items.value = list
                // Mantiene sincronizzato il dettaglio aperto con le modifiche al DB.
                _selectedItem.value?.let { selected ->
                    val refreshed = list.firstOrNull { it.id == selected.id }
                    if (refreshed != null) {
                        _selectedItem.value = refreshed
                    } else if (_showDetail.value) {
                        closeDetail()
                    }
                }
                _categories.value = list
                    .filter { !it.isArchived }
                    .mapNotNull { it.category?.trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .sorted()
                syncRemindersFromList(list)
            }
        }
        viewModelScope.launch {
            mindItemRepository.getUpcomingEvents(System.currentTimeMillis()).collect { list ->
                _upcomingEvents.value = list
            }
        }
        viewModelScope.launch {
            mindItemRepository.getCollectionsWithCount().collect { list ->
                _collections.value = list
                val selectedId = _selectedCollectionId.value
                if (selectedId != null && list.none { it.collection.id == selectedId }) {
                    clearCollectionSelection()
                }
                if (_showDetail.value) {
                    _selectedItem.value?.id?.let { loadAssignedCollections(it) }
                }
            }
        }
        // Stato di indicizzazione AI osservato direttamente da WorkManager.
        viewModelScope.launch {
            runCatching {
                val workManager = WorkManager.getInstance(AppContainer.appContext)
                combine(
                    workManager.getWorkInfosForUniqueWorkFlow(SemanticIndexWorker.IMMEDIATE_WORK_NAME),
                    workManager.getWorkInfosForUniqueWorkFlow(SemanticIndexWorker.WORKER_NAME)
                ) { immediate, periodic ->
                    val immediateActive = immediate.any { info ->
                        info.state == WorkInfo.State.RUNNING ||
                            info.state == WorkInfo.State.ENQUEUED ||
                            info.state == WorkInfo.State.BLOCKED
                    }
                    val periodicRunning = periodic.any { it.state == WorkInfo.State.RUNNING }
                    immediateActive || periodicRunning
                }.collect { active ->
                    _isIndexing.value = active
                }
            }
        }
        refreshScreenshotSize()
    }

    /**
     * Riallinea WorkManager per ogni promemoria nuovo o modificato (ad esempio
     * un item appena accettato dalla notifica di analisi, o un promemoria la
     * cui ora è già trascorsa senza essere mai stato notificato).
     */
    private fun syncRemindersFromList(list: List<MindItem>) {
        val presentIds = list.mapTo(mutableSetOf()) { it.id }
        syncedReminderSignatures.keys.retainAll(presentIds)
        for (item in list) {
            val title = item.reminderTitle?.takeIf { it.isNotBlank() }
            val at = item.reminderAt
            if (title == null || at == null) {
                if (syncedReminderSignatures.remove(item.id) != null) {
                    ReminderScheduler.sync(AppContainer.appContext, item)
                }
                continue
            }
            val signature = "$title|$at|${item.reminderDone}|${item.isArchived}|${item.reminderNotifiedAt}"
            if (syncedReminderSignatures[item.id] != signature) {
                syncedReminderSignatures[item.id] = signature
                runCatching { ReminderScheduler.sync(AppContainer.appContext, item) }
            }
        }
    }

    /** Calcola lo spazio occupato dalla cartella degli screenshot conservati. */
    fun refreshScreenshotSize() {
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(AppContainer.appContext.filesDir, "screenshots")
            val total = runCatching {
                dir.listFiles()?.asSequence()
                    ?.filter { it.isFile }
                    ?.sumOf { it.length() }
                    ?: 0L
            }.getOrDefault(0L)
            _screenshotBytes.value = total
        }
    }

    fun updateQuery(newQuery: String) {
        if (newQuery != query) {
            _semanticTerms.value = emptyList()
        }
        query = newQuery
    }

    fun search(newQuery: String) {
        if (newQuery != query) {
            _semanticTerms.value = emptyList()
        }
        query = newQuery
    }

    fun updateAskInput(newInput: String) {
        askInput = newInput
    }

    /** Corrispondenza in memoria: query locale istantanea + termini espansi via AI. */
    fun matchesQuery(item: MindItem, expandedTerms: List<String>): Boolean =
        searchUseCase.matches(item, query, expandedTerms)

    private suspend fun executeProcessor(input: String): MindSpaceCommandResult {
        _commandProgress.value = "Elaborazione della richiesta…"
        return try {
            commandProcessor.process(input) { status ->
                _commandProgress.value = status
            }
        } finally {
            _commandProgress.value = null
        }
    }

    private fun launchSemanticExpansion(requestedQuery: String) {
        if (requestedQuery.isBlank()) return
        viewModelScope.launch {
            if (_commandProgress.value == null) {
                _commandProgress.value = "Ricerca semantica…"
            }
            val terms = runCatching { searchUseCase.expandQuery(requestedQuery) }
                .getOrDefault(emptyList())
            if (query.trim() == requestedQuery) {
                _semanticTerms.value = terms
            }
            if (_commandProgress.value == "Ricerca semantica…") {
                _commandProgress.value = null
            }
        }
    }

    /**
     * Elabora il contenuto della modalità "Cerca" (Invio o pulsante azione):
     * - query normale → filtro live immediato + espansione semantica su invio;
     * - comando → esecuzione reale sul DB con progresso e messaggio di conferma.
     */
    suspend fun submitPrompt(): MindSpaceCommandResult {
        val input = query.trim()
        if (input.isEmpty()) return MindSpaceCommandResult.Search("")

        val result = executeProcessor(input)
        when (result) {
            is MindSpaceCommandResult.Search -> {
                query = result.query
                askInput = ""
                _semanticTerms.value = emptyList()
                launchSemanticExpansion(result.query)
            }
            is MindSpaceCommandResult.Executed -> {
                query = ""
                askInput = ""
                _semanticTerms.value = emptyList()
                if (result.composedAnswer != null) {
                    _composedAnswer.value = result.composedAnswer
                }
            }
            is MindSpaceCommandResult.Failed -> Unit // lascia il testo per poterlo correggere
        }
        return result
    }

    /**
     * Elabora l'input esplicito della modalità "Chiedi AI" senza toccare il
     * filtro live durante la digitazione. Se l'AI interpreta il testo come
     * semplice ricerca, aggiorna la query e la griglia; se produce una risposta
     * composta, la espone in [composedAnswer].
     */
    suspend fun submitAsk(): MindSpaceCommandResult {
        val input = askInput.trim()
        if (input.isEmpty()) return MindSpaceCommandResult.Search("")

        val result = executeProcessor(input)
        when (result) {
            is MindSpaceCommandResult.Search -> {
                query = result.query
                askInput = ""
                _semanticTerms.value = emptyList()
                launchSemanticExpansion(result.query)
            }
            is MindSpaceCommandResult.Executed -> {
                askInput = ""
                if (result.composedAnswer != null) {
                    _composedAnswer.value = result.composedAnswer
                }
            }
            is MindSpaceCommandResult.Failed -> Unit
        }
        return result
    }

    /** Esegue un comando del processore senza alterare la query di ricerca. */
    suspend fun runCommand(input: String): MindSpaceCommandResult {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return MindSpaceCommandResult.Search("")
        val result = executeProcessor(trimmed)
        if (result is MindSpaceCommandResult.Executed && result.composedAnswer != null) {
            _composedAnswer.value = result.composedAnswer
        }
        return result
    }

    /** Annulla l'ultima operazione del mini-orchestratore (stack condiviso). */
    suspend fun undoLast(): MindSpaceCommandResult = commandProcessor.undoLast()

    /** Salva la risposta composta come nuova nota/elenco nel Mind Space. */
    suspend fun saveComposedAnswer(answer: ComposedAnswer): MindSpaceCommandResult {
        val result = commandProcessor.saveComposedAnswer(answer)
        if (result is MindSpaceCommandResult.Executed) {
            _composedAnswer.value = null
        }
        return result
    }

    fun dismissComposedAnswer() {
        _composedAnswer.value = null
    }

    fun showAll() {
        clearCollectionSelection()
        _selectedCategory.value = null
        _archiveMode.value = false
    }

    fun filterByCategory(category: String) {
        clearCollectionSelection()
        _archiveMode.value = false
        _selectedCategory.value = if (_selectedCategory.value == category) null else category
    }

    fun filterByCollection(collectionId: String) {
        if (_selectedCollectionId.value == collectionId) {
            clearCollectionSelection()
            return
        }
        _archiveMode.value = false
        _selectedCategory.value = null
        _selectedCollectionId.value = collectionId
        _collectionItemIds.value = emptySet()
        collectionItemsJob?.cancel()
        collectionItemsJob = viewModelScope.launch {
            mindItemRepository.observeCollectionItemIds(collectionId).collect { ids ->
                if (_selectedCollectionId.value == collectionId) {
                    _collectionItemIds.value = ids.toSet()
                }
            }
        }
    }

    private fun clearCollectionSelection() {
        collectionItemsJob?.cancel()
        collectionItemsJob = null
        _selectedCollectionId.value = null
        _collectionItemIds.value = emptySet()
    }

    fun toggleArchiveMode() {
        clearCollectionSelection()
        _selectedCategory.value = null
        _archiveMode.value = !_archiveMode.value
    }

    fun clearFilters() {
        query = ""
        askInput = ""
        _semanticTerms.value = emptyList()
        clearCollectionSelection()
        _selectedCategory.value = null
        _archiveMode.value = false
    }

    // -----------------------------------------------------------------------
    // Azioni raccolte dinamiche (pressione lunga / "+ Nuova" / "Organizza")
    // -----------------------------------------------------------------------

    fun renameCollection(collection: Collection, newName: String) {
        val cleaned = newName.trim()
        if (cleaned.isEmpty()) return
        viewModelScope.launch {
            runCatching { mindItemRepository.saveCollection(collection.copy(name = cleaned)) }
        }
    }

    fun togglePinCollection(collection: Collection) {
        viewModelScope.launch {
            runCatching {
                mindItemRepository.saveCollection(collection.copy(isPinned = !collection.isPinned))
            }
        }
    }

    fun deleteCollection(collection: Collection) {
        if (_selectedCollectionId.value == collection.id) {
            clearCollectionSelection()
        }
        viewModelScope.launch {
            runCatching { mindItemRepository.deleteCollection(collection.id) }
        }
    }

    suspend fun createCollection(name: String): Boolean {
        val cleaned = name.trim()
        if (cleaned.isEmpty()) return false
        return runCatching { mindItemRepository.createCollection(cleaned) }.getOrDefault(false)
    }

    // -----------------------------------------------------------------------
    // Dettaglio, raccolte assegnate e promemoria
    // -----------------------------------------------------------------------

    private fun loadAssignedCollections(itemId: String) {
        selectedItemCollectionsJob?.cancel()
        selectedItemCollectionsJob = viewModelScope.launch {
            val assigned = runCatching {
                val all = mindItemRepository.getCollections()
                all.filter { collection ->
                    mindItemRepository.getCollectionItemIds(collection.id).contains(itemId)
                }.map { it.id }.toSet()
            }.getOrDefault(emptySet())
            if (_selectedItem.value?.id == itemId) {
                _selectedItemCollectionIds.value = assigned
            }
        }
    }

    fun toggleItemInCollection(collectionId: String, itemId: String, add: Boolean) {
        _selectedItemCollectionIds.value = if (add) {
            _selectedItemCollectionIds.value + collectionId
        } else {
            _selectedItemCollectionIds.value - collectionId
        }
        viewModelScope.launch {
            runCatching {
                if (add) {
                    mindItemRepository.addItemsToCollection(collectionId, listOf(itemId))
                } else {
                    mindItemRepository.removeItemsFromCollection(collectionId, listOf(itemId))
                }
            }
        }
    }

    fun setReminderDone(item: MindItem, done: Boolean) {
        val now = System.currentTimeMillis()
        val updated = if (done) {
            item.copy(reminderDone = true, updatedAt = now)
        } else {
            val nextAt = item.reminderAt?.takeIf { it > now } ?: (now + 60_000L)
            item.copy(
                reminderDone = false,
                reminderAt = nextAt,
                reminderNotifiedAt = null,
                updatedAt = now
            )
        }
        updateItem(updated)
    }

    fun selectItem(item: MindItem) {
        _selectedItem.value = item
        _showDetail.value = true
        _pillolaState.value = PillolaState.Analisi
        _selectedItemCollectionIds.value = emptySet()
        loadAssignedCollections(item.id)
        // Analisi AI immediata se l'item non è ancora catalogato o se il
        // riassunto è solo testo grezzo (vecchie "pappardelle").
        if (item.needsAiReanalysis() && attemptedReanalysis.add(item.id)) {
            reanalyzeItem(item)
        }
    }

    /**
     * Rianalizza l'elemento con il motore AI attivo per ottenere un
     * riassunto e punti chiave puliti, scartando il rumore dell'interfaccia.
     */
    fun reanalyzeItem(item: MindItem) {
        if (_analyzingItemId.value != null) return
        viewModelScope.launch {
            _analyzingItemId.value = item.id
            _pillolaState.value = PillolaState.Analisi
            val updated = runCatching { reanalyzer.execute(item) }.getOrNull()
            if (updated != null) {
                mindItemRepository.update(updated)
                ReminderScheduler.sync(AppContainer.appContext, updated)
                if (_selectedItem.value?.id == updated.id) {
                    _selectedItem.value = updated
                }
            }
            _analyzingItemId.value = null
            _pillolaState.value = PillolaState.Idle
        }
    }

    fun closeDetail() {
        selectedItemCollectionsJob?.cancel()
        selectedItemCollectionsJob = null
        _selectedItemCollectionIds.value = emptySet()
        _showDetail.value = false
        _selectedItem.value = null
        _pillolaState.value = PillolaState.Idle
    }

    fun createNote(title: String, text: String, category: String?) {
        viewModelScope.launch {
            mindItemRepository.insert(
                MindItem(
                    type = ItemType.NOTE,
                    title = title.takeIf { it.isNotBlank() },
                    extractedText = text.takeIf { it.isNotBlank() },
                    category = category?.takeIf { it.isNotBlank() },
                    isProcessed = false
                )
            )
        }
    }

    /** Aggiorna i campi modificabili manualmente (titolo, categoria, tag, testo). */
    fun updateItem(updated: MindItem) {
        if (_selectedItem.value?.id == updated.id) {
            _selectedItem.value = updated
        }
        viewModelScope.launch {
            mindItemRepository.update(updated)
            ReminderScheduler.sync(AppContainer.appContext, updated)
        }
    }

    /** Archivia o ripristina un item (swipe destra). */
    fun setArchived(item: MindItem, archived: Boolean) {
        viewModelScope.launch {
            mindItemRepository.archiveById(item.id, archived)
            val refreshed = runCatching { mindItemRepository.getById(item.id) }.getOrNull() ?: item
            ReminderScheduler.sync(AppContainer.appContext, refreshed)
        }
    }

    /** Swipe sinistra o eliminazione dal dettaglio: rimuove l'item dal DB. */
    fun deleteItem(item: MindItem) {
        ReminderScheduler.cancel(AppContainer.appContext, item.id)
        ReminderNotifier.cancel(AppContainer.appContext, item.id)
        viewModelScope.launch {
            mindItemRepository.delete(item)
        }
        if (_selectedItem.value?.id == item.id) {
            closeDetail()
        }
    }

    /** Undo dell'eliminazione: reinserisce l'item con lo stesso ID. */
    fun restoreItem(item: MindItem) {
        viewModelScope.launch {
            mindItemRepository.insert(item)
            ReminderScheduler.sync(AppContainer.appContext, item)
        }
    }

    /** Elimina i file immagine associati a un item (dopo la finestra di undo). */
    fun cleanupItemFiles(item: MindItem) {
        viewModelScope.launch(Dispatchers.IO) {
            val paths = listOfNotNull(item.imagePath, item.thumbPath)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            val remaining = runCatching { mindItemRepository.getAllOnce() }.getOrNull()
            if (remaining != null) {
                paths.forEach { path ->
                    val stillReferenced = remaining.any {
                        it.imagePath == path || it.thumbPath == path
                    }
                    if (!stillReferenced) runCatching { File(path).delete() }
                }
            }
            if (!item.imagePath.isNullOrBlank() || !item.thumbPath.isNullOrBlank()) {
                runCatching {
                    mindItemRepository.markImageDeleted(item.id, System.currentTimeMillis())
                }
            }
        }
    }

    /** Elimina definitivamente tutti gli elementi archiviati e i file screenshot. */
    fun purgeArchive() {
        viewModelScope.launch(Dispatchers.IO) {
            val all = mindItemRepository.getAll().firstOrNull().orEmpty()
            val archived = all.filter { it.isArchived }
            val paths = archived.flatMap { item ->
                listOfNotNull(item.imagePath, item.thumbPath)
            }.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            archived.forEach { item ->
                ReminderScheduler.cancel(AppContainer.appContext, item.id)
                ReminderNotifier.cancel(AppContainer.appContext, item.id)
            }
            mindItemRepository.deleteAllArchived()
            val remaining = runCatching { mindItemRepository.getAllOnce() }.getOrNull()
            if (remaining != null) {
                paths.forEach { path ->
                    val stillReferenced = remaining.any {
                        it.imagePath == path || it.thumbPath == path
                    }
                    if (!stillReferenced) runCatching { File(path).delete() }
                }
            }
        }
    }
}

/** Icona e colore associati a una categoria suggerita dall'AI. */
internal fun categoryVisual(category: String): Pair<ImageVector, Color> {
    val key = category.trim().lowercase(Locale.ITALIAN)
    return when {
        key.contains("viagg") || key.contains("volo") || key.contains("hotel") ||
            key.contains("trasfer") || key.contains("vacanz") ->
            Icons.Default.Flight to Color(0xFF1E88E5)
        key.contains("ricett") || key.contains("cucina") || key.contains("cibo") ||
            key.contains("ristorant") || key.contains("spesa") ->
            Icons.Default.Restaurant to Color(0xFFF4511E)
        key.contains("lavoro") || key.contains("ufficio") || key.contains("progett") ->
            Icons.Default.Work to Color(0xFF5E35B1)
        key.contains("event") || key.contains("appuntament") || key.contains("calendari") ->
            Icons.Default.Event to Color(0xFF00897B)
        key.contains("shopping") || key.contains("acquist") || key.contains("prezz") ||
            key.contains("offert") ->
            Icons.Default.ShoppingCart to Color(0xFFD81B60)
        key.contains("personale") || key.contains("salute") || key.contains("famiglia") ->
            Icons.Default.Favorite to Color(0xFF43A047)
        key.contains("palestra") || key.contains("fitness") || key.contains("sport") ||
            key.contains("allenament") ->
            Icons.Default.FitnessCenter to Color(0xFF00897B)
        key.contains("not") || key.contains("idea") || key.contains("appunt") ->
            Icons.AutoMirrored.Filled.MenuBook to Color(0xFFFB8C00)
        key.contains("sold") || key.contains("finanz") || key.contains("bilancio") ||
            key.contains("bollett") ->
            Icons.Default.AttachMoney to Color(0xFF2E7D32)
        key.contains("scuola") || key.contains("studio") || key.contains("corso") ||
            key.contains("universit") || key.contains("libri") || key.contains("lettura") ->
            Icons.Default.School to Color(0xFF3949AB)
        key.contains("film") || key.contains("serie") || key.contains("cinema") ||
            key.contains("vod") ->
            Icons.Default.Movie to Color(0xFF8E24AA)
        key.contains("music") || key.contains("canzon") || key.contains("playlist") ->
            Icons.Default.MusicNote to Color(0xFFD81B60)
        key.contains("arte") || key.contains("design") || key.contains("disegn") ->
            Icons.Default.Palette to Color(0xFF8E24AA)
        key.contains("casa") ->
            Icons.Default.Home to Color(0xFF6D4C41)
        key.contains("lib") || key.contains("romanzo") ->
            Icons.AutoMirrored.Filled.MenuBook to Color(0xFF3949AB)
        else -> Icons.Default.Folder to Color(0xFF546E7A)
    }
}
