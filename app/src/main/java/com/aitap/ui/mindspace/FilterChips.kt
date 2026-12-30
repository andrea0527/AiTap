package com.aitap.ui.mindspace

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aitap.data.room.entities.Collection
import com.aitap.data.room.entities.CollectionWithCount
import com.aitap.ui.theme.AitapShapes
import com.aitap.ui.theme.expressive.ExpressiveMotion
import com.aitap.ui.theme.expressive.pressScale

/** Valore sentinella per filtrare gli elementi senza categoria ("Da organizzare"). */
internal const val UNCATEGORIZED_CATEGORY = "__uncategorized__"

/**
 * Strip di chip filtro espressive del Mind Space.
 *
 * - "Tutte", raccolte dinamiche dal DB (fissate in testa) con icona, nome e
 *   conteggio, categorie legacy, "Da organizzare" e "Archivio".
 * - Forma a pillola piena quando selezionata, 16.dp quando a riposo, con
 *   morphing elastico e compressione tattile.
 * - Pressione lunga su una raccolta: rinomina, fissa, riarricchisci via web,
 *   elimina.
 * - Azioni finali "+ Nuova" e "Organizza".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MindSpaceFilterChips(
    activeCount: Int,
    collections: List<CollectionWithCount>,
    legacyCategories: List<String>,
    categoryCounts: Map<String, Int>,
    uncategorizedCount: Int,
    archivedCount: Int,
    selectedCollectionId: String?,
    selectedCategory: String?,
    archiveMode: Boolean,
    onShowAll: () -> Unit,
    onCollectionClick: (Collection) -> Unit,
    onCategoryClick: (String) -> Unit,
    onArchiveClick: () -> Unit,
    onNewCollection: (String) -> Unit,
    onOrganize: () -> Unit,
    onRenameCollection: (Collection, String) -> Unit,
    onTogglePinCollection: (Collection) -> Unit,
    onEnrichCollection: (Collection) -> Unit,
    onDeleteCollection: (Collection) -> Unit,
    modifier: Modifier = Modifier
) {
    val orderedCollections = remember(collections) {
        collections.sortedWith(
            compareByDescending<CollectionWithCount> { it.collection.isPinned }
                .thenBy { it.collection.sortOrder }
                .thenBy { it.collection.name.lowercase() }
        )
    }

    var sheetCollection by remember { mutableStateOf<Collection?>(null) }
    var renameTarget by remember { mutableStateOf<Collection?>(null) }
    var deleteTarget by remember { mutableStateOf<Collection?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        item(key = "chip_all") {
            ExpressiveFilterChip(
                label = "Tutte",
                count = activeCount,
                icon = Icons.Default.AutoAwesome,
                selected = selectedCollectionId == null && selectedCategory == null && !archiveMode,
                onClick = onShowAll
            )
        }

        items(orderedCollections, key = { "chip_collection_${it.collection.id}" }) { entry ->
            val collection = entry.collection
            val selected = !archiveMode && selectedCollectionId == collection.id
            ExpressiveFilterChip(
                label = collection.name,
                count = entry.itemCount,
                icon = collectionIconFor(collection.iconKey, collection.name),
                selected = selected,
                pinned = collection.isPinned,
                onClick = { onCollectionClick(collection) },
                onLongClick = { sheetCollection = collection }
            )
        }

        items(legacyCategories, key = { "chip_category_$it" }) { category ->
            ExpressiveFilterChip(
                label = category,
                count = categoryCounts[category] ?: 0,
                icon = categoryIconFor(category),
                selected = !archiveMode && selectedCollectionId == null && selectedCategory == category,
                onClick = { onCategoryClick(category) }
            )
        }

        if (uncategorizedCount > 0) {
            item(key = "chip_uncategorized") {
                ExpressiveFilterChip(
                    label = "Da organizzare",
                    count = uncategorizedCount,
                    icon = Icons.Default.Inbox,
                    selected = !archiveMode && selectedCollectionId == null &&
                        selectedCategory == UNCATEGORIZED_CATEGORY,
                    onClick = { onCategoryClick(UNCATEGORIZED_CATEGORY) }
                )
            }
        }

        item(key = "chip_archive") {
            ExpressiveFilterChip(
                label = "Archivio",
                count = archivedCount,
                icon = Icons.Default.Archive,
                selected = archiveMode,
                onClick = onArchiveClick
            )
        }

        item(key = "chip_new_collection") {
            FilterActionChip(
                label = "Nuova",
                icon = Icons.Default.Add,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = { showCreateDialog = true }
            )
        }

        item(key = "chip_organize") {
            FilterActionChip(
                label = "Organizza",
                icon = Icons.Default.AutoAwesome,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                onClick = onOrganize
            )
        }
    }

    // --- Azioni rapide raccolta (pressione lunga) --------------------------------
    sheetCollection?.let { collection ->
        ModalBottomSheet(
            onDismissRequest = { sheetCollection = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = AitapShapes.sheet,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 2.dp,
            dragHandle = { FloatingSheetHandle() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = collectionIconFor(collection.iconKey, collection.name),
                                contentDescription = null,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = collection.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (collection.isPinned) "Raccolta fissata in testa" else "Raccolta dinamica",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                CollectionSheetAction(
                    icon = Icons.Default.Edit,
                    title = "Rinomina raccolta",
                    subtitle = "Cambia il nome visualizzato nella strip",
                    onClick = {
                        sheetCollection = null
                        renameTarget = collection
                    }
                )
                CollectionSheetAction(
                    icon = Icons.Default.Star,
                    title = if (collection.isPinned) "Rimuovi dai fissati" else "Fissa in testa",
                    subtitle = "Mantieni la raccolta sempre in evidenza",
                    onClick = {
                        sheetCollection = null
                        onTogglePinCollection(collection)
                    }
                )
                CollectionSheetAction(
                    icon = Icons.Default.AutoAwesome,
                    title = "Riarricchisci via web",
                    subtitle = "Completa gli attributi mancanti con una ricerca web",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    onClick = {
                        sheetCollection = null
                        onEnrichCollection(collection)
                    }
                )
                CollectionSheetAction(
                    icon = Icons.Default.Delete,
                    title = "Elimina raccolta",
                    subtitle = "Gli elementi restano nel Mind Space",
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    onClick = {
                        sheetCollection = null
                        deleteTarget = collection
                    }
                )
            }
        }
    }

    renameTarget?.let { target ->
        CollectionNameDialog(
            title = "Rinomina raccolta",
            confirmLabel = "Salva",
            initialName = target.name,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                onRenameCollection(target, newName)
                renameTarget = null
            }
        )
    }

    if (showCreateDialog) {
        CollectionNameDialog(
            title = "Nuova raccolta",
            confirmLabel = "Crea",
            initialName = "",
            placeholder = "Es. Viaggi, Film, Ricette",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                onNewCollection(name)
                showCreateDialog = false
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            shape = RoundedCornerShape(28.dp),
            title = {
                Text(
                    text = "Eliminare \"${target.name}\"?",
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = "La raccolta verrà rimossa. Gli elementi al suo interno resteranno nel Mind Space.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteCollection(target)
                        deleteTarget = null
                    }
                ) {
                    Text(
                        text = "Elimina",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(text = "Annulla")
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExpressiveFilterChip(
    label: String,
    count: Int?,
    icon: ImageVector?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    pinned: Boolean = false,
    onLongClick: (() -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val corner by animateDpAsState(
        targetValue = if (selected) 30.dp else 16.dp,
        animationSpec = ExpressiveMotion.SpatialBouncy(),
        label = "filter_chip_corner"
    )
    val shape = RoundedCornerShape(corner)
    val container by animateColorAsState(
        targetValue = if (selected) cs.primary else cs.surfaceContainerHigh,
        animationSpec = ExpressiveMotion.EffectsSmooth(),
        label = "filter_chip_container"
    )
    val content by animateColorAsState(
        targetValue = if (selected) cs.onPrimary else cs.onSurface,
        animationSpec = ExpressiveMotion.EffectsSmooth(),
        label = "filter_chip_content"
    )

    Surface(
        modifier = modifier
            .clip(shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
                onLongClick = if (onLongClick != null) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick()
                    }
                } else {
                    null
                }
            )
            .pressScale(interaction),
        shape = shape,
        color = container,
        contentColor = content,
        tonalElevation = if (selected) 0.dp else 1.dp
    ) {
        Row(
            modifier = Modifier.padding(start = 11.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (pinned) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = "Fissata",
                    modifier = Modifier.size(13.dp),
                    tint = if (selected) content else cs.primary
                )
            }
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (selected) content else cs.primary
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 13.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (count != null) {
                Surface(
                    shape = CircleShape,
                    color = if (selected) cs.onPrimary.copy(alpha = 0.22f) else cs.surfaceContainerHighest,
                    contentColor = if (selected) cs.onPrimary else cs.onSurfaceVariant
                ) {
                    Text(
                        text = count.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterActionChip(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(50)
    Surface(
        modifier = Modifier
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .pressScale(interaction),
        shape = shape,
        color = containerColor,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CollectionSheetAction(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(22.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .pressScale(interaction),
        shape = shape,
        color = containerColor,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = contentColor.copy(alpha = 0.12f),
                contentColor = contentColor,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor.copy(alpha = 0.76f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun CollectionNameDialog(
    title: String,
    confirmLabel: String,
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    placeholder: String = "Nome raccolta"
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(text = title, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = {
                    Text(
                        text = placeholder,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val cleaned = name.trim()
                    if (cleaned.isNotEmpty()) onConfirm(cleaned)
                },
                enabled = name.trim().isNotEmpty()
            ) {
                Text(text = confirmLabel, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Annulla")
            }
        }
    )
}

/** Maniglia flottante degli sheet espressivi (pillola con elevazione). */
@Composable
internal fun FloatingSheetHandle(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.padding(top = 10.dp, bottom = 6.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = 3.dp
    ) {
        Box(
            modifier = Modifier
                .width(42.dp)
                .height(6.dp)
        )
    }
}
