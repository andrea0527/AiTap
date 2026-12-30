package com.aitap.services.doubletap

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.aitap.ai.model.AiPromptBuilder
import com.aitap.ai.model.AiRequest
import com.aitap.ai.model.AiResponse
import com.aitap.R
import com.aitap.ui.planner.CandidateKind
import com.aitap.ui.planner.EditAiResultActivity
import com.aitap.ui.planner.MultiItemSelectionActivity
import com.aitap.ui.planner.PendingMultiSelection
import com.aitap.ui.planner.PendingMultiSelectionStore
import com.aitap.ui.planner.SelectableAiCandidate
import com.aitap.ai.usage.AiUsageTracker
import com.aitap.data.datastore.SettingsDataStore
import com.aitap.data.room.entities.ItemType
import com.aitap.data.room.entities.MindItem
import com.aitap.di.AiBackend
import com.aitap.di.AppContainer
import com.aitap.domain.model.PillolaState
import com.aitap.domain.reminder.ReminderNotifier
import com.aitap.domain.reminder.ReminderPlanner
import com.aitap.domain.reminder.ReminderScheduler
import com.aitap.domain.usecase.CaptureScreenshotUseCaseImpl
import com.aitap.domain.usecase.CreateCalendarEventUseCaseImpl
import com.aitap.domain.usecase.ExtractSourceContextUseCaseImpl
import com.aitap.domain.usecase.SourceContext
import com.aitap.services.accessibility.AitapAccessibilityService
import com.aitap.services.accessibility.HomeVsAppDetector
import com.aitap.ui.planner.CircleSelectActivity
import com.aitap.ui.qr.TransparentQrActivity
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

private data class PendingCaptureSession(
    val requestId: String,
    val fullScreenshotPath: String,
    val sourceContext: SourceContext
)

/**
 * Coordina acquisizione schermo, selezione "cerchia", analisi AI e notifica
 * di risultato dopo un doppio tap sul retro.
 *
 * Vive nel processo dell'app ed è pilotato da [AitapAccessibilityService]:
 * non serve più un foreground service, quindi non viene mostrata alcuna
 * notifica persistente. L'analisi è affidata esclusivamente ai motori AI
 * (Gemini Nano on-device o BYOK multimodale) sull'immagine dello schermo:
 * nessun OCR locale.
 */
class DoubleTapController(private val context: Context) {

