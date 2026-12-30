package com.aitap.ui.mindspace

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.aitap.R
import com.aitap.ai.model.AiRequest
import com.aitap.di.AppContainer
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import kotlin.coroutines.resume

/**
 * Overlay interno "Ri-cerchia": mostra lo screenshot salvato e permette di
 * disegnare un lazo attorno a un'area per ritagliarla ed eseguire:
 * - scansione QR/barcode (ML Kit BarcodeScanning) -> apre link o cerca su Google
 * - analisi del ritaglio con il motore AI configurato (nessun OCR locale)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScreenshotRelassoOverlay(
    imagePath: String?,
    sourceTitle: String?,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val showMessage: (String) -> Unit = { message ->
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    val imageState by produceState<CropImageState>(
        initialValue = CropImageState.Loading,
        imagePath
    ) {
        value = withContext(Dispatchers.IO) {
            val path = imagePath?.takeIf { it.isNotBlank() }
                ?: return@withContext CropImageState.Missing
            if (!File(path).exists()) return@withContext CropImageState.Missing
            val loaded = runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
            if (loaded != null) CropImageState.Ready(loaded) else CropImageState.Missing
        }
    }

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    // Punti del lazo salvati in coordinate bitmap: restano allineati anche
    // quando il layout dell'immagine cambia (pannello risultato/azioni).
    var lassoPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var minX by remember { mutableStateOf(0f) }
    var minY by remember { mutableStateOf(0f) }
    var maxX by remember { mutableStateOf(0f) }
    var maxY by remember { mutableStateOf(0f) }
    var selectionRect by remember { mutableStateOf<Rect?>(null) }
    var processing by remember { mutableStateOf(false) }
    var processingLabel by remember { mutableStateOf<String?>(null) }
    var resultTitle by remember { mutableStateOf<String?>(null) }
    var resultText by remember { mutableStateOf<String?>(null) }
    var resultAction by remember { mutableStateOf<CropResultAction?>(null) }

    BackHandler(onBack = onClose)

    val runCropAction: (CropActionMode) -> Unit = action@{ mode ->
        if (processing) return@action
        val ready = imageState as? CropImageState.Ready
        if (ready == null) {
            showMessage(context.getString(R.string.crop_no_image))
            return@action
        }
        val rect = selectionRect
        if (rect == null) {
            showMessage(context.getString(R.string.crop_select_first))
            return@action
        }

        processing = true
        processingLabel = context.getString(
            when (mode) {
                CropActionMode.QR -> R.string.crop_processing_qr
                CropActionMode.AI -> R.string.crop_processing_ai
            }
        )
        resultTitle = null
        resultText = null
        resultAction = null

        scope.launch {
            val crop = withContext(Dispatchers.Default) {
                runCatching {
                    Bitmap.createBitmap(
                        ready.bitmap,
                        rect.left,
                        rect.top,
                        rect.width(),
                        rect.height()
                    )
                }.getOrNull()
            }
            if (crop == null) {
                processing = false
                processingLabel = null
                showMessage(context.getString(R.string.crop_generic_error))
                return@launch
            }
            try {
                when (mode) {
                    CropActionMode.QR -> {
                        val raw = runCatching { scanBarcodeOnCrop(crop) }
                            .getOrNull()
                            .orEmpty()
                            .trim()
                        if (raw.isEmpty()) {
                            showMessage(context.getString(R.string.crop_no_qr))
                        } else {
                            resultTitle = context.getString(R.string.crop_result_label)
                            resultText = raw
                            // Mostra prima il contenuto decodificato; l'apertura o la
                            // ricerca avvengono con il pulsante dedicato nel pannello.
                            resultAction = if (looksLikeWebUrl(raw)) {
                                CropResultAction.Open(raw)
                            } else {
                                CropResultAction.Search(raw)
                            }
                        }
                    }
                    CropActionMode.AI -> {
                        val aiText = analyzeCropWithAi(context, crop)
                        if (aiText.isNullOrBlank()) {
                            showMessage(context.getString(R.string.crop_ai_empty))
                        } else {
                            resultTitle = context.getString(R.string.crop_ai_title)
                            resultText = aiText
                            resultAction = CropResultAction.Search(aiText.take(160))
                        }
                    }
                }
            } catch (e: Exception) {
                Timber.w(e, "Azione di ritaglio fallita")
                showMessage(context.getString(R.string.crop_generic_error))
            } finally {
                processing = false
                processingLabel = null
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.88f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            ),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.92f),
            shape = RoundedCornerShape(28.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 18.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                // --- Header ---------------------------------------------------
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.crop_title),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        sourceTitle?.takeIf { it.isNotBlank() }?.let { title ->
                            Text(
                                text = title,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.detail_close)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        if (selectionRect == null) R.string.crop_hint else R.string.crop_selected_hint
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))

                // --- Immagine + selezione a lazo ------------------------------
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .onSizeChanged { canvasSize = it },
                    contentAlignment = Alignment.Center
                ) {
                    when (val state = imageState) {
                        CropImageState.Loading -> Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 3.dp
                            )
                            Text(
                                text = stringResource(R.string.crop_loading_image),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        CropImageState.Missing -> Text(
                            text = stringResource(R.string.crop_no_image),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                        is CropImageState.Ready -> {
                            val bmp = state.bitmap
                            val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
                            val accentColor = MaterialTheme.colorScheme.primary

                            Image(
                                bitmap = imageBitmap,
                                contentDescription = stringResource(R.string.detail_preview_desc),
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit
                            )
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(state, canvasSize, processing) {
                                        val geometry = computeImageFit(canvasSize, bmp.width, bmp.height)
                                        var activeStroke = false
                                        detectDragGestures(
                                            onDragStart = { raw ->
                                                activeStroke = geometry.contains(raw)
                                                if (activeStroke) {
                                                    val p = geometry.toBitmapPoint(
                                                        raw,
                                                        bmp.width,
                                                        bmp.height
                                                    )
                                                    lassoPoints = listOf(p)
                                                    minX = p.x
                                                    maxX = p.x
                                                    minY = p.y
                                                    maxY = p.y
                                                }
                                            },
                                            onDrag = { change, _ ->
                                                if (activeStroke) {
                                                    change.consume()
                                                    val p = geometry.toBitmapPoint(
                                                        change.position,
                                                        bmp.width,
                                                        bmp.height
                                                    )
                                                    lassoPoints = lassoPoints + p
                                                    minX = minOf(minX, p.x)
                                                    maxX = maxOf(maxX, p.x)
                                                    minY = minOf(minY, p.y)
                                                    maxY = maxOf(maxY, p.y)
                                                }
                                            },
                                            onDragEnd = {
                                                if (activeStroke) {
                                                    activeStroke = false
                                                    val left = minX.toInt().coerceIn(0, bmp.width - 1)
                                                    val top = minY.toInt().coerceIn(0, bmp.height - 1)
                                                    val right = maxX.toInt().coerceIn(left + 1, bmp.width)
                                                    val bottom = maxY.toInt().coerceIn(top + 1, bmp.height)
                                                    val width = right - left
                                                    val height = bottom - top
                                                    val minSide = maxOf(
                                                        24,
                                                        (minOf(bmp.width, bmp.height) * 0.03f).toInt()
                                                    )
                                                    if (width >= minSide && height >= minSide) {
                                                        // Aggiorna selezione e risultato solo a gesto concluso,
                                                        // così il layout non cambia durante il trascinamento.
                                                        selectionRect = Rect(left, top, right, bottom)
                                                        resultTitle = null
                                                        resultText = null
                                                        resultAction = null
                                                    } else {
                                                        selectionRect = null
                                                        resultTitle = null
                                                        resultText = null
                                                        resultAction = null
                                                        lassoPoints = emptyList()
                                                        showMessage(
                                                            context.getString(R.string.crop_selection_too_small)
                                                        )
                                                    }
                                                }
                                            },
                                            onDragCancel = {
                                                activeStroke = false
                                                lassoPoints = emptyList()
                                            }
                                        )
                                    }
                            ) {
                                val geometry = computeImageFit(canvasSize, bmp.width, bmp.height)
                                val points = lassoPoints
                                if (points.isNotEmpty()) {
                                    val path = Path()
                                    points.forEachIndexed { index, bitmapPoint ->
                                        val canvasPoint = geometry.toCanvasPoint(bitmapPoint)
                                        if (index == 0) {
                                            path.moveTo(canvasPoint.x, canvasPoint.y)
                                            if (points.size == 1) {
                                                path.lineTo(canvasPoint.x + 1f, canvasPoint.y)
                                            }
                                        } else {
                                            path.lineTo(canvasPoint.x, canvasPoint.y)
                                        }
                                    }
                                    drawPath(
                                        path = path,
                                        color = accentColor.copy(alpha = 0.45f),
                                        style = Stroke(
                                            width = 14.dp.toPx(),
                                            cap = StrokeCap.Round,
                                            join = StrokeJoin.Round
                                        )
                                    )
                                    drawPath(
                                        path = path,
                                        color = Color.White,
                                        style = Stroke(
                                            width = 4.dp.toPx(),
                                            cap = StrokeCap.Round,
                                            join = StrokeJoin.Round
                                        )
                                    )
                                }
                                val rect = selectionRect
                                if (rect != null) {
                                    val left = geometry.offsetX + rect.left * geometry.scale
                                    val top = geometry.offsetY + rect.top * geometry.scale
                                    val right = geometry.offsetX + rect.right * geometry.scale
                                    val bottom = geometry.offsetY + rect.bottom * geometry.scale
                                    drawRoundRect(
                                        color = accentColor,
                                        topLeft = Offset(left, top),
                                        size = Size(right - left, bottom - top),
                                        cornerRadius = CornerRadius(10.dp.toPx()),
                                        style = Stroke(width = 2.dp.toPx())
                                    )
                                }
                            }
                        }
                    }
                }

                // --- Pannello risultato ---------------------------------------
                resultText?.let { text ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            resultTitle?.let { title ->
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            SelectionContainer {
                                Text(
                                    text = text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 128.dp)
                                        .verticalScroll(rememberScrollState())
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val copied = copyTextToClipboard(context, text)
                                        showMessage(
                                            context.getString(
                                                if (copied) {
                                                    R.string.crop_copied
                                                } else {
                                                    R.string.crop_generic_error
                                                }
                                            )
                                        )
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(text = stringResource(R.string.crop_copy))
                                }
                                resultAction?.let { action ->
                                    Button(
                                        onClick = {
                                            when (action) {
                                                is CropResultAction.Open -> {
                                                    if (!openExternalUrl(context, action.value)) {
                                                        showMessage(
                                                            context.getString(R.string.detail_link_open_failed)
                                                        )
                                                    }
                                                }
                                                is CropResultAction.Search -> {
                                                    if (!searchGoogle(context, action.query)) {
                                                        showMessage(
                                                            context.getString(R.string.detail_search_failed)
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (action is CropResultAction.Open) {
                                                Icons.AutoMirrored.Filled.OpenInNew
                                            } else {
                                                Icons.Default.Search
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = stringResource(
                                                if (action is CropResultAction.Open) {
                                                    R.string.crop_open
                                                } else {
                                                    R.string.crop_search_google
                                                }
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // --- Azioni sul ritaglio --------------------------------------
                Spacer(modifier = Modifier.height(8.dp))
                when {
                    processing -> Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = processingLabel.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    selectionRect == null -> Text(
                        text = stringResource(R.string.crop_no_selection),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    else -> FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { runCropAction(CropActionMode.QR) },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.crop_qr))
                        }
                        Button(
                            onClick = { runCropAction(CropActionMode.AI) },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.tertiary,
                                contentColor = MaterialTheme.colorScheme.onTertiary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.crop_ai))
                        }
                        TextButton(
                            onClick = {
                                lassoPoints = emptyList()
                                selectionRect = null
                                resultTitle = null
                                resultText = null
                                resultAction = null
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = stringResource(R.string.crop_retry))
                        }
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 18.dp)
        )
    }
}

private sealed interface CropImageState {
    data object Loading : CropImageState
    data object Missing : CropImageState
    data class Ready(val bitmap: Bitmap) : CropImageState
}

private enum class CropActionMode { QR, AI }

private sealed interface CropResultAction {
    data class Open(val value: String) : CropResultAction
    data class Search(val query: String) : CropResultAction
}

private data class ImageFitGeometry(
    val scale: Float,
    val offsetX: Float,
    val offsetY: Float,
    val displayWidth: Float,
    val displayHeight: Float
) {
    fun contains(point: Offset): Boolean =
        displayWidth > 0f &&
            displayHeight > 0f &&
            point.x >= offsetX &&
            point.x <= offsetX + displayWidth &&
            point.y >= offsetY &&
            point.y <= offsetY + displayHeight

    fun clampToImage(point: Offset): Offset = Offset(
        point.x.coerceIn(offsetX, offsetX + displayWidth),
        point.y.coerceIn(offsetY, offsetY + displayHeight)
    )

    /** Converte un punto del canvas in coordinate bitmap (clampato ai bordi). */
    fun toBitmapPoint(point: Offset, bitmapWidth: Int, bitmapHeight: Int): Offset {
        if (scale <= 0f) return Offset.Zero
        val clamped = clampToImage(point)
        return Offset(
            ((clamped.x - offsetX) / scale).coerceIn(0f, bitmapWidth.toFloat()),
            ((clamped.y - offsetY) / scale).coerceIn(0f, bitmapHeight.toFloat())
        )
    }

    /** Converte un punto bitmap in coordinate canvas. */
    fun toCanvasPoint(point: Offset): Offset = Offset(
        offsetX + point.x * scale,
        offsetY + point.y * scale
    )
}

