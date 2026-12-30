package com.aitap.ui.mindspace

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aitap.domain.usecase.ComposedAnswer
import com.aitap.ui.theme.components.WavyProgressIndicator
import com.aitap.ui.theme.expressive.ExpressiveActionPill
import com.aitap.ui.theme.expressive.ExpressiveMotion
import com.aitap.ui.theme.expressive.ExpressChip
import com.aitap.ui.theme.expressive.pressScale

/** Modalità della barra AI: filtro live oppure richiesta esplicita all'AI. */
enum class PromptMode { Search, Ask }

/** Suggerimento rapido generato dalle categorie/raccolte realmente presenti nel DB. */
data class PromptSuggestion(
    val label: String,
    val prompt: String,
    val icon: ImageVector? = null
)

/**
 * Barra AI flottante del Mind Space — Material 3 Expressive.
 *
 * - Toggle a pillola scorrevole "Cerca" / "Chiedi AI" con spring spaziale.
 * - Campo che si espande elasticamente su focus/risposta (`animateContentSize`).
 * - Risposta AI in card richiudibile sopra la barra con "Salva come nota".
 * - Chip suggerimento contestuali derivate dai dati reali del Mind Space.
 * - Pulsante "+" per comporre una nuova nota in uno sheet elastico.
 */
