package com.aitap.ui.qr

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.aitap.R
import com.aitap.data.room.entities.ItemType
import com.aitap.data.room.entities.MindItem
import com.aitap.di.AppContainer
import com.aitap.domain.usecase.CreateCalendarEventUseCaseImpl
import com.aitap.ui.theme.AitapTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Attività completamente trasparente e senza animazioni per la scansione
 * QR e codici a barre dalla Home (Flusso A).
 *
 * Supporta:
 * - URL (`http://`/`https://`): apre subito se sicuro, chiede conferma se sospetto.
 * - Codici a barre lineari: ricerca su Google.
 * - Reti Wi-Fi (`WIFI:...` o credenziali in testo libero): propone/avvia la connessione.
 * - Eventi iCalendar (`BEGIN:VEVENT`): aggiunge a Calendario e Mind Space.
 * - Testo generico: permette di salvare nel Mind Space, cercare su Google o copiare.
 */
class TransparentQrActivity : ComponentActivity() {

    private val settingsDataStore by lazy { AppContainer.settingsDataStore }
    private val qrScannerEngine by lazy { QrScannerEngine(applicationContext) }

    private var previewViewRef: PreviewView? = null
    private var codeFound = false
    private var scanTimeoutJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        disableTransitions()
        super.onCreate(savedInstanceState)