private fun computeImageFit(
    canvasSize: IntSize,
    bitmapWidth: Int,
    bitmapHeight: Int
): ImageFitGeometry {
    if (canvasSize.width <= 0 || canvasSize.height <= 0 || bitmapWidth <= 0 || bitmapHeight <= 0) {
        return ImageFitGeometry(1f, 0f, 0f, 0f, 0f)
    }
    val scale = minOf(
        canvasSize.width.toFloat() / bitmapWidth,
        canvasSize.height.toFloat() / bitmapHeight
    )
    val displayWidth = bitmapWidth * scale
    val displayHeight = bitmapHeight * scale
    return ImageFitGeometry(
        scale = scale,
        offsetX = (canvasSize.width - displayWidth) / 2f,
        offsetY = (canvasSize.height - displayHeight) / 2f,
        displayWidth = displayWidth,
        displayHeight = displayHeight
    )
}

private suspend fun scanBarcodeOnCrop(bitmap: Bitmap): String? =
    suspendCancellableCoroutine { continuation ->
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            .build()
        val scanner = BarcodeScanning.getClient(options)
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            scanner.process(image)
                .addOnSuccessListener { barcodes ->
                    val value = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                    if (continuation.isActive) continuation.resume(value)
                }
                .addOnFailureListener { e ->
                    Timber.w(e, "Scansione QR sul ritaglio fallita")
                    if (continuation.isActive) continuation.resume(null)
                }
                .addOnCompleteListener {
                    runCatching { scanner.close() }
                }
        } catch (e: Exception) {
            Timber.w(e, "Avvio scansione QR sul ritaglio fallito")
            runCatching { scanner.close() }
            if (continuation.isActive) continuation.resume(null)
        }
    }