@Composable
fun PromptBar(
    mode: PromptMode,
    onModeChange: (PromptMode) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    askText: String,
    onAskTextChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onNewNoteClick: () -> Unit,
    isProcessing: Boolean,
    progressText: String?,
    composedAnswer: ComposedAnswer?,
    onDismissAnswer: () -> Unit,
    onSaveAnswer: () -> Unit,
    suggestions: List<PromptSuggestion>,
    onSuggestionClick: (PromptSuggestion) -> Unit,
    showNoteComposer: Boolean,
    noteComposer: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val value = if (mode == PromptMode.Search) searchQuery else askText
    val onValueChange: (String) -> Unit = { text ->
        if (mode == PromptMode.Search) onSearchQueryChange(text) else onAskTextChange(text)
    }
    var focused by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .padding(horizontal = 12.dp)
            .padding(bottom = 10.dp)
            .animateContentSize(ExpressiveMotion.SpatialBouncy()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // --- Sheet elastico "Nuova nota" ancorato sopra la barra ----------------
        AnimatedVisibility(
            visible = showNoteComposer,
            enter = fadeIn(tween(170)) +
                expandVertically(animationSpec = ExpressiveMotion.SpatialBouncy(), expandFrom = Alignment.Bottom) +
                slideInVertically(animationSpec = ExpressiveMotion.SpatialBouncy()) { it / 4 },
            exit = fadeOut(tween(130)) +
                shrinkVertically(animationSpec = ExpressiveMotion.EffectsSmooth(), shrinkTowards = Alignment.Bottom)
        ) {
            noteComposer()
        }

        // --- Risposta AI richiudibile sopra la barra -----------------------------
        AnimatedVisibility(
            visible = composedAnswer != null,
            enter = fadeIn(tween(180)) +
                expandVertically(animationSpec = ExpressiveMotion.SpatialBouncy(), expandFrom = Alignment.Bottom),
            exit = fadeOut(tween(130)) +
                shrinkVertically(animationSpec = ExpressiveMotion.EffectsSmooth(), shrinkTowards = Alignment.Bottom)
        ) {
            composedAnswer?.let { answer ->
                AnswerCard(
                    answer = answer,
                    onDismiss = onDismissAnswer,
                    onSave = onSaveAnswer
                )
            }
        }

        // --- Chip suggerimento contestuali --------------------------------------
        AnimatedVisibility(
            visible = mode == PromptMode.Ask &&
                composedAnswer == null &&
                !showNoteComposer &&
                !isProcessing &&
                suggestions.isNotEmpty()
        ) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                contentPadding = PaddingValues(horizontal = 2.dp)
            ) {
                items(suggestions, key = { "${it.label}|${it.prompt}" }) { suggestion ->
                    PromptSuggestionChip(
                        suggestion = suggestion,
                        onClick = { onSuggestionClick(suggestion) }
                    )
                }
            }
        }

        // --- Pillola flottante principale ---------------------------------------
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(30.dp),
            color = cs.surfaceContainerHigh,
            contentColor = cs.onSurface,
            tonalElevation = 2.dp,
            shadowElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    ModeToggle(mode = mode, onModeChange = onModeChange)
                    if (isProcessing) {
                        WavyProgressIndicator(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(42.dp)
                                .padding(end = 4.dp),
                            colore = cs.primary,
                            altezza = 10.dp,
                            numOnde = 2,
                            spessore = 2.dp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(24.dp),
                        color = cs.surfaceContainerLowest,
                        contentColor = cs.onSurface
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 15.dp, end = 5.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val placeholder = if (mode == PromptMode.Search) {
                                "Cerca nel Mind Space…"
                            } else {
                                "Chiedi all'AI o dai un comando…"
                            }
                            BasicTextField(
                                value = value,
                                onValueChange = onValueChange,
                                modifier = Modifier
                                    .weight(1f)
                                    .onFocusChanged { focused = it.isFocused },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = cs.onSurface,
                                    fontWeight = FontWeight.Medium
                                ),
                                singleLine = mode == PromptMode.Search,
                                maxLines = if (mode == PromptMode.Search) 1 else 4,
                                cursorBrush = SolidColor(cs.primary),
                                keyboardOptions = KeyboardOptions(
                                    imeAction = if (mode == PromptMode.Search) {
                                        ImeAction.Search
                                    } else {
                                        ImeAction.Send
                                    }
                                ),
                                keyboardActions = KeyboardActions(
                                    onSearch = { onSubmit() },
                                    onSend = { onSubmit() },
                                    onDone = { onSubmit() }
                                ),
                                decorationBox = { innerTextField ->
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (value.isEmpty()) {
                                            Text(
                                                text = placeholder,
                                                style = MaterialTheme.typography.bodyLarge.copy(
                                                    color = cs.onSurfaceVariant.copy(alpha = 0.72f)
                                                ),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        innerTextField()
                                    }
                                }
                            )

                            val submitInteraction = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isProcessing) cs.surfaceContainerHighest else cs.primary
                                    )
                                    .clickable(
                                        interactionSource = submitInteraction,
                                        indication = LocalIndication.current,
                                        enabled = !isProcessing,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSubmit()
                                        }
                                    )
                                    .pressScale(submitInteraction, enabled = !isProcessing),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (mode == PromptMode.Search) {
                                        Icons.Default.Search
                                    } else {
                                        Icons.AutoMirrored.Filled.Send
                                    },
                                    contentDescription = if (mode == PromptMode.Search) {
                                        "Cerca"
                                    } else {
                                        "Invia all'AI"
                                    },
                                    tint = if (isProcessing) {
                                        cs.onSurfaceVariant
                                    } else {
                                        cs.onPrimary
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    val addInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(if (showNoteComposer) cs.secondary else cs.primary)
                            .clickable(
                                interactionSource = addInteraction,
                                indication = LocalIndication.current,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onNewNoteClick()
                                }
                            )
                            .pressScale(addInteraction),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (showNoteComposer) Icons.Default.Close else Icons.Default.Add,
                            contentDescription = "Nuova nota",
                            tint = if (showNoteComposer) cs.onSecondary else cs.onPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                if (progressText != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp)
                            .padding(bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WavyProgressIndicator(
                            modifier = Modifier.width(34.dp),
                            colore = cs.primary,
                            altezza = 9.dp,
                            numOnde = 1,
                            spessore = 2.dp
                        )
                        Text(
                            text = progressText,
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeToggle(
    mode: PromptMode,
    onModeChange: (PromptMode) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = Modifier
            .width(220.dp)
            .height(38.dp)
            .clip(CircleShape)
            .background(cs.surfaceContainerLowest)
            .padding(3.dp)
    ) {
        val segmentWidthPx = with(density) { (maxWidth / 2).toPx() }
        val indicatorFraction by animateFloatAsState(
            targetValue = if (mode == PromptMode.Search) 0f else 1f,
            animationSpec = ExpressiveMotion.SpatialBouncy(),
            label = "prompt_mode_fraction"
        )
        // Traslazione solo su GPU (`graphicsLayer`) per evitare relayout a ogni frame (120Hz fluidi).
        Box(
            modifier = Modifier
                .graphicsLayer {
                    translationX = segmentWidthPx * indicatorFraction
                }
                .width(maxWidth / 2)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(cs.primary)
        )
        Row(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            ModeSegment(
                label = "Cerca",
                icon = Icons.Default.Search,
                selected = mode == PromptMode.Search,
                modifier = Modifier.weight(1f),
                onClick = {
                    if (mode != PromptMode.Search) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onModeChange(PromptMode.Search)
                    }
                }
            )
            ModeSegment(
                label = "Chiedi AI",
                icon = Icons.Default.AutoAwesome,
                selected = mode == PromptMode.Ask,
                modifier = Modifier.weight(1f),
                onClick = {
                    if (mode != PromptMode.Ask) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onModeChange(PromptMode.Ask)
                    }
                }
            )
        }
    }
}

