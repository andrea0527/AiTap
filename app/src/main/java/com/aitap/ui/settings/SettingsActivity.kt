package com.aitap.ui.settings

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aitap.R
import com.aitap.ai.engine.ByokApiEngine
import com.aitap.ai.usage.AiUsageTracker
import com.aitap.data.datastore.SettingsDataStore
import com.aitap.di.AppContainer
import com.aitap.ui.onboarding.AiAssistantSetupScreen
import com.aitap.ui.screenshots.ScreenshotManagerActivity
import com.aitap.ui.theme.AitapTheme
import kotlinx.coroutines.launch

/**
 * Schermata Impostazioni completa (Material 3), collegata a [SettingsDataStore]
 * e [ByokApiEngine].
 */
class SettingsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AitapTheme {
                SettingsScreen(
                    settingsDataStore = AppContainer.settingsDataStore,
                    byokApiEngine = AppContainer.byokApiEngine,
                    onOpenScreenshotManager = {
                        startActivity(
                            Intent(this@SettingsActivity, ScreenshotManagerActivity::class.java)
                        )
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settingsDataStore: SettingsDataStore = AppContainer.settingsDataStore,
    byokApiEngine: ByokApiEngine = AppContainer.byokApiEngine,
    onOpenScreenshotManager: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val doubleTapSensitivity by settingsDataStore.doubleTapSensitivity.collectAsStateWithLifecycle(initialValue = 0.5f)
    val debugQrPhotos by settingsDataStore.debugQrPhotos.collectAsStateWithLifecycle(initialValue = false)
    val keepScreenshots by settingsDataStore.keepScreenshotsAfterSave.collectAsStateWithLifecycle(initialValue = false)
    val calendarMode by settingsDataStore.calendarMode.collectAsStateWithLifecycle(initialValue = "safe")
    val liveUpdatesEnabled by settingsDataStore.liveUpdatesEnabled.collectAsStateWithLifecycle(initialValue = false)
    val webSearchEnabled by settingsDataStore.webSearchEnabled.collectAsStateWithLifecycle(initialValue = false)
    val aiMode by settingsDataStore.aiMode.collectAsStateWithLifecycle(
        initialValue = SettingsDataStore.AI_MODE_AUTO
    )

    val aiUsage by AiUsageTracker.stats.collectAsStateWithLifecycle(
        initialValue = AiUsageTracker.stats.value
    )
    var geminiAvailable by remember { mutableStateOf<Boolean?>(null) }
    var geminiDetail by remember { mutableStateOf<String?>(null) }
    var localModelAvailable by remember { mutableStateOf<Boolean?>(null) }
    var localModelDetail by remember { mutableStateOf<String?>(null) }
    var byokAvailable by remember { mutableStateOf<Boolean?>(null) }

    var byokProvider by remember { mutableStateOf("custom") }
    var byokApiKey by remember { mutableStateOf("") }
    var byokCustomEndpoint by remember { mutableStateOf("") }
    var byokModel by remember { mutableStateOf("") }

    // Guida/assistente riapribile dalle Impostazioni.
    var showAiSetup by remember { mutableStateOf(false) }

    LaunchedEffect(showAiSetup) {
        if (!showAiSetup) {
            val config = byokApiEngine.getConfig()
            byokProvider = config.provider
            byokApiKey = config.apiKey
            byokCustomEndpoint = config.customEndpoint.orEmpty()
            byokModel = config.model.orEmpty()
            val nanoReport = runCatching { AppContainer.geminiNanoEngine.checkStatusReport() }.getOrNull()
            geminiAvailable = nanoReport?.available ?: false
            geminiDetail = nanoReport?.detail
            val localReport = runCatching { AppContainer.liteRtLmEngine.checkStatusReport() }.getOrNull()
            localModelAvailable = localReport?.available ?: false
            localModelDetail = localReport?.detail
            byokAvailable = runCatching { byokApiEngine.isAvailable() }.getOrDefault(false)
        }
    }

    if (showAiSetup) {
        AiAssistantSetupScreen(
            onboarding = false,
            onBack = { showAiSetup = false },
            onCompleted = { showAiSetup = false }
        )
        return
    }

    val showCustomEndpoint = byokProvider == "custom" || byokProvider == "local"

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.settings_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                AiUsageSection(
                    stats = aiUsage,
                    geminiAvailable = geminiAvailable,
                    geminiDetail = geminiDetail,
                    localModelAvailable = localModelAvailable,
                    localModelDetail = localModelDetail,
                    byokAvailable = byokAvailable,
                    onReset = { AiUsageTracker.reset() }
                )
            }

            item {
                Text(
                    text = stringResource(R.string.settings_section_ai),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.setting_ai_mode),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = aiModeLabel(aiMode),
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = aiModeDescription(aiMode),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        FilledTonalButton(onClick = { showAiSetup = true }) {
                            Text(text = stringResource(R.string.setting_ai_mode_change))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.setting_web_search),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.setting_web_search_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = webSearchEnabled,
                            onCheckedChange = { checked ->
                                scope.launch {
                                    settingsDataStore.setWebSearchEnabled(checked)
                                }
                            }
                        )
                    }
                }
            }

            item {
                Text(
                    text = stringResource(R.string.settings_section_input),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.setting_double_tap_sensitivity),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = doubleTapSensitivity,
                        onValueChange = { value ->
                            scope.launch {
                                settingsDataStore.setDoubleTapSensitivity(value)
                            }
                        },
                        valueRange = 0f..1f,
                        steps = 20,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "${(doubleTapSensitivity * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                Text(
                    text = stringResource(R.string.settings_section_privacy),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = debugQrPhotos,
                        onCheckedChange = { checked ->
                            scope.launch {
                                settingsDataStore.setDebugQrPhotos(checked)
                            }
                        }
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = stringResource(R.string.setting_debug_qr_photos),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }

            item {
                Text(
                    text = stringResource(R.string.settings_section_screenshots),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.setting_keep_screenshots),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.setting_keep_screenshots_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = keepScreenshots,
                            onCheckedChange = { checked ->
                                scope.launch {
                                    settingsDataStore.setKeepScreenshotsAfterSave(checked)
                                }
                            }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    onClick = onOpenScreenshotManager,
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.PhotoLibrary,
                                    contentDescription = null,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.setting_manage_screenshots),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.setting_manage_screenshots_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            item {
                Text(
                    text = stringResource(R.string.settings_section_calendar),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.setting_calendar_mode),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    val modes = listOf(
                        "safe" to R.string.setting_calendar_safe,
                        "direct" to R.string.setting_calendar_direct
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        modes.forEachIndexed { index, (mode, labelRes) ->
                            SegmentedButton(
                                selected = calendarMode == mode,
                                onClick = {
                                    scope.launch {
                                        settingsDataStore.setCalendarMode(mode)
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = modes.size
                                )
                            ) {
                                Text(text = stringResource(labelRes), maxLines = 1)
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = stringResource(R.string.settings_section_live_updates),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Switch(
                        checked = liveUpdatesEnabled,
                        onCheckedChange = { checked ->
                            scope.launch {
                                settingsDataStore.setLiveUpdatesEnabled(checked)
                            }
                        }
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = stringResource(R.string.setting_live_updates),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
            }

            item {
                Text(
                    text = stringResource(R.string.settings_section_byok),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.setting_byok_provider),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            ProviderChipRow(
                                provider = byokProvider,
                                onProviderSelected = { byokProvider = it }
                            )
                        }
                        Spacer(modifier = Modifier.height(20.dp))
                        TextField(
                            value = byokApiKey,
                            onValueChange = { byokApiKey = it },
                            label = {
                                Text(
                                    text = if (byokProvider == "local") {
                                        "Chiave API (facoltativa per il server locale)"
                                    } else {
                                        stringResource(R.string.setting_byok_api_key)
                                    }
                                )
                            },
                            placeholder = {
                                Text(text = stringResource(R.string.byok_api_key_placeholder))
                            },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        if (showCustomEndpoint) {
                            Spacer(modifier = Modifier.height(16.dp))
                            TextField(
                                value = byokCustomEndpoint,
                                onValueChange = { byokCustomEndpoint = it },
                                label = {
                                    Text(
                                        text = if (byokProvider == "local") {
                                            "Indirizzo del server locale"
                                        } else {
                                            stringResource(R.string.byok_endpoint_label)
                                        }
                                    )
                                },
                                placeholder = {
                                    Text(
                                        text = if (byokProvider == "local") {
                                            "http://192.168.1.10:11434/v1/chat/completions"
                                        } else {
                                            stringResource(R.string.byok_endpoint_hint)
                                        }
                                    )
                                },
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                                ),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        TextField(
                            value = byokModel,
                            onValueChange = { byokModel = it },
                            label = { Text(text = "Modello (facoltativo)") },
                            placeholder = {
                                Text(
                                    text = when (byokProvider) {
                                        "local" -> "llama3.2-vision"
                                        "openai" -> "gpt-4o-mini"
                                        "anthropic" -> "claude-haiku-4-5-20251001"
                                        "gemini" -> "gemini-2.5-flash"
                                        else -> "Nome del modello"
                                    }
                                )
                            },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Button(
                            onClick = {
                                scope.launch {
                                    byokApiEngine.saveConfig(
                                        provider = byokProvider,
                                        apiKey = byokApiKey,
                                        customEndpoint = byokCustomEndpoint.takeIf { it.isNotBlank() },
                                        model = byokModel.takeIf { it.isNotBlank() }
                                    )
                                    byokAvailable = runCatching { byokApiEngine.isAvailable() }
                                        .getOrDefault(false)
                                    snackbarHostState.showSnackbar(context.getString(R.string.byok_saved))
                                }
                            },
                            enabled = byokApiKey.isNotBlank() ||
                                (byokProvider == "local" && byokCustomEndpoint.isNotBlank()),
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text(text = stringResource(R.string.byok_save))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderChipRow(
    provider: String,
    onProviderSelected: (String) -> Unit
) {
    val providers = listOf(
        "gemini" to R.string.byok_provider_gemini,
        "openai" to R.string.byok_provider_openai,
        "anthropic" to R.string.byok_provider_anthropic,
        "custom" to R.string.byok_provider_custom,
        "local" to R.string.byok_provider_local
    )
    providers.forEach { (code, labelResId) ->
        FilterChip(
            selected = provider == code,
            onClick = { onProviderSelected(code) },
            shape = RoundedCornerShape(50),
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primary,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                labelColor = MaterialTheme.colorScheme.onSurface
            ),
            label = {
                Text(
                    text = stringResource(labelResId),
                    maxLines = 1,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
        )
    }
}

private fun aiModeLabel(mode: String): String = when (mode) {
    SettingsDataStore.AI_MODE_NANO -> "Gemini Nano (on-device)"
    SettingsDataStore.AI_MODE_LOCAL_FILE -> "Modello su file (.litertlm)"
    SettingsDataStore.AI_MODE_LOCAL -> "LLM locale (rete)"
    SettingsDataStore.AI_MODE_API -> "LLM via API"
    SettingsDataStore.AI_MODE_QR_ONLY -> "Solo QR e barcode"
    else -> "Automatico (Gemini Nano, file o BYOK)"
}

private fun aiModeDescription(mode: String): String = when (mode) {
    SettingsDataStore.AI_MODE_NANO -> "Analisi sul dispositivo con AICore, senza costi."
    SettingsDataStore.AI_MODE_LOCAL_FILE -> "Esegue offline un modello .litertlm salvato nel telefono (LiteRT-LM)."
    SettingsDataStore.AI_MODE_LOCAL -> "Server compatibile OpenAI sulla tua rete locale."
    SettingsDataStore.AI_MODE_API -> "Provider cloud con la tua chiave API cifrata."
    SettingsDataStore.AI_MODE_QR_ONLY -> "Nessuna AI: il doppio tap apre solo lo scanner QR/barcode."
    else -> "Usa Gemini Nano se pronto, altrimenti il modello su file o BYOK."
}
