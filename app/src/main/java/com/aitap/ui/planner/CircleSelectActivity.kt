package com.aitap.ui.planner

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aitap.di.AppContainer
import com.aitap.domain.model.PillolaState
import com.aitap.services.accessibility.AuroraEdgeGlow
import com.aitap.ui.theme.AitapTheme
import kotlinx.coroutines.delay
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.min

/**
 * Activity traslucida fullscreen che si apre sopra lo screenshot appena catturato:
 * mostra il bagliore multicolore rotante e permette all'utente di cerchiare col dito
 * la zona di interesse da inviare all'AI (oppure toccare "Analizza tutto" / attendere).
 */
class CircleSelectActivity : ComponentActivity() {

    companion object {
        const val EXTRA_SCREENSHOT_PATH = "extra_screenshot_path"
        const val EXTRA_REQUEST_ID = "extra_request_id"
    }

    private var delivered = false
    private var analyzing by mutableStateOf(false)
    private var analysisJob: Job? = null
    private var screenshotPath: String? = null
    private var requestId: String? = null
    private var screenshotBitmap: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        disableTransitions()
        super.onCreate(savedInstanceState)

        screenshotPath = intent.getStringExtra(EXTRA_SCREENSHOT_PATH)
        requestId = intent.getStringExtra(EXTRA_REQUEST_ID)
        screenshotBitmap = screenshotPath?.let { path ->
            runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
        }

        if (screenshotBitmap == null || requestId == null) {
            cancelAndFinish()
            return
        }

        val bmp = screenshotBitmap!!

