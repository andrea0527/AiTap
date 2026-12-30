package com.aitap.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.aitap.di.AppContainer
import com.aitap.ui.mindspace.MindSpaceScreen
import com.aitap.ui.onboarding.PresentationGuideScreen
import com.aitap.ui.reminder.ReminderActionActivity
import com.aitap.ui.reminder.ReminderNavigation
import com.aitap.ui.theme.AitapTheme

/**
 * Activity principale dell'app Aitap (Mind Space).
 *
 * Al primo avvio mostra la guida di presentazione (Material 3 Expressive)
 * che si conclude con la scelta dell'assistente AI. Una volta completata,
 * l'app apre direttamente il Mind Space.
 */
class MainActivity : ComponentActivity() {

    private val permissionsLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            // I permessi sono richiesti solo per notifiche e QR: il rilevamento
            // del doppio tap vive nell'AccessibilityService, senza notifica persistente.
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        handleReminderIntent(intent)

        setContent {
            AitapTheme {
                val onboardingCompleted by produceState<Boolean?>(initialValue = null) {
                    AppContainer.settingsDataStore.onboardingCompleted.collect { value = it }
                }

                when (onboardingCompleted) {
                    // Attesa del primo valore da DataStore: evita di mostrare
                    // la home per un istante prima della guida.
                    null -> Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface)
                    )

                    false -> PresentationGuideScreen(
                        onFinished = { requestMissingPermissions() }
                    )

                    true -> {
                        LaunchedEffect(Unit) { requestMissingPermissions() }
                        MindSpaceScreen()
                    }
                }
            }
        }
    }

    /** Chiede fotocamera e notifiche solo dopo la guida, con il contesto già spiegato. */
    private fun requestMissingPermissions() {
        val missingPermissions = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.CAMERA)
                != PackageManager.PERMISSION_GRANTED
            ) {
                add(Manifest.permission.CAMERA)
            }
        }
        if (missingPermissions.isNotEmpty()) {
            permissionsLauncher.launch(missingPermissions.toTypedArray())
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleReminderIntent(intent)
    }

    /** Apre il dettaglio dell'item se l'app è stata lanciata da una notifica di promemoria. */
    private fun handleReminderIntent(intent: Intent?) {
        if (intent?.action == ReminderActionActivity.ACTION_OPEN_REMINDER) {
            intent.getStringExtra(ReminderActionActivity.EXTRA_ITEM_ID)
                ?.takeIf { it.isNotBlank() }
                ?.let { ReminderNavigation.requestOpen(it) }
        }
    }
}
