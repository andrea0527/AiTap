package com.aitap.ui.mindspace

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.aitap.ui.theme.AitapShapes
import kotlin.math.abs

/**
 * Overlay Canvas Compose per la selezione "Cerchia e Cerca" su un'immagine.
 */
@Composable
fun CircleSearchOverlay(
    imageUrl: String?,
    onSelectionCompleted: (SelectionResult) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectionPath by remember { mutableStateOf(Path()) }
    var isDrawing by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf<SelectionMode?>(null) }
    var rectStart by remember { mutableStateOf<Offset?>(null) }
    var rectCurrent by remember { mutableStateOf<Offset?>(null) }

    fun buildSelectionResult(): SelectionResult {
        return if (selectionMode == SelectionMode.RECTANGLE && rectStart != null && rectCurrent != null) {
            SelectionResult.Crop(
                type = SelectionResult.Type.Rectangle,
                rectStart = rectStart,
                rectEnd = rectCurrent
            )
        } else {
            SelectionResult.Crop(type = SelectionResult.Type.Lasso, path = selectionPath)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Immagine selezionata\n(da caricare da $imageUrl)",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            isDrawing = true
                            selectionMode = SelectionMode.LASSO
                            selectionPath = Path().apply { moveTo(offset.x, offset.y) }
                            rectStart = offset
                            rectCurrent = offset
                        },
                        onDragCancel = {
                            isDrawing = false
                            selectionMode = null
                            rectStart = null
                            rectCurrent = null
                        },
                        onDragEnd = {
                            isDrawing = false
                            onSelectionCompleted(buildSelectionResult())
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            selectionPath = Path().apply {
                                addPath(selectionPath)
                                lineTo(change.position.x, change.position.y)
                            }
                            rectCurrent = change.position
                        }
                    )
                }
        ) {
            drawPath(
                path = selectionPath,
                color = Color(0xFF6200EE).copy(alpha = 0.3f),
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
            )

            val start = rectStart
            val current = rectCurrent
            if (selectionMode == SelectionMode.RECTANGLE && start != null && current != null) {
                drawRect(
                    color = Color(0xFF03DAC6).copy(alpha = 0.2f),
                    topLeft = Offset(minOf(start.x, current.x), minOf(start.y, current.y)),
                    size = Size(abs(current.x - start.x), abs(current.y - start.y)),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 40.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        onSelectionCompleted(
                            SelectionResult.Crop(type = SelectionResult.Type.Lasso, path = selectionPath)
                        )
                    },
                    shape = AitapShapes.pill
                ) {
                    Text(text = "Copia testo")
                }
                Button(
                    onClick = {
                        onSelectionCompleted(
                            SelectionResult.Crop(
                                type = SelectionResult.Type.Rectangle,
                                rectStart = rectStart,
                                rectEnd = rectCurrent
                            )
                        )
                    },
                    shape = AitapShapes.pill
                ) {
                    Text(text = "Scansiona QR")
                }
                Button(
                    onClick = onClose,
                    shape = AitapShapes.pill
                ) {
                    Text(text = "Chiudi")
                }
            }
        }
    }
}

/** Risultato della selezione utente nell'overlay Cerchia e Cerca. */
sealed class SelectionResult {
    data class Crop(
        val type: Type,
        val path: Path? = null,
        val rectStart: Offset? = null,
        val rectEnd: Offset? = null
    ) : SelectionResult()

    enum class Type { Lasso, Rectangle }

    object Cancelled : SelectionResult()
}

private enum class SelectionMode { LASSO, RECTANGLE }