@Composable
private fun ModeSegment(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val content by animateColorAsState(
        targetValue = if (selected) cs.onPrimary else cs.onSurfaceVariant,
        animationSpec = ExpressiveMotion.EffectsSmooth(),
        label = "prompt_segment_color"
    )
    Row(
        modifier = modifier
            .fillMaxHeight()
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 12.sp
            ),
            color = content,
            maxLines = 1
        )
    }
}

@Composable
private fun AnswerCard(
    answer: ComposedAnswer,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = cs.secondaryContainer,
        contentColor = cs.onSecondaryContainer,
        tonalElevation = 2.dp,
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = cs.onSecondaryContainer.copy(alpha = 0.12f),
                    contentColor = cs.onSecondaryContainer,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Risposta AI",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp
                        ),
                        color = cs.onSecondaryContainer.copy(alpha = 0.75f)
                    )
                    Text(
                        text = answer.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Chiudi risposta",
                        tint = cs.onSecondaryContainer,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Text(
                text = answer.text,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSecondaryContainer.copy(alpha = 0.92f),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 150.dp)
                    .verticalScroll(rememberScrollState())
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExpressiveActionPill(
                    label = "Salva come nota",
                    icon = Icons.Default.Save,
                    onClick = onSave,
                    containerColor = cs.primary,
                    contentColor = cs.onPrimary,
                    compact = true,
                    modifier = Modifier.weight(1f, fill = false)
                )
                answer.collectionName?.takeIf { it.isNotBlank() }?.let { name ->
                    Text(
                        text = "Raccolta: $name",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSecondaryContainer.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PromptSuggestionChip(
    suggestion: PromptSuggestion,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    Surface(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .pressScale(interaction),
        shape = CircleShape,
        color = cs.surfaceContainerHigh,
        contentColor = cs.onSurface,
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = suggestion.icon ?: Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = cs.primary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = suggestion.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Sheet elastico per comporre una nuova nota, mostrato sopra la barra AI
 * (dentro [PromptBar]) con campi titolo/testo/categoria e chip delle categorie
 * realmente presenti nel Mind Space.
 */
@Composable
fun NewNoteComposer(
    title: String,
    onTitleChange: (String) -> Unit,
    text: String,
    onTextChange: (String) -> Unit,
    category: String,
    onCategoryChange: (String) -> Unit,
    categories: List<String>,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainerHigh,
        contentColor = cs.onSurface,
        tonalElevation = 3.dp,
        shadowElevation = 12.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 430.dp)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = cs.primaryContainer,
                    contentColor = cs.onPrimaryContainer,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Notes,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Text(
                    text = "Nuova nota",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Chiudi",
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = onTitleChange,
                label = { Text(text = "Titolo") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                label = { Text(text = "Testo") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = category,
                onValueChange = onCategoryChange,
                label = { Text(text = "Categoria (opzionale)") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (categories.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    categories.forEach { existing ->
                        ExpressChip(
                            label = existing,
                            selected = category.equals(existing, ignoreCase = true),
                            onClick = {
                                onCategoryChange(
                                    if (category.equals(existing, ignoreCase = true)) "" else existing
                                )
                            }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExpressiveActionPill(
                    label = "Annulla",
                    onClick = onDismiss,
                    containerColor = cs.surfaceContainerHighest,
                    contentColor = cs.onSurface,
                    compact = true
                )
                ExpressiveActionPill(
                    label = "Salva",
                    icon = Icons.Default.Save,
                    onClick = onSave,
                    enabled = title.isNotBlank(),
                    containerColor = cs.primary,
                    contentColor = cs.onPrimary,
                    compact = true
                )
            }
        }
    }
}

/** Alias di compatibilità: la vecchia firma della barra non è più usata. */
@Suppress("unused")
private fun unusedColorReference(color: Color) = color
