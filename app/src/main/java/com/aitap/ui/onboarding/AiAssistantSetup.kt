package com.aitap.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import com.aitap.ai.engine.LocalModelFile
import com.aitap.ai.engine.LocalModelManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aitap.data.datastore.SettingsDataStore
import com.aitap.di.AppContainer
import com.aitap.ui.theme.AitapLogo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Schermata finale della guida (e riutilizzata dalle Impostazioni) in cui
 * l'utente sceglie come deve lavorare l'assistente AI di Aitap:
 *
 * 1. Gemini Nano on-device, se disponibile sul dispositivo
 * 2. LLM locale via server compatibile OpenAI (Ollama, LM Studio, ...)
 * 3. LLM via API cloud (Gemini, OpenAI, Anthropic o endpoint personalizzato)
 * 4. Solo QR/barcode, senza alcuna AI (sempre disponibile)
 *
 * Al termine salva la modalità in [SettingsDataStore.aiMode], l'eventuale
 * configurazione BYOK cifrata e, se [onboarding] è true, marca la guida come
 * completata.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiAssistantSetupScreen(
    onboarding: Boolean,
    onBack: () -> Unit,
    onCompleted: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = AppContainer.settingsDataStore
    val byok = AppContainer.byokApiEngine

    BackHandler(onBack = onBack)

    var initialized by rememberSaveable { mutableStateOf(false) }
    var selectedMode by rememberSaveable { mutableStateOf(SettingsDataStore.AI_MODE_QR_ONLY) }
    var geminiAvailable by remember { mutableStateOf<Boolean?>(null) }
    var geminiDetail by remember { mutableStateOf<String?>(null) }

    // Campi modello AI su file (.litertlm)
    var localModelFiles by remember { mutableStateOf<List<LocalModelFile>>(emptyList()) }
    var selectedLocalModelPath by rememberSaveable { mutableStateOf("") }
    var localModelBackend by rememberSaveable { mutableStateOf("auto") }
    var isImportingModel by remember { mutableStateOf(false) }
    var importProgress by remember { mutableStateOf<Float?>(null) }
    var importStatusText by remember { mutableStateOf<String?>(null) }
    val modelsFolderDisplay = remember { LocalModelManager.displayFolderPath(context) }

    // Campi LLM locale (rete)
    var localEndpoint by rememberSaveable { mutableStateOf("") }
    var localModel by rememberSaveable { mutableStateOf("llama3.2-vision") }
    var localApiKey by rememberSaveable { mutableStateOf("") }

    // Campi LLM via API
    var provider by rememberSaveable { mutableStateOf("gemini") }
    var apiKey by rememberSaveable { mutableStateOf("") }
    var apiEndpoint by rememberSaveable { mutableStateOf("") }
    var apiModel by rememberSaveable { mutableStateOf("") }

    var errorMessage by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun refreshLocalModels() {
        scope.launch {
            val found = LocalModelManager.listModels(context)
            localModelFiles = found
            if (selectedLocalModelPath.isBlank() || found.none { it.path == selectedLocalModelPath }) {
                selectedLocalModelPath = found.firstOrNull()?.path.orEmpty()
            }
        }
    }

    val modelPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        errorMessage = null
        isImportingModel = true
        importProgress = null
        importStatusText = "Copia del modello in corso…"
        scope.launch {
            val result = LocalModelManager.importFromUri(context, uri) { copied, total ->
                val pct = if (total > 0L) (copied.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
                importProgress = pct
                importStatusText = if (total > 0L) {
                    "Copia: ${LocalModelManager.formatSize(copied)} / ${LocalModelManager.formatSize(total)}"
                } else {
                    "Copia: ${LocalModelManager.formatSize(copied)}"
                }
            }
            isImportingModel = false
            importProgress = null
            result.onSuccess { imported ->
                importStatusText = "Importato: ${imported.name} (${imported.sizeLabel})"
                selectedLocalModelPath = imported.path
                settings.setLocalModelPath(imported.path)
                AppContainer.liteRtLmEngine.release()
                localModelFiles = LocalModelManager.listModels(context)
                selectedMode = SettingsDataStore.AI_MODE_LOCAL_FILE
            }.onFailure { e ->
                importStatusText = null
                errorMessage = e.message ?: "Impossibile importare il modello selezionato."
            }
        }
    }

    LaunchedEffect(Unit) {
        val config = runCatching { byok.getConfig() }.getOrNull()
        val nanoReport = runCatching { AppContainer.geminiNanoEngine.checkStatusReport() }.getOrNull()
        val available = nanoReport?.available ?: false
        geminiAvailable = available
        geminiDetail = nanoReport?.detail

        val foundModels = runCatching { LocalModelManager.listModels(context) }.getOrDefault(emptyList())
        localModelFiles = foundModels
        val storedModelPath = runCatching { settings.localModelPath.first() }.getOrNull().orEmpty()
        selectedLocalModelPath = storedModelPath.takeIf { path -> foundModels.any { it.path == path } }
            ?: foundModels.firstOrNull()?.path.orEmpty()
        localModelBackend = runCatching { settings.localModelBackend.first() }.getOrDefault("auto")

        val storedMode = runCatching { settings.aiMode.first() }
            .getOrDefault(SettingsDataStore.AI_MODE_AUTO)

        selectedMode = when (storedMode) {
            SettingsDataStore.AI_MODE_NANO ->
                if (available) SettingsDataStore.AI_MODE_NANO else SettingsDataStore.AI_MODE_QR_ONLY
            SettingsDataStore.AI_MODE_LOCAL_FILE -> SettingsDataStore.AI_MODE_LOCAL_FILE
            SettingsDataStore.AI_MODE_LOCAL -> SettingsDataStore.AI_MODE_LOCAL
            SettingsDataStore.AI_MODE_API -> SettingsDataStore.AI_MODE_API
            SettingsDataStore.AI_MODE_QR_ONLY -> SettingsDataStore.AI_MODE_QR_ONLY
            else -> when {
                available -> SettingsDataStore.AI_MODE_NANO
                foundModels.isNotEmpty() -> SettingsDataStore.AI_MODE_LOCAL_FILE
                config?.provider == "local" && !config.customEndpoint.isNullOrBlank() ->
                    SettingsDataStore.AI_MODE_LOCAL
                config != null && config.provider != "local" && config.apiKey.isNotBlank() ->
                    SettingsDataStore.AI_MODE_API
                else -> SettingsDataStore.AI_MODE_QR_ONLY
            }
        }

        if (config != null) {
            if (config.provider == "local") {
                localEndpoint = config.customEndpoint.orEmpty()
                localModel = config.model.orEmpty().ifBlank { "llama3.2-vision" }
                localApiKey = config.apiKey
            } else {
                provider = config.provider.takeIf { it in setOf("gemini", "openai", "anthropic", "custom") }
                    ?: "gemini"
                apiKey = config.apiKey
                apiModel = config.model.orEmpty()
                if (provider == "custom") apiEndpoint = config.customEndpoint.orEmpty()
            }
        }
        initialized = true
    }

    fun submit() {
        errorMessage = null
        when (selectedMode) {
            SettingsDataStore.AI_MODE_NANO -> {
                if (geminiAvailable != true) {
                    errorMessage = geminiDetail ?: "Gemini Nano non è disponibile su questo dispositivo. Scegli un'altra opzione."
                    return
                }
            }
            SettingsDataStore.AI_MODE_LOCAL_FILE -> {
                if (isImportingModel) {
                    errorMessage = "Attendi la fine dell'importazione del modello."
                    return
                }
                if (selectedLocalModelPath.isBlank() || localModelFiles.none { it.path == selectedLocalModelPath }) {
                    errorMessage = "Importa un file .litertlm oppure copialo in $modelsFolderDisplay e premi Aggiorna."
                    return
                }
            }
            SettingsDataStore.AI_MODE_LOCAL -> {
                val endpoint = localEndpoint.trim()
                if (endpoint.isBlank()) {
                    errorMessage = "Inserisci l'indirizzo del server locale (es. http://192.168.1.10:11434/v1/chat/completions)."
                    return
                }
                if (!endpoint.startsWith("http://") && !endpoint.startsWith("https://")) {
                    errorMessage = "L'indirizzo del server locale deve iniziare con http:// o https://."
                    return
                }
                if (localModel.isBlank()) {
                    errorMessage = "Indica il nome del modello locale (es. llama3.2)."
                    return
                }
            }
            SettingsDataStore.AI_MODE_API -> {
                if (apiKey.isBlank()) {
                    errorMessage = "Inserisci la chiave API del provider scelto."
                    return
                }
                if (provider == "custom") {
                    val endpoint = apiEndpoint.trim()
                    if (endpoint.isBlank()) {
                        errorMessage = "Inserisci l'URL dell'endpoint personalizzato."
                        return
                    }
                    if (!endpoint.startsWith("http://") && !endpoint.startsWith("https://")) {
                        errorMessage = "L'URL dell'endpoint deve iniziare con http:// o https://."
                        return
                    }
                }
            }
            SettingsDataStore.AI_MODE_QR_ONLY -> Unit
            else -> Unit
        }

        saving = true
        scope.launch {
            try {
                when (selectedMode) {
                    SettingsDataStore.AI_MODE_LOCAL_FILE -> {
                        settings.setLocalModelPath(selectedLocalModelPath.takeIf { it.isNotBlank() })
                        settings.setLocalModelBackend(localModelBackend)
                        AppContainer.liteRtLmEngine.release()
                    }
                    SettingsDataStore.AI_MODE_LOCAL -> byok.saveConfig(
                        provider = "local",
                        apiKey = localApiKey.trim(),
                        customEndpoint = localEndpoint.trim(),
                        model = localModel.trim()
                    )
                    SettingsDataStore.AI_MODE_API -> byok.saveConfig(
                        provider = provider,
                        apiKey = apiKey.trim(),
                        customEndpoint = if (provider == "custom") apiEndpoint.trim() else null,
                        model = apiModel.trim().takeIf { it.isNotEmpty() }
                    )
                    else -> Unit
                }
                settings.setAiMode(selectedMode)
                if (onboarding) settings.setOnboardingCompleted(true)
                saving = false
                onCompleted()
            } catch (e: Exception) {
                saving = false
                errorMessage = "Non è stato possibile salvare la configurazione: ${e.message ?: "errore sconosciuto"}"
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.surface)
    ) {
        // Sfondo ambientale espresso: due aloni tonali molto tenui.
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                color = cs.primary.copy(alpha = 0.08f),
                radius = size.width * 0.55f,
                center = Offset(size.width * 0.92f, size.height * 0.04f)
            )
            drawCircle(
                color = cs.tertiary.copy(alpha = 0.07f),
                radius = size.width * 0.45f,
                center = Offset(size.width * 0.05f, size.height * 0.62f)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // Barra superiore con titolo e icona del passaggio.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowBack,
                        contentDescription = "Indietro",
                        tint = cs.onSurface
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (onboarding) "ULTIMO PASSO" else "ASSISTENTE AI",
                        style = MaterialTheme.typography.labelMedium.copy(
                            letterSpacing = 1.4.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = cs.primary
                    )
                    Text(
                        text = "Scegli l'assistente",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = cs.onSurface
                    )
                }
                AitapLogo(size = 38.dp, shadowElevation = 2.dp)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
            ) {
                Spacer(modifier = Modifier.height(8.dp))

                // Emblema espresso: i quattro modi di lavorare di Aitap.
                AssistantChoiceEmblem(selectedMode = selectedMode)
                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "Come vuoi che lavori Aitap?",
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 30.sp,
                        lineHeight = 35.sp
                    ),
                    color = cs.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Scegli un motore AI per riassunti, eventi e promemoria, oppure usa Aitap solo per QR e codici a barre. Potrai cambiare idea dalle Impostazioni.",
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = cs.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(18.dp))

                // 1. Gemini Nano
                AiOptionCard(
                    selected = selectedMode == SettingsDataStore.AI_MODE_NANO,
                    enabled = geminiAvailable == true,
                    onClick = {
                        selectedMode = SettingsDataStore.AI_MODE_NANO
                        errorMessage = null
                    },
                    icon = Icons.Rounded.AutoAwesome,
                    title = "Gemini Nano",
                    tagline = "Sul dispositivo, senza costi",
                    description = when (geminiAvailable) {
                        null -> "Verifico se Gemini Nano è disponibile su questo dispositivo…"
                        true -> geminiDetail ?: "Elabora screenshot e testi direttamente sul telefono con AICore. Nessuna chiave, nessun account, nessun costo."
                        false -> geminiDetail ?: "Non disponibile su questo dispositivo. Puoi usare un modello su file, un server locale o un'API."
                    },
                    statusText = when (geminiAvailable) {
                        null -> "Verifica…"
                        true -> "Disponibile"
                        false -> "Non disponibile"
                    },
                    statusAvailable = geminiAvailable == true,
                    statusChecking = geminiAvailable == null,
                    badgeContainer = cs.primaryContainer,
                    badgeColor = cs.onPrimaryContainer
                )

                Spacer(modifier = Modifier.height(12.dp))

                // 2. Modello AI offline su file (.litertlm)
                AiOptionCard(
                    selected = selectedMode == SettingsDataStore.AI_MODE_LOCAL_FILE,
                    onClick = {
                        selectedMode = SettingsDataStore.AI_MODE_LOCAL_FILE
                        errorMessage = null
                        refreshLocalModels()
                    },
                    icon = Icons.Rounded.FolderOpen,
                    title = "Modello su file (offline)",
                    tagline = "Carica un .litertlm da una cartella del telefono",
                    description = "Esegue in locale un modello LiteRT-LM (es. Gemma 3n / Gemma 4 multimodale) senza internet e senza AICore.",
                    statusText = if (localModelFiles.isNotEmpty()) "${localModelFiles.size} trovati" else null,
                    statusAvailable = localModelFiles.isNotEmpty(),
                    badgeContainer = cs.primaryContainer,
                    badgeColor = cs.onPrimaryContainer
                )
                AnimatedVisibility(
                    visible = selectedMode == SettingsDataStore.AI_MODE_LOCAL_FILE,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    LocalModelFileConfigCard(
                        folderPath = modelsFolderDisplay,
                        models = localModelFiles,
                        selectedPath = selectedLocalModelPath,
                        onSelectPath = {
                            selectedLocalModelPath = it
                            errorMessage = null
                        },
                        onDeleteModel = { file ->
                            scope.launch {
                                AppContainer.liteRtLmEngine.release()
                                LocalModelManager.deleteManagedModel(context, file.path)
                                val updated = LocalModelManager.listModels(context)
                                localModelFiles = updated
                                if (selectedLocalModelPath == file.path) {
                                    selectedLocalModelPath = updated.firstOrNull()?.path.orEmpty()
                                    settings.setLocalModelPath(selectedLocalModelPath.takeIf { it.isNotBlank() })
                                }
                            }
                        },
                        backend = localModelBackend,
                        onBackendChange = { localModelBackend = it },
                        isImporting = isImportingModel,
                        importProgress = importProgress,
                        importStatusText = importStatusText,
                        onPickFile = {
                            modelPickerLauncher.launch(arrayOf("*/*"))
                        },
                        onRefresh = { refreshLocalModels() }
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 3. LLM locale (rete)
                AiOptionCard(
                    selected = selectedMode == SettingsDataStore.AI_MODE_LOCAL,
                    onClick = {
                        selectedMode = SettingsDataStore.AI_MODE_LOCAL
                        errorMessage = null
                    },
                    icon = Icons.Rounded.Memory,
                    title = "LLM locale",
                    tagline = "Sulla tua rete, compatibile OpenAI",
                    description = "Collega un modello in esecuzione su computer o server (Ollama, LM Studio, llama.cpp). I contenuti restano nella tua rete locale.",
                    badgeContainer = cs.secondaryContainer,
                    badgeColor = cs.onSecondaryContainer
                )
                AnimatedVisibility(
                    visible = selectedMode == SettingsDataStore.AI_MODE_LOCAL,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    LocalLlmConfigCard(
                        endpoint = localEndpoint,
                        onEndpointChange = { localEndpoint = it; errorMessage = null },
                        model = localModel,
                        onModelChange = { localModel = it; errorMessage = null },
                        apiKey = localApiKey,
                        onApiKeyChange = { localApiKey = it }
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 3. LLM via API
                AiOptionCard(
                    selected = selectedMode == SettingsDataStore.AI_MODE_API,
                    onClick = {
                        selectedMode = SettingsDataStore.AI_MODE_API
                        errorMessage = null
                    },
                    icon = Icons.Rounded.Cloud,
                    title = "LLM via API",
                    tagline = "Gemini, OpenAI, Anthropic o endpoint custom",
                    description = "Usa la tua chiave API per elaborare i contenuti nel cloud. La chiave viene cifrata sul dispositivo con Android Keystore.",
                    badgeContainer = cs.tertiaryContainer,
                    badgeColor = cs.onTertiaryContainer
                )
                AnimatedVisibility(
                    visible = selectedMode == SettingsDataStore.AI_MODE_API,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    ApiProviderConfigCard(
                        provider = provider,
                        onProviderChange = { provider = it; errorMessage = null },
                        apiKey = apiKey,
                        onApiKeyChange = { apiKey = it; errorMessage = null },
                        endpoint = apiEndpoint,
                        onEndpointChange = { apiEndpoint = it; errorMessage = null },
                        model = apiModel,
                        onModelChange = { apiModel = it }
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 4. Solo QR / barcode (sempre disponibile)
                AiOptionCard(
                    selected = selectedMode == SettingsDataStore.AI_MODE_QR_ONLY,
                    onClick = {
                        selectedMode = SettingsDataStore.AI_MODE_QR_ONLY
                        errorMessage = null
                    },
                    icon = Icons.Rounded.QrCodeScanner,
                    title = "Solo QR e barcode",
                    tagline = "Nessuna AI, solo scansione",
                    description = "Il doppio tap apre subito lo scanner di QR e codici a barre. Niente analisi AI, notifiche di riepilogo o promemoria automatici: il Mind Space resta per note e raccolte.",
                    badgeContainer = cs.surfaceContainerHighest,
                    badgeColor = cs.onSurfaceVariant
                )

                AnimatedVisibility(visible = errorMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cs.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = cs.onErrorContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                color = cs.onErrorContainer
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = "Le chiavi API sono custodite nel Keystore di Android. Per i motori via rete Aitap usa la connessione a Internet del telefono.",
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = cs.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(20.dp))
            }

            // Barra inferiore con CTA principale.
            Surface(
                color = cs.surface,
                tonalElevation = 2.dp,
                shadowElevation = 10.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Button(
                        onClick = { submit() },
                        enabled = initialized && !saving,
                        shape = RoundedCornerShape(22.dp),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = cs.primary,
                            contentColor = cs.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                    ) {
                        if (saving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = cs.onPrimary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Salvataggio…",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                        } else {
                            Text(
                                text = if (onboarding) "Inizia con Aitap" else "Salva assistente",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Rounded.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Piccolo emblema decorativo con i quattro assistenti: quello selezionato
 * cresce e si colora di primario.
 */
@Composable
private fun AssistantChoiceEmblem(selectedMode: String) {
    val cs = MaterialTheme.colorScheme
    val items = listOf(
        Triple(SettingsDataStore.AI_MODE_NANO, Icons.Rounded.AutoAwesome, cs.primaryContainer to cs.onPrimaryContainer),
        Triple(SettingsDataStore.AI_MODE_LOCAL_FILE, Icons.Rounded.FolderOpen, cs.primaryContainer to cs.onPrimaryContainer),
        Triple(SettingsDataStore.AI_MODE_LOCAL, Icons.Rounded.Memory, cs.secondaryContainer to cs.onSecondaryContainer),
        Triple(SettingsDataStore.AI_MODE_API, Icons.Rounded.Cloud, cs.tertiaryContainer to cs.onTertiaryContainer),
        Triple(SettingsDataStore.AI_MODE_QR_ONLY, Icons.Rounded.QrCodeScanner, cs.surfaceContainerHighest to cs.onSurfaceVariant)
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(78.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val y = size.height / 2f
            val startX = size.width * 0.24f
            val endX = size.width * 0.76f
            // Linea tratteggiata che unisce i quattro nodi.
            val dash = 6.dp.toPx()
            var x = startX
            while (x < endX) {
                drawLine(
                    color = cs.outlineVariant,
                    start = Offset(x, y),
                    end = Offset((x + dash).coerceAtMost(endX), y),
                    strokeWidth = 2.dp.toPx()
                )
                x += dash * 2
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (mode, icon, colors) ->
                val selected = selectedMode == mode
                val size by animateDpAsState(if (selected) 56.dp else 42.dp, label = "emblem_size")
                val shape = RoundedCornerShape(if (selected) 22.dp else 16.dp)
                Box(
                    modifier = Modifier
                        .size(size)
                        .shadow(if (selected) 8.dp else 0.dp, shape, clip = false)
                        .clip(shape)
                        .background(if (selected) cs.primary else colors.first)
                        .then(
                            if (selected) Modifier.border(2.dp, cs.onPrimary.copy(alpha = 0.35f), shape)
                            else Modifier
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) cs.onPrimary else colors.second,
                        modifier = Modifier.size(if (selected) 28.dp else 22.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AiOptionCard(
    selected: Boolean,
    onClick: () -> Unit,
    icon: ImageVector,
    title: String,
    tagline: String,
    description: String,
    badgeContainer: Color,
    badgeColor: Color,
    enabled: Boolean = true,
    statusText: String? = null,
    statusAvailable: Boolean = true,
    statusChecking: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(26.dp)
    val container by animateColorAsState(
        targetValue = when {
            selected -> cs.primaryContainer.copy(alpha = 0.6f)
            else -> cs.surfaceContainerLow
        },
        label = "option_container"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.7f),
        label = "option_border"
    )
    val contentAlpha = if (enabled) 1f else 0.55f

    Surface(
        shape = shape,
        color = container,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(if (selected) 2.dp else 1.dp, borderColor, shape)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(badgeContainer.copy(alpha = if (enabled) 1f else 0.5f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = badgeColor.copy(alpha = contentAlpha),
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = cs.onSurface.copy(alpha = contentAlpha),
                        modifier = Modifier.weight(1f)
                    )
                    if (statusText != null) {
                        val pillBg: Color
                        val pillFg: Color
                        when {
                            statusChecking -> {
                                pillBg = cs.surfaceContainerHighest
                                pillFg = cs.onSurfaceVariant
                            }
                            statusAvailable -> {
                                pillBg = cs.primary
                                pillFg = cs.onPrimary
                            }
                            else -> {
                                pillBg = cs.errorContainer
                                pillFg = cs.onErrorContainer
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(pillBg)
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = pillFg
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = tagline,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = (if (selected) cs.primary else cs.onSurfaceVariant).copy(alpha = contentAlpha)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = cs.onSurfaceVariant.copy(alpha = contentAlpha)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            // Indicatore di selezione disegnato a mano: cerchio + spunta.
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (selected) cs.primary else Color.Transparent)
                    .border(
                        width = 2.dp,
                        color = if (selected) cs.primary else cs.outline.copy(alpha = if (enabled) 1f else 0.4f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selezionato",
                        tint = cs.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalModelFileConfigCard(
    folderPath: String,
    models: List<LocalModelFile>,
    selectedPath: String,
    onSelectPath: (String) -> Unit,
    onDeleteModel: (LocalModelFile) -> Unit,
    backend: String,
    onBackendChange: (String) -> Unit,
    isImporting: Boolean,
    importProgress: Float?,
    importStatusText: String?,
    onPickFile: () -> Unit,
    onRefresh: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(cs.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        tint = cs.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Cartella modelli sul telefono",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = cs.onSurface
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Copia un file .litertlm (es. Gemma 3n / Gemma 4 multimodale) in:\n$folderPath\noppure importalo direttamente da Download o da un'altra cartella.",
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = cs.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onPickFile,
                    enabled = !isImporting,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Importa .litertlm", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onRefresh,
                    enabled = !isImporting,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Aggiorna cartella",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (isImporting || !importStatusText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                if (isImporting) {
                    if (importProgress != null) {
                        LinearProgressIndicator(
                            progress = { importProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
                Text(
                    text = importStatusText.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.primary
                )
            }

            if (models.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Modelli trovati",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = cs.onSurface
                )
                Spacer(modifier = Modifier.height(6.dp))
                models.forEach { file ->
                    val isSelected = file.path == selectedPath
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) cs.primaryContainer.copy(alpha = 0.65f) else cs.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectPath(file.path) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = cs.onSurface
                                )
                                Text(
                                    text = file.sizeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = cs.onSurfaceVariant
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selezionato",
                                    tint = cs.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            if (file.isManaged) {
                                IconButton(
                                    onClick = { onDeleteModel(file) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Elimina modello",
                                        tint = cs.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Accelerazione hardware",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = cs.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                listOf("auto" to "Auto (GPU/CPU)", "gpu" to "Solo GPU", "cpu" to "Solo CPU").forEach { (code, label) ->
                    FilterChip(
                        selected = backend == code,
                        onClick = { onBackendChange(code) },
                        shape = RoundedCornerShape(50),
                        label = { Text(text = label, maxLines = 1) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalLlmConfigCard(
    endpoint: String,
    onEndpointChange: (String) -> Unit,
    model: String,
    onModelChange: (String) -> Unit,
    apiKey: String,
    onApiKeyChange: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(cs.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = cs.onSecondaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Server compatibile OpenAI",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = cs.onSurface
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Esempi di endpoint: Ollama (http://192.168.1.10:11434/v1/chat/completions) o LM Studio. Usa un modello che supporta le immagini.",
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = cs.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(14.dp))
            SetupTextField(
                value = endpoint,
                onValueChange = onEndpointChange,
                label = "Indirizzo del server",
                placeholder = "http://192.168.1.10:11434/v1/chat/completions",
                keyboardType = KeyboardType.Uri
            )
            Spacer(modifier = Modifier.height(10.dp))
            SetupTextField(
                value = model,
                onValueChange = onModelChange,
                label = "Modello",
                placeholder = "llama3.2-vision"
            )
            Spacer(modifier = Modifier.height(10.dp))
            SetupTextField(
                value = apiKey,
                onValueChange = onApiKeyChange,
                label = "Chiave API (facoltativa)",
                placeholder = "Solo se il server la richiede",
                isPassword = true
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApiProviderConfigCard(
    provider: String,
    onProviderChange: (String) -> Unit,
    apiKey: String,
    onApiKeyChange: (String) -> Unit,
    endpoint: String,
    onEndpointChange: (String) -> Unit,
    model: String,
    onModelChange: (String) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val providers = listOf(
        "gemini" to "Gemini",
        "openai" to "OpenAI",
        "anthropic" to "Anthropic",
        "custom" to "Personalizzato"
    )
    val keyPlaceholder = when (provider) {
        "gemini" -> "AIza…"
        "openai" -> "sk-…"
        "anthropic" -> "sk-ant-…"
        else -> "Chiave fornita dal tuo provider"
    }
    val modelPlaceholder = when (provider) {
        "gemini" -> "gemini-2.5-flash"
        "openai" -> "gpt-4o-mini"
        "anthropic" -> "claude-haiku-4-5-20251001"
        else -> "Nome del modello"
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = cs.surfaceContainerLow,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(cs.tertiaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        tint = cs.onTertiaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Provider e credenziali",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = cs.onSurface
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                providers.forEach { (code, label) ->
                    FilterChip(
                        selected = provider == code,
                        onClick = { onProviderChange(code) },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = cs.primary,
                            selectedLabelColor = cs.onPrimary,
                            containerColor = cs.surfaceContainerHigh,
                            labelColor = cs.onSurface
                        ),
                        label = {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1
                            )
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            SetupTextField(
                value = apiKey,
                onValueChange = onApiKeyChange,
                label = "Chiave API",
                placeholder = keyPlaceholder,
                isPassword = true,
                keyboardType = KeyboardType.Password
            )
            if (provider == "custom") {
                Spacer(modifier = Modifier.height(10.dp))
                SetupTextField(
                    value = endpoint,
                    onValueChange = onEndpointChange,
                    label = "URL endpoint personalizzato",
                    placeholder = "https://tuo-server.example/v1/chat/completions",
                    keyboardType = KeyboardType.Uri
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            SetupTextField(
                value = model,
                onValueChange = onModelChange,
                label = "Modello (facoltativo)",
                placeholder = modelPlaceholder
            )
        }
    }
}

@Composable
private fun SetupTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text
) {
    val cs = MaterialTheme.colorScheme
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(text = label) },
        placeholder = { Text(text = placeholder, maxLines = 1) },
        singleLine = true,
        shape = RoundedCornerShape(18.dp),
        visualTransformation = if (isPassword && !visible) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        keyboardOptions = KeyboardOptions(keyboardType = if (isPassword) KeyboardType.Password else keyboardType),
        trailingIcon = if (isPassword) {
            {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        imageVector = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (visible) "Nascondi" else "Mostra",
                        tint = cs.onSurfaceVariant
                    )
                }
            }
        } else {
            null
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = cs.surfaceContainerLowest,
            unfocusedContainerColor = cs.surfaceContainerLowest,
            focusedBorderColor = cs.primary,
            unfocusedBorderColor = cs.outlineVariant,
            focusedLabelColor = cs.primary,
            unfocusedLabelColor = cs.onSurfaceVariant,
            cursorColor = cs.primary
        ),
        modifier = modifier.fillMaxWidth()
    )
}