    private val overlayWindowManager by lazy { AppContainer.overlayWindowManager }
    private val notificationManager by lazy {
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val nextResultNotifId = AtomicInteger(2000)
    private val pendingCaptures = ConcurrentHashMap<String, PendingCaptureSession>()

    init {
        createNotificationChannel()
    }

    private companion object {
        const val PROGRESS_NOTIFICATION_ID = 1002
        const val AI_CHANNEL_ID = "aitap_ai_results"
        const val AI_CHANNEL_NAME = "Risultati Analisi AI"
    }

    /** Gestisce un doppio tap confermato dal rilevatore sensori. */
    fun onDoubleTap(accessibilityService: AitapAccessibilityService) {
        scope.launch {
            // In modalità "Solo QR" nessuna schermata viene catturata né
            // analizzata: il doppio tap apre sempre e solo lo scanner.
            if (AppContainer.settingsDataStore.aiMode.first() == SettingsDataStore.AI_MODE_QR_ONLY) {
                Timber.i("Routing doppio tap: modalità Solo QR, apro lo scanner QR/barcode")
                launchQrScanner(accessibilityService)
                return@launch
            }

            val homeDetector = HomeVsAppDetector(context, accessibilityService)
            val isHome = homeDetector.isHomeScreen()
            Timber.i(
                "Routing doppio tap: isHome=%s, foregroundPkg=%s",
                isHome,
                accessibilityService.getForegroundPackage()
            )

            if (isHome) {
                launchQrScanner(accessibilityService)
            } else {
                captureAndOpenCircleSelect(accessibilityService, homeDetector)
            }
        }
    }

    /**
     * Esegue la consegna della selezione "cerchia" e attende il completamento
     * dell'analisi AI restando nel contesto del chiamante (es. mentre
     * [CircleSelectActivity] è ancora in primo piano, necessario per AICore /
     * Gemini Nano che blocca le richieste in background con errore 30).
     */
    suspend fun deliverCircleResultAndWait(
        requestId: String,
        croppedPath: String?,
        cancelled: Boolean
    ) {
        val session = pendingCaptures.remove(requestId) ?: return
        if (cancelled) {
            if (session.fullScreenshotPath.isNotBlank()) {
                runCatching { File(session.fullScreenshotPath).delete() }
            }
            if (!croppedPath.isNullOrBlank()) {
                runCatching { File(croppedPath).delete() }
            }
            Timber.i("Flusso B: selezione annullata dall'utente")
            return
        }

        val isCropped = !croppedPath.isNullOrBlank()
        val analysisPath = if (isCropped) croppedPath else session.fullScreenshotPath
        runAnalysis(
            session = session,
            analysisImagePath = analysisPath,
            isCropped = isCropped,
            showOverlay = false,
            openMultiSelectIfForeground = true
        )
    }

    /** Riceve l'esito della selezione "cerchia" da [CircleSelectActivity]. */
    fun deliverCircleResult(requestId: String, croppedPath: String?, cancelled: Boolean) {
        val session = pendingCaptures.remove(requestId) ?: return
        if (cancelled) {
            if (session.fullScreenshotPath.isNotBlank()) {
                runCatching { File(session.fullScreenshotPath).delete() }
            }
            if (!croppedPath.isNullOrBlank()) {
                runCatching { File(croppedPath).delete() }
            }
            Timber.i("Flusso B: selezione annullata dall'utente")
            return
        }

        val isCropped = !croppedPath.isNullOrBlank()
        val analysisPath = if (isCropped) croppedPath else session.fullScreenshotPath
        scope.launch {
            runAnalysis(
                session = session,
                analysisImagePath = analysisPath,
                isCropped = isCropped,
                showOverlay = false,
                openMultiSelectIfForeground = false
            )
        }
    }

    /** Rianalizza la stessa immagine dopo il tap sul pulsante "Riprova" nella notifica. */
    suspend fun runRetryAndWait(
        payload: RetryPayload,
        userHint: String?,
        openMultiSelectIfForeground: Boolean
    ) {
        val session = PendingCaptureSession(
            requestId = UUID.randomUUID().toString(),
            fullScreenshotPath = payload.imagePath,
            sourceContext = payload.sourceContext
        )
        runAnalysis(
            session = session,
            analysisImagePath = payload.imagePath,
            isCropped = payload.isCropped,
            showOverlay = false,
            userRetryHint = userHint,
            previousRetryTitle = payload.previousTitle,
            isRetry = true,
            openMultiSelectIfForeground = openMultiSelectIfForeground
        )
    }

    /** Rigenera un singolo elemento nella schermata di scelta multipla. */
    suspend fun regenerateCandidate(
        candidate: SelectableAiCandidate,
        imagePath: String?,
        sourceContext: SourceContext,
        isCropped: Boolean,
        userHint: String?
    ): SelectableAiCandidate? = withContext(Dispatchers.IO) {
        val bitmap = imagePath?.takeIf { it.isNotBlank() }?.let {
            runCatching { BitmapFactory.decodeFile(it) }.getOrNull()
        } ?: return@withContext null

        try {
            val baseContext = buildContextString(sourceContext, isCropped)
            val prompt = AiPromptBuilder.buildRegenerateItemContext(
                baseContext = baseContext,
                kindLabel = candidate.kind.label.lowercase(Locale.ROOT),
                previousTitle = candidate.item.title.orEmpty(),
                userHint = userHint
            )
            val outcome = analyzeWithAi(prompt = prompt, bitmap = bitmap, isCropped = isCropped)
            val response = outcome.response ?: return@withContext null
            if (!response.success) return@withContext null

            val regenerated = buildCandidates(
                aiResponse = response,
                sourceContext = sourceContext,
                savedImagePath = imagePath
            )
            regenerated.firstOrNull { it.kind == candidate.kind }
                ?: regenerated.firstOrNull()
        } catch (e: Exception) {
            Timber.e(e, "Errore rigenerazione singolo elemento")
            null
        } finally {
            bitmap.recycle()
        }
    }

    private fun launchQrScanner(accessibilityService: AitapAccessibilityService) {
        try {
            val qrIntent = Intent(context, TransparentQrActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            accessibilityService.startActivity(qrIntent)
            Timber.i("Flusso A: TransparentQrActivity avviata (invisibile)")
        } catch (e: Exception) {
            Timber.e(e, "Flusso A: errore avvio TransparentQrActivity")
        }
    }

    private fun captureAndOpenCircleSelect(
        accessibilityService: AitapAccessibilityService,
        homeDetector: HomeVsAppDetector
    ) {
        scope.launch {
            var softBitmap: Bitmap? = null
            try {
                val sourceContext = ExtractSourceContextUseCaseImpl(
                    accessibilityService = accessibilityService,
                    homeVsAppDetector = homeDetector
                ).extract()

                // Scatta lo screenshot in modo silenzioso prima dell'overlay di selezione
                val rawBitmap = CaptureScreenshotUseCaseImpl(accessibilityService).capture()
                softBitmap = rawBitmap?.let { ensureSoftwareBitmap(it) }
                val fullPath = softBitmap?.let { saveBitmapToInternalStorage(it) }

                if (fullPath == null) {
                    Timber.w("Flusso B: screenshot nullo, impossibile analizzare senza immagine")
                    postFailureNotification("Impossibile acquisire lo screenshot per l'analisi AI.")
                    return@launch
                }

                val requestId = UUID.randomUUID().toString()
                pendingCaptures[requestId] = PendingCaptureSession(
                    requestId = requestId,
                    fullScreenshotPath = fullPath,
                    sourceContext = sourceContext
                )

                val circleIntent = Intent(context, CircleSelectActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    putExtra(CircleSelectActivity.EXTRA_SCREENSHOT_PATH, fullPath)
                    putExtra(CircleSelectActivity.EXTRA_REQUEST_ID, requestId)
                }
                accessibilityService.startActivity(circleIntent)
                Timber.i("Flusso B: CircleSelectActivity aperta (requestId=%s)", requestId)
            } catch (e: Exception) {
                Timber.e(e, "Flusso B: errore acquisizione/apertura selezione")
                overlayWindowManager.hide()
            } finally {
                softBitmap?.recycle()
            }
        }
    }

    private fun buildContextString(sourceContext: SourceContext, isCropped: Boolean): String =
        buildString {
            append("App: ").append(sourceContext.appLabel ?: sourceContext.packageName ?: "Unknown")
            sourceContext.url?.let { append("\nURL: ").append(it) }
            if (isCropped) {
                append("\nNote: user circled this specific region. Focus mainly on its content.")
            }
        }

    private suspend fun runAnalysis(
        session: PendingCaptureSession,
        analysisImagePath: String?,
        isCropped: Boolean,
        showOverlay: Boolean = true,
        userRetryHint: String? = null,
        previousRetryTitle: String? = null,
        isRetry: Boolean = false,
        openMultiSelectIfForeground: Boolean = false
    ) {
        var analysisBitmap: Bitmap? = null
        try {
            if (showOverlay) {
                overlayWindowManager.show(PillolaState.Analisi)
            }
            showProgressNotification(
                when {
                    userRetryHint != null -> "Nuova analisi AI in corso…"
                    isCropped -> "Analisi AI dell'area cerchiata…"
                    else -> "Analisi AI dello schermo…"
                }
            )

            analysisBitmap = withContext(Dispatchers.IO) {
                analysisImagePath?.takeIf { it.isNotBlank() }?.let {
                    runCatching { BitmapFactory.decodeFile(it) }.getOrNull()
                }
            }
            if (analysisBitmap == null) {
                Timber.w("Analisi AI annullata: immagine non disponibile")
                overlayWindowManager.hide()
                notificationManager.cancel(PROGRESS_NOTIFICATION_ID)
                cleanupImageFiles(analysisImagePath, session.fullScreenshotPath)
                postFailureNotification("Screenshot non disponibile per l'analisi AI.")
                return
            }

            val sourceContext = session.sourceContext
            val basePrompt = buildContextString(sourceContext, isCropped)
            val prompt = if (isRetry || userRetryHint != null) {
                AiPromptBuilder.buildRetryContext(basePrompt, userRetryHint, previousRetryTitle)
            } else {
                basePrompt
            }

            // Determina il motore AI usato (solo AI: Gemini Nano, modello su file o BYOK)
            val outcome = withContext(Dispatchers.IO) {
                analyzeWithAi(
                    prompt = prompt,
                    bitmap = analysisBitmap,
                    isCropped = isCropped
                )
            }
            val aiResponse = outcome.response
            if (aiResponse == null || !aiResponse.success) {
                val reason = outcome.error
                    ?: "Nessun motore AI disponibile. Controlla l'assistente scelto nelle Impostazioni."
                Timber.w("Analisi AI non riuscita: %s", reason)
                overlayWindowManager.hide()
                notificationManager.cancel(PROGRESS_NOTIFICATION_ID)
                cleanupImageFiles(analysisImagePath, session.fullScreenshotPath)
                postFailureNotification(reason)
                return
            }
            val engineLabel = outcome.engineLabel ?: "AI"

            val savedImagePath = analysisImagePath?.takeIf { it.isNotBlank() }
                ?: session.fullScreenshotPath.takeIf { it.isNotBlank() }

            // Se abbiamo fatto un crop, eliminiamo lo screenshot completo extra per non sprecare spazio
            if (isCropped && session.fullScreenshotPath.isNotBlank() && session.fullScreenshotPath != savedImagePath) {
                runCatching { File(session.fullScreenshotPath).delete() }
            }

            val candidates = buildCandidates(
                aiResponse = aiResponse,
                sourceContext = sourceContext,
                savedImagePath = savedImagePath
            )

            overlayWindowManager.hide()
            notificationManager.cancel(PROGRESS_NOTIFICATION_ID)

            if (candidates.size > 1) {
                val selectionId = UUID.randomUUID().toString()
                val notifId = nextResultNotifId.incrementAndGet()
                val selection = PendingMultiSelection(
                    selectionId = selectionId,
                    notificationId = if (openMultiSelectIfForeground) null else notifId,
                    imagePath = savedImagePath,
                    sourceContext = sourceContext,
                    engineLabel = engineLabel,
                    isCropped = isCropped,
                    candidates = candidates
                )
                PendingMultiSelectionStore.put(selection)

                if (openMultiSelectIfForeground) {
                    val intent = Intent(context, MultiItemSelectionActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                        putExtra(MultiItemSelectionActivity.EXTRA_SELECTION_ID, selectionId)
                    }
                    runCatching { context.startActivity(intent) }
                        .onFailure {
                            Timber.w(it, "Apertura diretta scelta multipla fallita, uso notifica")
                            postMultiItemNotification(notifId, selection)
                        }
                } else {
                    postMultiItemNotification(notifId, selection)
                }
                return
            }

            val single = candidates.first()
            postResultNotification(
                pending = PendingAiAction(
                    notificationId = nextResultNotifId.incrementAndGet(),
                    item = single.item,
                    calendarTitle = single.calendarTitle,
                    calendarStartMillis = single.calendarStartMillis,
                    calendarEndMillis = single.calendarEndMillis,
                    calendarLocation = single.calendarLocation,
                    imagePath = savedImagePath,
                    sourceContext = sourceContext,
                    isCropped = isCropped
                ),
                engineLabel = engineLabel,
                isCropped = isCropped
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            notificationManager.cancel(PROGRESS_NOTIFICATION_ID)
            overlayWindowManager.hide()
            cleanupImageFiles(analysisImagePath, session.fullScreenshotPath)
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Flusso B: errore durante analisi AI")
            notificationManager.cancel(PROGRESS_NOTIFICATION_ID)
            overlayWindowManager.hide()
        } finally {
            analysisBitmap?.recycle()
            overlayWindowManager.hide()
        }
    }

    private fun buildCandidates(
        aiResponse: AiResponse,
        sourceContext: SourceContext,
        savedImagePath: String?
    ): List<SelectableAiCandidate> {
        val gson = Gson()
        val appLabel = sourceContext.appLabel ?: sourceContext.packageName ?: "Aitap"
        val now = System.currentTimeMillis()
        val calendarUseCase = CreateCalendarEventUseCaseImpl(context, AppContainer.settingsDataStore)
        val dateFmt = SimpleDateFormat("EEE d MMM · HH:mm", Locale.ITALIAN)
        val out = mutableListOf<SelectableAiCandidate>()

        val commonLinks = if (aiResponse.detectedLinks.isNotEmpty()) {
            gson.toJson(aiResponse.detectedLinks)
        } else null
        val commonTags = if (aiResponse.tags.isNotEmpty()) gson.toJson(aiResponse.tags) else null
        val commonHighlights = if (aiResponse.highlights.isNotEmpty()) {
            gson.toJson(aiResponse.highlights)
        } else null

        // 1. Eventi a calendario
        aiResponse.parsedEvents.forEach { ev ->
            val startMillis = calendarUseCase.parseIsoToMillis(ev.startIsoDateTime) ?: now
            val endMillis = ev.endIsoDateTime?.let {
                calendarUseCase.parseIsoToMillis(it)
            } ?: (startMillis + 3_600_000L)
            val detail = buildString {
                append(dateFmt.format(Date(startMillis)))
                ev.location?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
            }
            val item = MindItem(
                type = ItemType.EVENT,
                title = ev.title,
                summary = ev.notes ?: aiResponse.summary,
                highlights = commonHighlights,
                imagePath = savedImagePath,
                hasImageOnDisk = !savedImagePath.isNullOrBlank(),
                packageName = sourceContext.packageName,
                appLabel = sourceContext.appLabel,
                sourceUrl = sourceContext.url,
                detectedLinks = commonLinks,
                category = "Eventi",
                tags = commonTags,
                eventStart = startMillis,
                eventEnd = endMillis,
                location = ev.location,
                confidence = ev.confidence,
                isProcessed = true
            )
            out.add(
                SelectableAiCandidate(
                    kind = CandidateKind.EVENT,
                    item = item,
                    calendarTitle = ev.title,
                    calendarStartMillis = startMillis,
                    calendarEndMillis = endMillis,
                    calendarLocation = ev.location,
                    subtitle = ev.notes?.takeIf { it.isNotBlank() } ?: aiResponse.summary,
                    detailLine = detail
                )
            )
        }

        // 2. Promemoria azionabili
        aiResponse.allReminders.forEach { rem ->
            val planned = ReminderPlanner.plan(
                reminder = rem,
                nowMillis = now,
                fallbackTitle = rem.title.ifBlank { appLabel }
            )
            val detail = planned?.reminderAt?.let { "Avviso: ${ReminderNotifier.formatDateTime(it)}" }
            val item = MindItem(
                type = ItemType.SCREENSHOT,
                title = rem.title,
                summary = rem.reason ?: aiResponse.summary,
                highlights = commonHighlights,
                imagePath = savedImagePath,
                hasImageOnDisk = !savedImagePath.isNullOrBlank(),
                packageName = sourceContext.packageName,
                appLabel = sourceContext.appLabel,
                sourceUrl = sourceContext.url,
                detectedLinks = commonLinks,
                category = aiResponse.categorySuggested ?: "Note",
                tags = commonTags,
                reminderTitle = planned?.title ?: rem.title,
                reminderAt = planned?.reminderAt,
                reminderDueAt = planned?.dueAt,
                reminderLeadMinutes = planned?.leadMinutes,
                reminderDone = false,
                confidence = rem.confidence,
                isProcessed = true
            )
            out.add(
                SelectableAiCandidate(
                    kind = CandidateKind.REMINDER,
                    item = item,
                    subtitle = rem.reason,
                    detailLine = detail
                )
            )
        }

        // 3. Memorie / cose da ricordare (multiple se il modello le separa)
        if (aiResponse.memories.isNotEmpty()) {
            aiResponse.memories.forEach { mem ->
                val memTitle = mem.title.trim().take(70)
                val duplicatesExisting = out.any {
                    it.item.title.equals(memTitle, ignoreCase = true)
                }
                if (duplicatesExisting) return@forEach
                val item = MindItem(
                    type = ItemType.SCREENSHOT,
                    title = memTitle,
                    summary = mem.summary ?: mem.extractedKeyInfo ?: aiResponse.summary,
                    highlights = if (mem.highlights.isNotEmpty()) gson.toJson(mem.highlights) else commonHighlights,
                    imagePath = savedImagePath,
                    hasImageOnDisk = !savedImagePath.isNullOrBlank(),
                    packageName = sourceContext.packageName,
                    appLabel = sourceContext.appLabel,
                    sourceUrl = sourceContext.url,
                    detectedLinks = commonLinks,
                    category = mem.categorySuggested ?: aiResponse.categorySuggested ?: "Note",
                    tags = if (mem.tags.isNotEmpty()) gson.toJson(mem.tags) else commonTags,
                    isProcessed = true
                )
                out.add(
                    SelectableAiCandidate(
                        kind = CandidateKind.MEMORY,
                        item = item,
                        subtitle = item.summary,
                        detailLine = item.category
                    )
                )
            }
        }

        // Fallback garantito: se non ci sono eventi, promemoria o memorie esplicite
        if (out.isEmpty()) {
            val smartTitle = aiResponse.extractedKeyInfo
                ?.lineSequence()
                ?.firstOrNull { it.isNotBlank() }
                ?.take(70)
                ?: appLabel
            val richSummary = aiResponse.summary?.takeIf { it.isNotBlank() }
                ?: aiResponse.highlights.takeIf { it.isNotEmpty() }
                    ?.joinToString(" · ")?.take(240)
                ?: sourceContext.url
            val item = MindItem(
                type = ItemType.SCREENSHOT,
                title = smartTitle,
                summary = richSummary,
                highlights = commonHighlights,
                imagePath = savedImagePath,
                hasImageOnDisk = !savedImagePath.isNullOrBlank(),
                packageName = sourceContext.packageName,
                appLabel = sourceContext.appLabel,
                sourceUrl = sourceContext.url,
                detectedLinks = commonLinks,
                category = aiResponse.categorySuggested ?: "Note",
                tags = commonTags,
                isProcessed = true
            )
            out.add(
                SelectableAiCandidate(
                    kind = CandidateKind.MEMORY,
                    item = item,
                    subtitle = richSummary,
                    detailLine = item.category
                )
            )
        }

        return out
    }

    private data class AiCallOutcome(
        val engineLabel: String? = null,
        val response: AiResponse? = null,
        val error: String? = null
    )

    private suspend fun analyzeWithAi(
        prompt: String,
        bitmap: Bitmap,
        isCropped: Boolean
    ): AiCallOutcome {
        val request = AiRequest(
            prompt = prompt,
            imageBitmap = bitmap,
            feature = if (isCropped) "Ri-cerchia" else "Acquisizione schermo"
        )
        // Rispetta la modalità scelta nella guida: Nano, modello su file, LLM locale, API o Solo QR.
        val backends = AppContainer.activeBackends()
        if (backends.isEmpty()) {
            Timber.w("Analisi AI non eseguita: modalità Solo QR o motore non configurato")
            return AiCallOutcome(
                error = "Nessun motore AI configurato per la modalità selezionata. Apri le Impostazioni."
            )
        }
        val byokConfig = runCatching { AppContainer.byokApiEngine.getConfig() }.getOrNull()
        val errors = mutableListOf<String>()

        for (backend in backends) {
            when (backend) {
                AiBackend.GEMINI_NANO -> {
                    val status = AppContainer.geminiNanoEngine.checkStatusReport()
                    if (!status.available) {
                        errors.add("Gemini Nano: ${status.detail}")
                        continue
                    }
                    val nanoRes = AiUsageTracker.track(AiUsageTracker.ENGINE_GEMINI_NANO, request) {
                        AppContainer.geminiNanoEngine.analyze(request)
                    }
                    if (nanoRes.success) return AiCallOutcome("Gemini Nano", nanoRes)
                    val err = nanoRes.error ?: "errore sconosciuto"
                    Timber.w("GeminiNanoEngine fallito: %s", err)
                    errors.add("Gemini Nano: $err")
                }
                AiBackend.LOCAL_MODEL_FILE -> {
                    val status = AppContainer.liteRtLmEngine.checkStatusReport()
                    if (!status.available) {
                        errors.add("Modello su file: ${status.detail}")
                        continue
                    }
                    val localRes = AiUsageTracker.track(AiUsageTracker.ENGINE_LOCAL_MODEL, request) {
                        AppContainer.liteRtLmEngine.analyze(request)
                    }
                    if (localRes.success) return AiCallOutcome("Modello locale", localRes)
                    val err = localRes.error ?: "errore sconosciuto"
                    Timber.w("LiteRtLmEngine fallito: %s", err)
                    errors.add("Modello su file: $err")
                }
                AiBackend.LOCAL_LLM, AiBackend.CLOUD_API -> {
                    val matchesBackend = when (backend) {
                        AiBackend.LOCAL_LLM -> byokConfig?.provider == "local"
                        AiBackend.CLOUD_API -> byokConfig?.provider != "local"
                        else -> true
                    }
                    if (!matchesBackend || !AppContainer.byokApiEngine.isAvailable()) continue
                    val byokRes = AiUsageTracker.track(AiUsageTracker.ENGINE_BYOK, request) {
                        AppContainer.byokApiEngine.analyze(request)
                    }
                    if (byokRes.success) {
                        val label = if (byokConfig?.provider == "local") "AI locale (rete)" else "AI via API"
                        return AiCallOutcome(label, byokRes)
                    }
                    val err = byokRes.error ?: "errore sconosciuto"
                    Timber.w("ByokApiEngine fallito: %s", err)
                    errors.add("BYOK: $err")
                }
            }
        }
        return AiCallOutcome(
            error = errors.joinToString("\n").ifBlank {
                "Nessun motore AI disponibile. Controlla l'assistente scelto nelle Impostazioni."
            }
        )
    }

    private fun cleanupImageFiles(analysisImagePath: String?, fullScreenshotPath: String) {
        listOfNotNull(analysisImagePath, fullScreenshotPath)
            .filter { it.isNotBlank() }
            .distinct()
            .forEach { path -> runCatching { File(path).delete() } }
    }

    private fun showProgressNotification(text: String) {
        val notification = NotificationCompat.Builder(context, AI_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Aitap")
            .setContentText(text)
            .setOngoing(true)
            .setProgress(0, 0, true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        notificationManager.notify(PROGRESS_NOTIFICATION_ID, notification)
    }

    private fun postFailureNotification(message: String) {
        val notification = NotificationCompat.Builder(context, AI_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Analisi non riuscita")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        notificationManager.notify(nextResultNotifId.incrementAndGet(), notification)
    }

    private fun buildRetryAction(notifId: Int, multiSelectionId: String? = null): NotificationCompat.Action {
        val retryIntent = Intent(context, AiActionReceiver::class.java).apply {
            action = AiActionReceiver.ACTION_RETRY
            putExtra(AiActionReceiver.EXTRA_NOTIFICATION_ID, notifId)
            if (multiSelectionId != null) {
                putExtra(AiActionReceiver.EXTRA_MULTI_SELECTION_ID, multiSelectionId)
            }
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val retryPending = PendingIntent.getBroadcast(
            context,
            notifId * 3 + 2,
            retryIntent,
            flags
        )
        val remoteInput = RemoteInput.Builder(AiActionReceiver.REMOTE_INPUT_RETRY_HINT)
            .setLabel("Cosa vuoi estrarre? (vuoto = rileggi meglio)")
            .build()
        return NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_rotate,
            "Riprova",
            retryPending
        )
            .addRemoteInput(remoteInput)
            .setAllowGeneratedReplies(false)
            .build()
    }

    private fun postMultiItemNotification(
        notifId: Int,
        selection: PendingMultiSelection
    ) {
        val openIntent = Intent(context, MultiItemSelectionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            putExtra(MultiItemSelectionActivity.EXTRA_SELECTION_ID, selection.selectionId)
        }
        val openPending = PendingIntent.getActivity(
            context,
            notifId * 3,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = Intent(context, AiActionReceiver::class.java).apply {
            action = AiActionReceiver.ACTION_DISMISS
            putExtra(AiActionReceiver.EXTRA_NOTIFICATION_ID, notifId)
            putExtra(AiActionReceiver.EXTRA_MULTI_SELECTION_ID, selection.selectionId)
        }
        val dismissPending = PendingIntent.getBroadcast(
            context,
            notifId * 3 + 1,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val previewLines = selection.candidates.joinToString("\n") { c ->
            "• [${c.kind.label}] ${c.item.title.orEmpty().take(60)}"
        }
        val body = buildString {
            append(previewLines)
            if (selection.isCropped) append("\nArea cerchiata")
        }

        val notification = NotificationCompat.Builder(context, AI_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Trovati ${selection.candidates.size} elementi")
            .setContentText("Tocca per scegliere o modificare cosa salvare")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openPending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(false)
            .addAction(0, "Scegli", openPending)
            .addAction(buildRetryAction(notifId, selection.selectionId))
            .addAction(0, "No", dismissPending)
            .build()

        notificationManager.notify(notifId, notification)
    }

    private fun postResultNotification(
        pending: PendingAiAction,
        engineLabel: String,
        isCropped: Boolean
    ) {
        PendingAiActionStore.put(pending)
        val notifId = pending.notificationId

        val acceptIntent = Intent(context, AiActionReceiver::class.java).apply {
            action = AiActionReceiver.ACTION_ACCEPT
            putExtra(AiActionReceiver.EXTRA_NOTIFICATION_ID, notifId)
        }
        val acceptPending = PendingIntent.getBroadcast(
            context,
            notifId * 4,
            acceptIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val editIntent = Intent(context, EditAiResultActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            putExtra(AiActionReceiver.EXTRA_NOTIFICATION_ID, notifId)
        }
        val editPending = PendingIntent.getActivity(
            context,
            notifId * 4 + 2,
            editIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dismissIntent = Intent(context, AiActionReceiver::class.java).apply {
            action = AiActionReceiver.ACTION_DISMISS
            putExtra(AiActionReceiver.EXTRA_NOTIFICATION_ID, notifId)
        }
        val dismissPending = PendingIntent.getBroadcast(
            context,
            notifId * 4 + 1,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isEvent = pending.calendarTitle != null
        val title: String
        val body: String
        val addLabel: String

        if (isEvent) {
            val dateFmt = SimpleDateFormat("EEEE d MMM yyyy", Locale.ITALIAN)
            val timeFmt = SimpleDateFormat("HH:mm", Locale.ITALIAN)
            val startDate = Date(pending.calendarStartMillis!!)
            val endDate = Date(pending.calendarEndMillis ?: (pending.calendarStartMillis + 3600_000L))

            title = pending.calendarTitle
            body = buildString {
                append(dateFmt.format(startDate).replaceFirstChar { it.titlecase(Locale.ITALIAN) })
                append(" · ").append(timeFmt.format(startDate)).append(" - ").append(timeFmt.format(endDate))
                pending.calendarLocation?.takeIf { it.isNotBlank() }?.let {
                    append("\nLuogo: ").append(it)
                }
                if (isCropped) append("\nArea cerchiata")
            }
            addLabel = "Salva in calendario"
        } else {
            val cat = pending.item.category ?: "Note"
            val itemTitle = pending.item.title?.takeIf { it.isNotBlank() }
                ?: pending.item.appLabel
                ?: "Contenuto"
            title = "$itemTitle · $cat"
            body = buildString {
                val mainSummary = pending.item.summary?.takeIf { it.isNotBlank() }
                if (mainSummary != null) {
                    append(mainSummary.take(260))
                } else {
                    append("Contenuto acquisito da ").append(pending.item.appLabel ?: "Schermo")
                }
                pending.item.sourceUrl?.takeIf { it.isNotBlank() }?.let {
                    append("\nLink: ").append(it.take(80))
                }
                pending.item.reminderTitle?.takeIf { it.isNotBlank() }?.let { reminderTitle ->
                    append("\nPromemoria: ").append(reminderTitle.take(70))
                    pending.item.reminderAt?.let { remindAt ->
                        append(" (").append(ReminderNotifier.formatDateTime(remindAt)).append(")")
                    }
                }
                if (isCropped) append("\nArea cerchiata")
            }
            addLabel = "Salva"
        }

        val notification = NotificationCompat.Builder(context, AI_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body.lineSequence().firstOrNull() ?: body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(editPending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(false)
            .addAction(0, addLabel, acceptPending)
            .addAction(0, "Modifica", editPending)
            .addAction(0, "No", dismissPending)
            .build()

        notificationManager.notify(notifId, notification)
    }

    private fun ensureSoftwareBitmap(bitmap: Bitmap): Bitmap {
        return if (bitmap.config == Bitmap.Config.HARDWARE) {
            val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            bitmap.recycle()
            copy
        } else {
            bitmap
        }
    }

    private suspend fun saveBitmapToInternalStorage(bitmap: Bitmap): String? =
        withContext(Dispatchers.IO) {
            try {
                val dir = File(context.filesDir, "screenshots").apply { mkdirs() }
                val outFile = File(dir, "${UUID.randomUUID()}.png")
                FileOutputStream(outFile).use { fos ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 90, fos)
                }
                outFile.absolutePath
            } catch (e: Exception) {
                Timber.e(e, "Errore salvataggio screenshot")
                null
            }
        }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val aiChannel = NotificationChannel(
                AI_CHANNEL_ID,
                AI_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifiche con pulsanti Aggiungi / No dopo l'analisi AI"
            }
            notificationManager.createNotificationChannel(aiChannel)
        }
    }
}