private suspend fun analyzeCropWithAi(
    context: android.content.Context,
    crop: Bitmap
): String? = withContext(Dispatchers.IO) {
    runCatching {
        val request = AiRequest(
            prompt = context.getString(R.string.crop_ai_prompt),
            imageBitmap = crop,
            feature = "Ri-cerchia",
            freeform = true
        )
        val response = AppContainer.aiEngine.analyze(request)
        if (!response.success) return@runCatching null
        buildString {
            response.summary?.takeIf { it.isNotBlank() }?.let { append(it) }
            response.extractedKeyInfo
                ?.takeIf { it.isNotBlank() && it != response.summary }
                ?.let {
                    if (isNotEmpty()) append("\n\n")
                    append(it)
                }
            response.categorySuggested?.takeIf { it.isNotBlank() }?.let {
                if (isNotEmpty()) append("\n\n")
                append(context.getString(R.string.crop_ai_category_label, it))
            }
            if (response.tags.isNotEmpty()) {
                if (isNotEmpty()) append("\n")
                append(context.getString(R.string.crop_ai_tags_label, response.tags.joinToString(", ")))
            }
            if (isEmpty()) {
                response.rawJson?.trim()?.takeIf { it.isNotEmpty() }?.let { append(it) }
            }
        }.trim().takeIf { it.isNotEmpty() }
    }.getOrNull()
}