        setContent {
            AitapTheme {
                CircleSelectScreen(
                    bitmap = bmp,
                    isAnalyzing = analyzing,
                    onAnalyzeRegion = { croppedRect ->
                        val croppedPath = cropAndSave(bmp, croppedRect)
                        startForegroundAnalysis(croppedPath = croppedPath)
                    },
                    onAnalyzeFull = {
                        startForegroundAnalysis(croppedPath = null)
                    },
                    onCancel = {
                        cancelAndFinish()
                    }
                )
            }
        }
    }

    private fun cropAndSave(source: Bitmap, normalizedRect: RectF): String? {
        return try {
            val left = (normalizedRect.left * source.width).toInt().coerceIn(0, source.width - 1)
            val top = (normalizedRect.top * source.height).toInt().coerceIn(0, source.height - 1)
            val right = (normalizedRect.right * source.width).toInt().coerceIn(left + 1, source.width)
            val bottom = (normalizedRect.bottom * source.height).toInt().coerceIn(top + 1, source.height)
            val width = right - left
            val height = bottom - top

            if (width < 40 || height < 40) return null

            val cropped = Bitmap.createBitmap(source, left, top, width, height)
            val dir = File(filesDir, "screenshots").apply { mkdirs() }
            val outFile = File(dir, "crop_${UUID.randomUUID()}.png")
            FileOutputStream(outFile).use { fos ->
                cropped.compress(Bitmap.CompressFormat.PNG, 92, fos)
            }
            cropped.recycle()
            outFile.absolutePath
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Se il motore attivo richiede il primo piano (Gemini Nano / AICore), mantiene
     * l'Activity visibile durante l'analisi per evitare l'errore 30.
     * Con LiteRT-LM o BYOK chiude subito la schermata così l'utente può tornare
     * immediatamente a usare il telefono mentre l'AI elabora in background.
     */
    private fun startForegroundAnalysis(croppedPath: String?) {
        if (delivered || analyzing) return
        val reqId = requestId ?: run {
            cancelAndFinish()
            return
        }
        delivered = true
        analysisJob = lifecycleScope.launch {
            val needsForeground = runCatching { AppContainer.requiresForegroundForActiveAi() }
                .getOrDefault(true)
            if (!needsForeground) {
                AppContainer.doubleTapController.deliverCircleResult(
                    requestId = reqId,
                    croppedPath = croppedPath,
                    cancelled = false
                )
                if (!isFinishing && !isDestroyed) {
                    finish()
                    disableTransitions()
                }
                return@launch
            }

            analyzing = true
            try {
                AppContainer.doubleTapController.deliverCircleResultAndWait(
                    requestId = reqId,
                    croppedPath = croppedPath,
                    cancelled = false
                )
            } finally {
                if (!isFinishing && !isDestroyed) {
                    finish()
                    disableTransitions()
                }
            }
        }
    }

    private fun cancelAndFinish() {
        analysisJob?.cancel()
        analysisJob = null
        if (!delivered) {
            delivered = true
            requestId?.let { reqId ->
                AppContainer.doubleTapController.deliverCircleResult(
                    requestId = reqId,
                    croppedPath = null,
                    cancelled = true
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

    override fun onDestroy() {
        analysisJob?.cancel()
        analysisJob = null
        if (!delivered) {
            delivered = true
            requestId?.let { reqId ->
                AppContainer.doubleTapController.deliverCircleResult(
                    requestId = reqId,
                    croppedPath = null,
                    cancelled = true
                )
            }
        }
        screenshotBitmap?.recycle()
        screenshotBitmap = null
        super.onDestroy()
    }
}

@Composable
private fun CircleSelectScreen(
    bitmap: Bitmap,
    isAnalyzing: Boolean,
    onAnalyzeRegion: (RectF) -> Unit,
    onAnalyzeFull: () -> Unit,
    onCancel: () -> Unit
) {
    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var hasStartedDrawing by remember { mutableStateOf(false) }
    var showHint by remember { mutableStateOf(true) }
    var pathVersion by remember { mutableStateOf(0) }
    val lassoPath = remember { Path() }
    var minX by remember { mutableStateOf(Float.MAX_VALUE) }
    var minY by remember { mutableStateOf(Float.MAX_VALUE) }
    var maxX by remember { mutableStateOf(0f) }
    var maxY by remember { mutableStateOf(0f) }

    // Se l'utente non tocca lo schermo entro 4.5s, analizza automaticamente tutto lo schermo
    LaunchedEffect(hasStartedDrawing, isAnalyzing) {
        if (!hasStartedDrawing && !isAnalyzing) {
            delay(4500)
            if (!hasStartedDrawing && !isAnalyzing) {
                onAnalyzeFull()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { canvasSize = it }
    ) {
        // Screenshot congelato sotto
        Image(
            bitmap = imageBitmap,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds
        )

        // Leggera velatura per evidenziare il bagliore e il tratto del dito
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (isAnalyzing) 0.22f else 0.14f))
        )

        // Bagliore aurora multicolore orbitante attorno ai bordi
        AuroraEdgeGlow(
            state = if (isAnalyzing) PillolaState.Analisi else PillolaState.Acquisizione,
            modifier = Modifier.fillMaxSize()
        )

        // Canvas per il gesto "Cerchia con il dito"
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isAnalyzing) Modifier
                    else Modifier.pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { start ->
                                hasStartedDrawing = true
                                showHint = false
                                lassoPath.reset()
                                lassoPath.moveTo(start.x, start.y)
                                minX = start.x
                                maxX = start.x
                                minY = start.y
                                maxY = start.y
                                pathVersion++
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val p = change.position
                                lassoPath.lineTo(p.x, p.y)
                                minX = min(minX, p.x)
                                maxX = max(maxX, p.x)
                                minY = min(minY, p.y)
                                maxY = max(maxY, p.y)
                                pathVersion++
                            },
                            onDragEnd = {
                                if (canvasSize.width > 0 && canvasSize.height > 0) {
                                    val padX = canvasSize.width * 0.03f
                                    val padY = canvasSize.height * 0.02f
                                    val rect = RectF(
                                        ((minX - padX) / canvasSize.width).coerceIn(0f, 1f),
                                        ((minY - padY) / canvasSize.height).coerceIn(0f, 1f),
                                        ((maxX + padX) / canvasSize.width).coerceIn(0f, 1f),
                                        ((maxY + padY) / canvasSize.height).coerceIn(0f, 1f)
                                    )
                                    if (rect.width() > 0.05f && rect.height() > 0.03f) {
                                        onAnalyzeRegion(rect)
                                    } else {
                                        onAnalyzeFull()
                                    }
                                } else {
                                    onAnalyzeFull()
                                }
                            },
                            onDragCancel = {
                                onCancel()
                            }
                        )
                    }
                )
        ) {
            // Leggendo pathVersion forziamo il ridisegno a ogni frame di drag
            if (pathVersion > 0) {
                // Alone luminoso del tratto
                drawPath(
                    path = lassoPath,
                    color = Color(0xFF00E5FF).copy(alpha = 0.45f),
                    style = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                // Linea principale nitida
                drawPath(
                    path = lassoPath,
                    color = Color.White,
                    style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }

        // Controlli minimali in basso durante selezione o analisi
        AnimatedVisibility(
            visible = isAnalyzing || showHint,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 36.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color(0xCC121218),
                tonalElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isAnalyzing) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(start = 6.dp)
                                .size(18.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF00E5FF)
                        )
                        Text(
                            text = "Analisi AI in corso…",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        TextButton(onClick = onCancel) {
                            Text("Chiudi", color = Color(0xFFCFD8DC), fontSize = 13.sp)
                        }
                    } else {
                        Text(
                            text = "Cerchia un'area",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                        Button(
                            onClick = onAnalyzeFull,
                            shape = RoundedCornerShape(20.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF2979FF),
                                contentColor = Color.White
                            )
                        ) {
                            Text("Tutto", fontSize = 13.sp)
                        }
                        TextButton(onClick = onCancel) {
                            Text("Annulla", color = Color(0xFFCFD8DC), fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}
