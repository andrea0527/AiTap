package com.aitap.ui.mindspace

import android.graphics.BitmapFactory
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Note
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aitap.data.room.entities.ItemType
import com.aitap.data.room.entities.MindItem
import com.aitap.domain.usecase.decodeMindHighlights
import com.aitap.ui.theme.AitapShapes
import com.aitap.ui.theme.components.WavyProgressIndicator
import com.aitap.ui.theme.expressive.ExpressiveMotion
import com.aitap.ui.theme.expressive.pressScale
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Card del Mind Space — Material 3 Expressive.
 *
 * Tre varianti visive coerenti:
 * - screenshot: miniatura nitida arrotondata + badge categoria sovrapposto;
 * - testo/link/film/ricette/elenchi: card tonale tipografica con icona
 *   espressiva, attributi chiave come mini-pillole e highlights;
 * - eventi: contenitore terziario con badge data in stile calendario.
 *
 * La forma morpha da 28.dp a 18.dp su selezione/pressione, con compressione
 * tattile 0.96 e feedback aptico.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun ItemCard(
    item: MindItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    isSelected: Boolean = false,
    processing: Boolean = false,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    val pressed by interaction.collectIsPressedAsState()

    val corner by animateDpAsState(
        targetValue = if (isSelected || pressed) 18.dp else 28.dp,
        animationSpec = ExpressiveMotion.SpatialBouncy(),
        label = "item_card_corner"
    )
    val shape = RoundedCornerShape(corner)
    val scale by animateFloatAsState(
        targetValue = if (pressed) ExpressiveMotion.PRESSED_SCALE else 1f,
        animationSpec = ExpressiveMotion.PressScale(),
        label = "item_card_press_scale"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) cs.primary else Color.Transparent,
        animationSpec = ExpressiveMotion.EffectsSmooth(),
        label = "item_card_border"
    )
    val elevation by animateDpAsState(
        targetValue = if (isSelected) 8.dp else 1.dp,
        animationSpec = ExpressiveMotion.EffectsSmooth(),
        label = "item_card_elevation"
    )

    val hasImageRef = !item.imagePath.isNullOrBlank() || !item.thumbPath.isNullOrBlank()
    val isEvent = item.type == ItemType.EVENT || (item.eventStart != null && item.type != ItemType.NOTE)
    val hasActiveReminder = !item.reminderTitle.isNullOrBlank() && !item.reminderDone && !item.isArchived
    val isScreenshotVisual = item.type == ItemType.SCREENSHOT && hasImageRef && !isEvent

    val containerColor: Color
    val contentColor: Color
    when {
        isEvent -> {
            containerColor = cs.tertiaryContainer
            contentColor = cs.onTertiaryContainer
        }
        isScreenshotVisual -> {
            containerColor = cs.surfaceContainerHigh
            contentColor = cs.onSurface
        }
        hasActiveReminder -> {
            containerColor = cs.tertiaryContainer
            contentColor = cs.onTertiaryContainer
        }
        item.type == ItemType.NOTE -> {
            containerColor = cs.primaryContainer
            contentColor = cs.onPrimaryContainer
        }
        item.type == ItemType.LINK -> {
            containerColor = cs.secondaryContainer
            contentColor = cs.onSecondaryContainer
        }
        else -> {
            containerColor = cs.surfaceContainerHigh
            contentColor = cs.onSurface
        }
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            ),
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        border = if (borderColor != Color.Transparent) {
            androidx.compose.foundation.BorderStroke(2.dp, borderColor)
        } else {
            null
        },
        tonalElevation = if (isScreenshotVisual) 1.dp else 0.dp,
        shadowElevation = elevation
    ) {
        when {
            isScreenshotVisual -> ScreenshotCardContent(item, processing)
            isEvent -> EventCardContent(item, processing)
            else -> TypographicCardContent(
                item = item,
                processing = processing,
                hasActiveReminder = hasActiveReminder
            )
        }
    }
}

