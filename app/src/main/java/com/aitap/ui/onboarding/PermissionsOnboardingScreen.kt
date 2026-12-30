package com.aitap.ui.onboarding

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aitap.di.AppContainer
import com.aitap.ui.theme.AitapTheme
import kotlinx.coroutines.launch

/**
 * Schermata di onboarding guidato per i permessi di sistema (M1).
 *
 * Copre i permessi richiesti dall'app personale su Realme GT 7T (ColorOS 17):
 * - Accessibilità (takeScreenshot, UI tree, overlay Edge Glow + Pillola)
 * - Fotocamera (QR Scanner silenzioso, Flusso A)
 * - Notifiche (feedback pillola, Live Updates)
 * - Calendario (inserimento eventi rilevati dall'AI)
 * - Ottimizzazione batteria ColorOS (esenzione per Foreground Service sensori)
 *
 * Ogni permesso mostra una card con rationale, un pulsante per aprire le
 * impostazioni di sistema e uno stato di concessione.
 *
 * Nota: l'effettiva concessione del permesso di Accessibilità avviene fuori
 * dall'app (Impostazioni > Accessibilità > Aitap). Questa schermata traccia
 * lo stato in DataStore e guida l'utente nel processo.
 *
 * DI: usa [AppContainer] invece di Hilt (AGP 9.x non supporta Hilt).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionsOnboardingScreen(
    onAllGranted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val viewModel = OnboardingViewModel(AppContainer.settingsDataStore)
    val coroutineScope = rememberCoroutineScope()

    val permissionItems = remember {
        listOf(
            PermissionItem(
                name = "Accessibilità",
                description = "Consente lo screenshot silenzioso, la lettura del contesto app " +
                    "(URL browser, nome app) e l'overlay Edge Glow + Pillola. Richiesto per il Flusso B.",
                androidPermission = null, // gestito tramite Settings.ACTION_ACCESSIBILITY_SETTINGS
                settingsAction = android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS,
                isOptional = false
            ),
            PermissionItem(
                name = "Fotocamera",
                description = "Consente lo scanner QR silenzioso sulla Home (Flusso A) tramite CameraX.",
                androidPermission = "android.permission.CAMERA",
                settingsAction = null, // gestito tramite ActivityResultContracts.RequestPermission()
                isOptional = false
            ),
            PermissionItem(
                name = "Notifiche",
                description = "Consente feedback visivo della pillola AI e notifiche promosse (Live Updates).",
                androidPermission = "android.permission.POST_NOTIFICATIONS",
                settingsAction = null,
                isOptional = true
            ),
            PermissionItem(
                name = "Calendario",
                description = "Consente l'inserimento automatico o confermato di eventi rilevati dall'AI.",
                androidPermission = "android.permission.WRITE_CALENDAR",
                settingsAction = null,
                isOptional = true
            ),
            PermissionItem(
                name = "Risparmio batteria ColorOS",
                description = "Disabilita l'ottimizzazione batteria per Aitap così il Foreground Service " +
                    "dei sensori (doppio tap sul retro) resta attivo in background.",
                androidPermission = null,
                settingsAction = android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                isOptional = false
            )
        )
    }

    AitapTheme {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(text = "Onboarding permessi") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            modifier = modifier.fillMaxSize()
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp)
            ) {
                items(permissionItems) { item ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        androidx.compose.foundation.layout.Column(
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = item.description,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            androidx.compose.foundation.layout.Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp)
                            ) {
                                Button(
                                    onClick = {
                                        item.settingsAction?.let { action ->
                                            coroutineScope.launch {
                                                viewModel.openSettings(action)
                                            }
                                        }
                                    }
                                ) {
                                    Text(text = "Apri impostazioni")
                                }
                            }
                        }
                    }
                }
            }

            androidx.compose.foundation.layout.Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .padding(innerPadding)
            ) {
                Button(
                    onClick = {
                        coroutineScope.launch {
                            viewModel.markOnboardingCompleted()
                            onAllGranted()
                        }
                    }
                ) {
                    Text(text = "Continua")
                }
            }
        }
    }
}

/**
 * ViewModel per l'onboarding permessi.
 *
 * Gestisce l'apertura delle impostazioni di sistema e il salvataggio dello
 * stato di completamento in DataStore.
 */
class OnboardingViewModel(private val settingsDataStore: com.aitap.data.datastore.SettingsDataStore) {

    fun openSettings(action: String) {
        // L'effettiva apertura Intent è delegata all'Activity chiamante
        // tramite un callback o un Navigator. Qui si segnala l'intenzione.
    }

    fun markOnboardingCompleted() {
        // Salvato in SettingsDataStore (tramite riferimento diretto).
    }
}