        // Finestra totalmente invisibile e non invasiva (non ruba l'estetica della Home)
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        window.setLayout(1, 1)
        window.setDimAmount(0f)

        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            Timber.w("Permesso fotocamera non concesso. Chiusura TransparentQrActivity.")
            Toast.makeText(this, "Permesso fotocamera richiesto", Toast.LENGTH_SHORT).show()
            finishSilently()
            return
        }

        setContent {
            AitapTheme {
                Box(modifier = Modifier.size(1.dp).alpha(0f)) {
                    AndroidView(
                        factory = { context ->
                            PreviewView(context).apply {
                                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                layoutParams = ViewGroup.LayoutParams(1, 1)
                                alpha = 0f
                                previewViewRef = this
                            }
                        },
                        modifier = Modifier.size(1.dp).alpha(0f)
                    )

                    LaunchedEffect(Unit) {
                        startQrScan()
                    }
                }
            }
        }
    }

    private fun startQrScan() {
        val pv = previewViewRef ?: return
        codeFound = false

        scanTimeoutJob = lifecycleScope.launch {
            delay(4000)
            if (!codeFound) {
                handleCodeNotFound()
            }
        }

        qrScannerEngine.start(
            lifecycleOwner = this,
            previewView = pv,
            onBarcodeFound = { scanned ->
                if (!codeFound) {
                    codeFound = true
                    scanTimeoutJob?.cancel()
                    handleCodeFound(scanned)
                }
            },
            onTimeout = {
                if (!codeFound) handleCodeNotFound()
            }
        )
    }

    private fun handleCodeFound(scanned: ScannedCode) {
        Timber.i("Codice decodificato (linear=%s): %s", scanned.isLinearBarcode, scanned.rawValue)
        vibrateShort()

        lifecycleScope.launch {
            val debugEnabled = settingsDataStore.debugQrPhotos.firstOrNull() == true
            if (debugEnabled) {
                saveQrDebugMetadata(scanned)
            }
        }

        openScannedContent(scanned)
    }

    private suspend fun saveQrDebugMetadata(scanned: ScannedCode) {
        withContext(Dispatchers.IO) {
            try {
                val dir = File(filesDir, "qr_debug").apply { mkdirs() }
                val timestamp = System.currentTimeMillis()
                val outFile = File(dir, "code_$timestamp.txt")
                outFile.writeText(
                    "value=${scanned.rawValue}\nformat=${scanned.format}\nlinear=${scanned.isLinearBarcode}\ntimestamp=$timestamp\n"
                )
                Timber.i("Debug codice salvato: ${outFile.absolutePath}")
            } catch (e: Exception) {
                Timber.e(e, "Errore salvataggio debug codice")
            }
        }
    }

    private fun openScannedContent(scanned: ScannedCode) {
        val raw = scanned.rawValue.trim()

        // 1. URL: apre direttamente se sicuro, chiede conferma esplicita se sospetto
        if (raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true)) {
            val safety = QrContentParser.checkUrlSafety(raw)
            if (!safety.isSuspicious) {
                launchExternalIntent(Intent(Intent.ACTION_VIEW, Uri.parse(raw)))
            } else {
                makeWindowInteractive()
                showSuspiciousUrlDialog(safety)
            }
            return
        }

        // 2. Codice a barre lineare: ricerca su Google
        if (scanned.isLinearBarcode) {
            val encoded = Uri.encode(raw)
            launchExternalIntent(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")))
            return
        }

        // 3. QR Wi-Fi standard (`WIFI:...`)
        QrContentParser.parseWifiQr(raw)?.let { wifi ->
            connectToWifi(wifi)
            return
        }

        // 4. Evento iCalendar (`BEGIN:VEVENT`)
        QrContentParser.parseCalendarEvent(raw)?.let { event ->
            handleCalendarEvent(event)
            return
        }

        // 5. Testo libero: controlla se contiene credenziali Wi-Fi o un appuntamento
        val textWifi = QrContentParser.parseWifiFromText(raw)
        if (textWifi != null) {
            makeWindowInteractive()
            showWifiTextDialog(raw, textWifi)
            return
        }

        val naturalEvent = QrContentParser.parseNaturalCalendarEvent(raw)
        makeWindowInteractive()
        if (naturalEvent != null) {
            showNaturalEventDialog(raw, naturalEvent)
        } else {
            showGenericTextDialog(raw)
        }
    }

    private fun connectToWifi(wifi: WifiCredentials) {
        qrScannerEngine.stop()
        val suggestionBuilder = WifiNetworkSuggestion.Builder()
            .setSsid(wifi.ssid)
            .setIsHiddenSsid(wifi.hidden)

        when (wifi.security.uppercase(Locale.ROOT)) {
            "SAE" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && wifi.password.isNotEmpty()) {
                    suggestionBuilder.setWpa3Passphrase(wifi.password)
                }
            }
            "NOPASS", "NONE", "" -> Unit
            else -> {
                if (wifi.password.isNotEmpty()) {
                    suggestionBuilder.setWpa2Passphrase(wifi.password)
                }
            }
        }

        val suggestion = suggestionBuilder.build()

        // Metodo ufficiale Android 11+ (conferma di sistema in 1 tap, niente limiti di localizzazione)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(Settings.ACTION_WIFI_ADD_NETWORKS).apply {
                putParcelableArrayListExtra(
                    Settings.EXTRA_WIFI_NETWORK_LIST,
                    arrayListOf(suggestion)
                )
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (intent.resolveActivity(packageManager) != null) {
                startActivity(intent)
                Toast.makeText(this, "Conferma connessione a ${wifi.ssid}", Toast.LENGTH_SHORT).show()
                finishSilently()
                return
            }
        }

        // Fallback: aggiungi suggerimento + apri impostazioni Wi-Fi
        val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        wifiManager?.addNetworkSuggestions(listOf(suggestion))
        Toast.makeText(this, "Rete ${wifi.ssid} proposta nelle impostazioni Wi-Fi", Toast.LENGTH_LONG).show()
        launchExternalIntent(Intent(Settings.ACTION_WIFI_SETTINGS))
    }

    private fun handleCalendarEvent(event: QrCalendarEvent) {
        qrScannerEngine.stop()
        val appContext = applicationContext
        val dateFmt = SimpleDateFormat("EEE d MMM · HH:mm", Locale.ITALIAN)
        val item = MindItem(
            type = ItemType.EVENT,
            title = event.title,
            summary = event.description ?: "Evento letto da QR (${dateFmt.format(Date(event.startMillis))})",
            category = "Eventi",
            eventStart = event.startMillis,
            eventEnd = event.endMillis,
            location = event.location,
            isProcessed = true
        )

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            AppContainer.mindItemRepository.insert(item)
            val useCase = CreateCalendarEventUseCaseImpl(appContext, AppContainer.settingsDataStore)
            val mode = useCase.insertDirectOrFallback(
                title = event.title,
                startMillis = event.startMillis,
                endMillis = event.endMillis,
                location = event.location,
                notes = event.description
            )
            withContext(Dispatchers.Main) {
                val msg = when (mode) {
                    "direct" -> "Evento «${event.title}» aggiunto al calendario"
                    "intent" -> "Conferma «${event.title}» nel calendario"
                    else -> "Evento «${event.title}» salvato nel Mind Space"
                }
                Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show()
            }
        }
        finishSilently()
    }

    private fun launchExternalIntent(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
            .onFailure { Toast.makeText(this, "Impossibile aprire il contenuto", Toast.LENGTH_SHORT).show() }
        qrScannerEngine.stop()
        finishSilently()
    }

    private fun makeWindowInteractive() {
        qrScannerEngine.stop()
        window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        window.setLayout(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT
        )
    }

    private fun handleCodeNotFound() {
        if (codeFound) return
        codeFound = true

        Timber.d("Nessun QR/codice a barre trovato entro timeout.")
        vibrateDouble()

        runOnUiThread {
            Toast.makeText(this, getString(R.string.qr_no_code), Toast.LENGTH_SHORT).show()
        }

        qrScannerEngine.stop()
        finishSilently()
    }

    private fun showSuspiciousUrlDialog(check: UrlSafetyCheck) {
        val message = buildString {
            append(check.url)
            append("\n\nAttenzione:\n")
            check.reasons.forEach { append("• ").append(it).append('\n') }
        }.trim()

        android.app.AlertDialog.Builder(this)
            .setTitle("Link potenzialmente rischioso")
            .setMessage(message)
            .setPositiveButton("Apri comunque") { _, _ ->
                launchExternalIntent(Intent(Intent.ACTION_VIEW, Uri.parse(check.url)))
            }
            .setNeutralButton("Copia") { _, _ ->
                copyToClipboard(check.url)
                finishSilently()
            }
            .setNegativeButton("Chiudi") { _, _ -> finishSilently() }
            .setCancelable(false)
            .show()
    }

    private fun showNaturalEventDialog(text: String, event: QrCalendarEvent) {
        val dateFmt = SimpleDateFormat("EEE d MMM yyyy · HH:mm", Locale.ITALIAN)
        val details = buildString {
            append(event.title)
            append("\n").append(dateFmt.format(Date(event.startMillis)))
            event.location?.takeIf { it.isNotBlank() }?.let {
                append("\nLuogo: ").append(it)
            }
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("Appuntamento rilevato")
            .setMessage(details)
            .setPositiveButton("Salva in calendario") { _, _ ->
                handleCalendarEvent(event)
            }
            .setNeutralButton("Salva come nota") { _, _ ->
                saveTextToMindSpace(text, title = event.title, category = "Note")
                finishSilently()
            }
            .setNegativeButton("Copia") { _, _ ->
                copyToClipboard(text)
                finishSilently()
            }
            .setCancelable(true)
            .setOnCancelListener { finishSilently() }
            .show()
    }

    private fun showWifiTextDialog(text: String, wifi: WifiCredentials) {
        android.app.AlertDialog.Builder(this)
            .setTitle("Rete Wi-Fi trovata: ${wifi.ssid}")
            .setMessage(text)
            .setPositiveButton("Connetti") { _, _ ->
                connectToWifi(wifi)
            }
            .setNeutralButton("Salva in Mind Space") { _, _ ->
                saveTextToMindSpace(text, title = "Wi-Fi ${wifi.ssid}", category = "Note")
                finishSilently()
            }
            .setNegativeButton("Copia") { _, _ ->
                copyToClipboard(text)
                finishSilently()
            }
            .setCancelable(true)
            .setOnCancelListener { finishSilently() }
            .show()
    }

    private fun showGenericTextDialog(text: String) {
        android.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.qr_found))
            .setMessage(text)
            .setPositiveButton("Salva in Mind Space") { _, _ ->
                saveTextToMindSpace(text)
                finishSilently()
            }
            .setNeutralButton("Cerca su Google") { _, _ ->
                val searchIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.google.com/search?q=${Uri.encode(text)}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(searchIntent)
                finishSilently()
            }
            .setNegativeButton("Copia") { _, _ ->
                copyToClipboard(text)
                finishSilently()
            }
            .setCancelable(true)
            .setOnCancelListener { finishSilently() }
            .show()
    }

    private fun saveTextToMindSpace(
        text: String,
        title: String? = null,
        category: String = "Note"
    ) {
        val appContext = applicationContext
        val cleanTitle = title ?: text.lineSequence().firstOrNull { it.isNotBlank() }?.take(60) ?: "Nota QR"
        val item = MindItem(
            type = ItemType.NOTE,
            title = cleanTitle,
            summary = text.take(260),
            extractedText = text,
            category = category,
            isProcessed = false
        )
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            AppContainer.mindItemRepository.insert(item)
            withContext(Dispatchers.Main) {
                Toast.makeText(appContext, "Salvato nel Mind Space", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun copyToClipboard(text: String) {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("qr_text", text))
        Toast.makeText(this, "Copiato negli appunti", Toast.LENGTH_SHORT).show()
    }

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun vibrateShort() {
        try {
            getVibrator()?.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) {
            Timber.e(e, "Impossibile attivare feedback aptico conferma")
        }
    }

    private fun vibrateDouble() {
        try {
            val v = getVibrator() ?: return
            v.vibrate(VibrationEffect.createOneShot(30, VibrationEffect.DEFAULT_AMPLITUDE))
            Handler(Looper.getMainLooper()).postDelayed({
                v.vibrate(VibrationEffect.createOneShot(30, VibrationEffect.DEFAULT_AMPLITUDE))
            }, 100)
        } catch (e: Exception) {
            Timber.e(e, "Impossibile attivare feedback aptico doppio")
        }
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

    private fun finishSilently() {
        finish()
        disableTransitions()
    }

    override fun onDestroy() {
        scanTimeoutJob?.cancel()
        qrScannerEngine.stop()
        super.onDestroy()
        Timber.i("TransparentQrActivity distrutta.")
    }
}