@Composable
private fun ScreenshotCardContent(item: MindItem, processing: Boolean) {
    val cs = MaterialTheme.colorScheme
    val thumbnail by produceState<ImageBitmap?>(initialValue = null, item.thumbPath, item.imagePath) {
        value = withContext(Dispatchers.IO) {
            val candidates = listOfNotNull(
                item.thumbPath?.takeIf { it.isNotBlank() },
                item.imagePath?.takeIf { it.isNotBlank() }
            )
            val file = candidates.map(::File).firstOrNull { it.exists() && it.length() > 0L }
                ?: return@withContext null
            runCatching {
                val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }

    Column(modifier = Modifier.padding(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(122.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(cs.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            val bmp = thumbnail
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = item.title ?: "Screenshot",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Image,
                    contentDescription = "Anteprima screenshot",
                    tint = cs.onSurfaceVariant,
                    modifier = Modifier.size(34.dp)
                )
            }

            item.category?.trim()?.takeIf { it.isNotBlank() }?.let { category ->
                MiniBadge(
                    text = category,
                    icon = categoryIconFor(category),
                    containerColor = cs.surfaceContainerLowest.copy(alpha = 0.90f),
                    contentColor = cs.onSurface,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                )
            }

            if (processing) {
                Surface(
                    shape = CircleShape,
                    color = cs.surfaceContainerLowest.copy(alpha = 0.9f),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                ) {
                    WavyProgressIndicator(
                        modifier = Modifier
                            .width(26.dp)
                            .padding(horizontal = 5.dp, vertical = 5.dp),
                        altezza = 9.dp,
                        numOnde = 1,
                        spessore = 2.dp,
                        colore = cs.primary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = item.title?.takeIf { it.isNotBlank() }
                ?: item.summary?.takeIf { it.isNotBlank() }
                ?: "Screenshot",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = cs.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        item.title?.takeIf { it.isNotBlank() }?.let { title ->
            item.summary?.takeIf { it.isNotBlank() }?.let { summary ->
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(7.dp))
        CardMetaRow(
            item = item,
            contentColor = cs.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

@Composable
private fun EventCardContent(item: MindItem, processing: Boolean) {
    val cs = MaterialTheme.colorScheme
    val start = item.eventStart
    val dayText = if (start != null) {
        SimpleDateFormat("d", Locale.ITALIAN).format(Date(start))
    } else null
    val monthText = if (start != null) {
        SimpleDateFormat("MMM", Locale.ITALIAN).format(Date(start))
            .replace(".", "")
            .uppercase(Locale.ITALIAN)
    } else null

    Column(modifier = Modifier.padding(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = cs.onTertiaryContainer.copy(alpha = 0.12f),
                contentColor = cs.onTertiaryContainer,
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Event,
                        contentDescription = "Evento",
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            Text(
                text = item.category?.takeIf { it.isNotBlank() } ?: "Evento",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp
                ),
                color = cs.onTertiaryContainer.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (processing) {
                WavyProgressIndicator(
                    modifier = Modifier.width(28.dp),
                    colore = cs.onTertiaryContainer,
                    altezza = 9.dp,
                    numOnde = 1,
                    spessore = 2.dp
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (start != null && dayText != null && monthText != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = cs.onTertiaryContainer.copy(alpha = 0.14f),
                    contentColor = cs.onTertiaryContainer
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = dayText,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                lineHeight = 24.sp
                            ),
                            color = cs.onTertiaryContainer
                        )
                        Text(
                            text = monthText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            ),
                            color = cs.onTertiaryContainer.copy(alpha = 0.85f)
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title?.takeIf { it.isNotBlank() } ?: "Evento",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = cs.onTertiaryContainer,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (start != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = formatEventDateTime(start, item.eventEnd),
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onTertiaryContainer.copy(alpha = 0.8f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                item.location?.trim()?.takeIf { it.isNotBlank() }?.let { location ->
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Place,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = cs.onTertiaryContainer.copy(alpha = 0.8f)
                        )
                        Text(
                            text = location,
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onTertiaryContainer.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (item.summary?.isNotBlank() == true) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = item.summary,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onTertiaryContainer.copy(alpha = 0.85f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (item.reminderTitle?.isNotBlank() == true && !item.reminderDone) {
            Spacer(modifier = Modifier.height(8.dp))
            ReminderBadge(contentColor = cs.onTertiaryContainer)
        }

        Spacer(modifier = Modifier.height(8.dp))
        CardMetaRow(item = item, contentColor = cs.onTertiaryContainer.copy(alpha = 0.72f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TypographicCardContent(
    item: MindItem,
    processing: Boolean,
    hasActiveReminder: Boolean
) {
    val cs = MaterialTheme.colorScheme
    val contentColor = cs.onPrimaryContainer
    // Il colore del contenuto dipende dal contenitore scelto in ItemCard:
    // per le note è onPrimaryContainer, per link/secondarie onSecondaryContainer.
    val resolvedContent = when {
        hasActiveReminder -> cs.onTertiaryContainer
        item.type == ItemType.NOTE -> cs.onPrimaryContainer
        item.type == ItemType.LINK -> cs.onSecondaryContainer
        else -> cs.onSurface
    }
    val icon = categoryIconFor(item.category ?: item.type.name, fallbackType = item.type)
    val highlights = remember(item.highlights) { decodeMindHighlights(item.highlights) }
    val attributes = remember(item.attributesJson) { decodeCardAttributes(item.attributesJson) }
    val tags = remember(item.tags) { decodeMindTags(item.tags) }
    val summary = item.summary?.trim()?.takeIf { it.isNotBlank() }
    val title = item.title?.trim()?.takeIf { it.isNotBlank() }

    Column(modifier = Modifier.padding(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = resolvedContent.copy(alpha = 0.13f),
                contentColor = resolvedContent,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = item.category ?: item.type.name,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = (item.category?.takeIf { it.isNotBlank() } ?: typeLabelFor(item.type))
                        .uppercase(Locale.ITALIAN),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    ),
                    color = resolvedContent.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (processing) {
                    Spacer(modifier = Modifier.height(3.dp))
                    WavyProgressIndicator(
                        modifier = Modifier.width(30.dp),
                        colore = resolvedContent,
                        altezza = 8.dp,
                        numOnde = 1,
                        spessore = 2.dp
                    )
                }
            }
            if (item.sourceUrl?.isNotBlank() == true) {
                Icon(
                    imageVector = Icons.Default.Link,
                    contentDescription = "Link",
                    tint = resolvedContent.copy(alpha = 0.72f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(9.dp))

        Text(
            text = title ?: summary ?: "Senza titolo",
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                lineHeight = 21.sp
            ),
            color = resolvedContent,
            maxLines = if (title != null) 3 else 4,
            overflow = TextOverflow.Ellipsis
        )

        if (title != null && summary != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = resolvedContent.copy(alpha = 0.82f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (attributes.isNotEmpty()) {
            Spacer(modifier = Modifier.height(9.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                attributes.entries.take(3).forEach { (key, value) ->
                    MiniAttributePill(
                        key = key,
                        value = value,
                        containerColor = resolvedContent.copy(alpha = 0.12f),
                        contentColor = resolvedContent
                    )
                }
            }
        }

        if (highlights.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                highlights.take(2).forEach { point ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = resolvedContent.copy(alpha = 0.78f),
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(11.dp)
                        )
                        Text(
                            text = point,
                            style = MaterialTheme.typography.labelSmall,
                            color = resolvedContent.copy(alpha = 0.88f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (hasActiveReminder) {
            Spacer(modifier = Modifier.height(8.dp))
            ReminderBadge(contentColor = resolvedContent)
        }

        Spacer(modifier = Modifier.height(9.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (tags.isNotEmpty()) {
                Text(
                    text = tags.take(2).joinToString("  ") { "#$it" },
                    style = MaterialTheme.typography.labelSmall,
                    color = resolvedContent.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Text(
                    text = item.appLabel?.takeIf { it.isNotBlank() } ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = resolvedContent.copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = SimpleDateFormat("dd/MM", Locale.ITALIAN).format(Date(item.createdAt)),
                style = MaterialTheme.typography.labelSmall,
                color = resolvedContent.copy(alpha = 0.68f)
            )
        }
    }
}

@Composable
private fun ReminderBadge(contentColor: Color) {
    Surface(
        shape = RoundedCornerShape(50),
        color = contentColor.copy(alpha = 0.14f),
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.NotificationsActive,
                contentDescription = null,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = "Promemoria",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MiniAttributePill(
    key: String,
    value: String,
    containerColor: Color,
    contentColor: Color
) {
    val label = if (key.isBlank()) value else "${formatAttributeLabel(key)} $value"
    Surface(
        shape = RoundedCornerShape(50),
        color = containerColor,
        contentColor = contentColor
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun CardMetaRow(
    item: MindItem,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (!item.isProcessed) {
            Icon(
                imageVector = Icons.Default.HourglassEmpty,
                contentDescription = "In catalogazione",
                tint = contentColor.copy(alpha = 0.8f),
                modifier = Modifier.size(11.dp)
            )
        }
        Text(
            text = item.appLabel?.takeIf { it.isNotBlank() } ?: typeLabelFor(item.type),
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = SimpleDateFormat("dd/MM", Locale.ITALIAN).format(Date(item.createdAt)),
            style = MaterialTheme.typography.labelSmall,
            color = contentColor.copy(alpha = 0.82f)
        )
    }
}

@Composable
private fun MiniBadge(
    text: String,
    icon: ImageVector?,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = containerColor,
        contentColor = contentColor,
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Wrapper con swipe laterale su ogni card della griglia:
 * - verso destra (StartToEnd) -> Archivia / Ripristina (`secondaryContainer`);
 * - verso sinistra (EndToStart) -> Elimina (`errorContainer`, feedback aptico
 *   quando si supera la soglia).
 */
@Composable
fun SwipeableItemCard(
    item: MindItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onDelete: () -> Unit,
    onArchiveToggle: () -> Unit,
    modifier: Modifier = Modifier,
    processing: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    // Stato NON salvabile (remember, non rememberSaveable): se la card esce
    // dalla griglia (es. dopo "Archivia") e rientra con un "Annulla", deve
    // ripartire da Settled. Con lo stato salvabile di rememberSwipeToDismissBoxState
    // il valore "dismissed" veniva ripristinato e l'azione partiva di nuovo,
    // ri-archiviando l'elemento appena ripristinato.
    val dismissState = remember(item.id) {
        SwipeToDismissBoxState(
            initialValue = SwipeToDismissBoxValue.Settled,
            positionalThreshold = { totalDistance -> totalDistance * 0.32f }
        )
    }
    // SwipeToDismissBox rilancia `onDismiss` anche quando cambia l'identità
    // della lambda; il guard assicura una sola azione per gesto.
    var dismissHandled by remember(item.id) { mutableStateOf(false) }

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = true,
        onDismiss = { value ->
            if (!dismissHandled) {
                dismissHandled = true
                when (value) {
                    SwipeToDismissBoxValue.StartToEnd -> {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onArchiveToggle()
                    }
                    SwipeToDismissBoxValue.EndToStart -> {
                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                        onDelete()
                    }
                    SwipeToDismissBoxValue.Settled -> Unit
                }
                scope.launch {
                    dismissState.reset()
                    dismissHandled = false
                }
            }
        },
        backgroundContent = {
            val direction = dismissState.dismissDirection
            if (direction != SwipeToDismissBoxValue.Settled) {
                val isArchiveSwipe = direction == SwipeToDismissBoxValue.StartToEnd
                val progress = dismissState.progress.coerceIn(0f, 1f)
                val armed = progress >= 0.62f
                val targetContainer = if (isArchiveSwipe) cs.secondaryContainer else cs.errorContainer
                val targetContent = if (isArchiveSwipe) cs.onSecondaryContainer else cs.onErrorContainer
                val animatedContainer by animateColorAsState(
                    targetValue = targetContainer,
                    animationSpec = ExpressiveMotion.EffectsSmooth(),
                    label = "swipe_container"
                )
                val animatedContent by animateColorAsState(
                    targetValue = targetContent,
                    animationSpec = ExpressiveMotion.EffectsSmooth(),
                    label = "swipe_content"
                )

                LaunchedEffect(armed, isArchiveSwipe, direction) {
                    if (!isArchiveSwipe && armed) {
                        haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                    }
                }

                val backgroundAlpha = (0.45f + 0.55f * progress).coerceIn(0.45f, 1f)
                val iconScale = 0.62f + 0.5f * progress + if (armed) 0.1f else 0f

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(AitapShapes.card)
                        .background(animatedContainer.copy(alpha = backgroundAlpha))
                        .padding(horizontal = 16.dp),
                    contentAlignment = if (isArchiveSwipe) Alignment.CenterStart else Alignment.CenterEnd
                ) {
                    Column(
                        modifier = Modifier.graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                !isArchiveSwipe -> Icons.Default.Delete
                                item.isArchived -> Icons.Default.Unarchive
                                else -> Icons.Default.Archive
                            },
                            contentDescription = null,
                            tint = animatedContent,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = when {
                                !isArchiveSwipe -> "Elimina"
                                item.isArchived -> "Ripristina"
                                else -> "Archivia"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = animatedContent
                        )
                    }
                }
            }
        }
    ) {
        ItemCard(
            item = item,
            onClick = onClick,
            onLongClick = onLongClick,
            isSelected = isSelected,
            processing = processing
        )
    }
}

internal fun typeLabelFor(type: ItemType): String = when (type) {
    ItemType.SCREENSHOT -> "Screenshot"
    ItemType.NOTE -> "Nota"
    ItemType.LINK -> "Link"
    ItemType.EVENT -> "Evento"
}

/** Icona espressiva per una categoria (testo) o tipo di elemento. */
internal fun categoryIconFor(
    category: String?,
    fallbackType: ItemType = ItemType.NOTE
): ImageVector {
    val key = category?.trim()?.lowercase(Locale.ITALIAN).orEmpty()
    if (key.isEmpty()) {
        return when (fallbackType) {
            ItemType.SCREENSHOT -> Icons.Default.Image
            ItemType.NOTE -> Icons.AutoMirrored.Filled.Note
            ItemType.LINK -> Icons.Default.Link
            ItemType.EVENT -> Icons.Default.Event
        }
    }
    return when {
        key == "screenshot" -> Icons.Default.Image
        key == "evento" || key == "event" -> Icons.Default.Event
        key == "link" -> Icons.Default.Link
        key == "nota" || key == "note" -> Icons.AutoMirrored.Filled.Notes
        key.contains("viagg") || key.contains("volo") || key.contains("hotel") ||
            key.contains("trasfer") || key.contains("vacanz") -> Icons.Default.Flight
        key.contains("ricett") || key.contains("cucina") || key.contains("cibo") ||
            key.contains("ristorant") || key.contains("spesa") -> Icons.Default.Restaurant
        key.contains("lavoro") || key.contains("ufficio") || key.contains("progett") -> Icons.Default.Work
        key.contains("event") || key.contains("appuntament") || key.contains("calendari") -> Icons.Default.Event
        key.contains("shopping") || key.contains("acquist") || key.contains("prezz") ||
            key.contains("offert") -> Icons.Default.ShoppingCart
        key.contains("personale") || key.contains("salute") || key.contains("famiglia") -> Icons.Default.Favorite
        key.contains("palestra") || key.contains("fitness") || key.contains("sport") ||
            key.contains("allenament") -> Icons.Default.FitnessCenter
        key.contains("not") || key.contains("idea") || key.contains("appunt") -> Icons.AutoMirrored.Filled.Notes
        key.contains("sold") || key.contains("finanz") || key.contains("bilancio") ||
            key.contains("bollett") -> Icons.Default.AttachMoney
        key.contains("scuola") || key.contains("studio") || key.contains("corso") ||
            key.contains("universit") || key.contains("libri") || key.contains("lettura") -> Icons.Default.School
        key.contains("film") || key.contains("serie") || key.contains("cinema") ||
            key.contains("vod") -> Icons.Default.Movie
        key.contains("music") || key.contains("canzon") || key.contains("playlist") -> Icons.Default.MusicNote
        key.contains("arte") || key.contains("design") || key.contains("disegn") -> Icons.Default.Palette
        key.contains("casa") -> Icons.Default.Home
        key.contains("lib") || key.contains("romanzo") -> Icons.AutoMirrored.Filled.MenuBook
        else -> when (fallbackType) {
            ItemType.SCREENSHOT -> Icons.Default.Image
            ItemType.LINK -> Icons.Default.Link
            ItemType.EVENT -> Icons.Default.Event
            else -> Icons.Default.Folder
        }
    }
}

/** Icona di una raccolta dinamica a partire da `iconKey` (Room) o dal nome. */
internal fun collectionIconFor(iconKey: String?, name: String): ImageVector {
    val key = iconKey?.trim()?.lowercase(Locale.ROOT).orEmpty()
    if (key.isEmpty()) return categoryIconFor(name)
    return when (key) {
        "movie" -> Icons.Default.Movie
        "restaurant" -> Icons.Default.Restaurant
        "flight" -> Icons.Default.Flight
        "work" -> Icons.Default.Work
        "shopping" -> Icons.Default.ShoppingCart
        "event" -> Icons.Default.Event
        "book" -> Icons.AutoMirrored.Filled.MenuBook
        "fitness" -> Icons.Default.FitnessCenter
        "music" -> Icons.Default.MusicNote
        "school" -> Icons.Default.School
        "money" -> Icons.Default.AttachMoney
        "home" -> Icons.Default.Home
        else -> categoryIconFor(name)
    }
}

internal fun decodeCardAttributes(raw: String?): Map<String, String> {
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

internal fun formatAttributeLabel(key: String): String =
    key.replace('_', ' ')
        .trim()
        .replaceFirstChar { it.titlecase(Locale.ITALIAN) }

/** Formatta data/ora di un evento in modo compatto e leggibile (es. "Mar 23 Dic · 18:00"). */
internal fun formatEventDateTime(startMillis: Long, endMillis: Long?): String {
    val locale = Locale.ITALIAN
    val dayFormat = SimpleDateFormat("EEE d MMM", locale)
    val timeFormat = SimpleDateFormat("HH:mm", locale)
    fun day(millis: Long): String =
        dayFormat.format(Date(millis)).replaceFirstChar { it.titlecase(locale) }

    val startText = "${day(startMillis)} · ${timeFormat.format(Date(startMillis))}"
    if (endMillis == null || endMillis <= startMillis) return startText
    return if (dayFormat.format(Date(startMillis)) == dayFormat.format(Date(endMillis))) {
        "$startText–${timeFormat.format(Date(endMillis))}"
    } else {
        "$startText → ${day(endMillis)} ${timeFormat.format(Date(endMillis))}"
    }
}
