package com.aitap.services.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.aitap.data.datastore.SettingsDataStore
import com.aitap.di.AppContainer
import kotlinx.coroutines.suspendCancellableCoroutine
import timber.log.Timber
import kotlin.coroutines.resume

/**
 * AccessibilityService dell'app Aitap.
 *
 * Responsabilità principali:
 * 1. [takeScreenshot()] - acquisizione silenziosa dello schermo (niente dialog MediaProjection).
 * 2. Lettura dell'albero UI ([FLAG_RETRIEVE_INTERACTIVE_WINDOWS]) per estrarre contesto:
 *    - packageName e label dell'app in primo piano
 *    - URL dalla barra indirizzi dei browser (Chrome, Firefox, Brave, Edge, Opera, Samsung Internet)
 * 3. Esposizione del package in primo piano per il rilevamento Home vs App.
 *
 * L'utente abilita il servizio manualmente in Impostazioni > Accessibilità > Aitap
 * (guidato dall'onboarding M1).
 *
 * Ciclo di vita:
 * - onServiceConnected(): configura flags e capacita del servizio.
 * - onAccessibilityEvent(): aggiorna il package/label in primo piano a ogni cambio finestra.
 * - onInterrupt(): chiamato quando il servizio viene disabilitato dal sistema.
 *
 * Annotazione Hilt: [@AndroidEntryPoint] per iniezione (anche se i servizi di sistema
 * non vengono istanziati direttamente da Hilt, l'annotazione consente l'accesso
 * a @Inject se istanziato manualmente).
 */
class AitapAccessibilityService : AccessibilityService() {

    private val settingsDataStore: SettingsDataStore by lazy { AppContainer.settingsDataStore }

    // Package e label dell'app attualmente in primo piano (aggiornati dagli eventi)
    private var foregroundPackage: String? = null
    private var foregroundLabel: String? = null

    // Handler per operazioni post-screenshot su main thread se necessario
    private val mainHandler = Handler(Looper.getMainLooper())

    companion object {
        @Volatile
        var instance: AitapAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this

        // Configura flags del servizio in runtime (complemento al file XML).
        val info = serviceInfo
        info.flags = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                     AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        serviceInfo = info

        // Il rilevamento del doppio tap vive qui (l'AccessibilityService è
        // persistente e non richiede notifiche) invece che in un foreground service.
        runCatching {
            val detector = AppContainer.doubleTapDetector
            detector.stop()
            detector.start {
                AppContainer.doubleTapController.onDoubleTap(this@AitapAccessibilityService)
            }
            Timber.i("Rilevamento doppio tap avviato nell'AccessibilityService (senza notifica persistente)")
        }.onFailure { Timber.e(it, "Avvio rilevatore doppio tap fallito") }

        Timber.i("AitapAccessibilityService connesso. Flags=${info.flags}")
    }

    private fun isIgnoredSystemPackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return true
        return pkg == packageName ||
            pkg == "com.android.systemui" ||
            pkg == "android" ||
            pkg.contains("inputmethod") ||
            pkg == "com.oplus.securitypermission"
    }

    private fun resolveAppLabel(pkg: String): String {
        return try {
            val appInfo = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            pkg
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event?.let {
            val pkg = it.packageName?.toString()
            if (!isIgnoredSystemPackage(pkg) && pkg != null) {
                foregroundPackage = pkg
                foregroundLabel = resolveAppLabel(pkg)
            }
        }
    }

    override fun onInterrupt() {
        Timber.w("AccessibilityService interrotto dal sistema")
        foregroundPackage = null
        foregroundLabel = null
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) {
            instance = null
            runCatching { AppContainer.doubleTapDetector.stop() }
        }
        release()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
            runCatching { AppContainer.doubleTapDetector.stop() }
        }
        super.onDestroy()
    }

    // ========================================================================
    // API pubbliche per i layer superiori
    // ========================================================================

    /** Restituisce il package name dell'app in primo piano, se noto. */
    fun getForegroundPackage(): String? {
        val activePkg = rootInActiveWindow?.packageName?.toString()
        if (!isIgnoredSystemPackage(activePkg)) {
            return activePkg
        }
        return foregroundPackage
    }

    /** Restituisce il nome leggibile dell'app in primo piano, se noto. */
    fun getForegroundLabel(): String? {
        val pkg = getForegroundPackage() ?: return foregroundLabel
        return resolveAppLabel(pkg)
    }

    /** Estrae il testo visibile dalla finestra attiva (escludendo la status bar). */
    fun extractVisibleText(maxChars: Int = 1500): String {
        val root = rootInActiveWindow ?: return ""
        val rootPkg = root.packageName?.toString()
        if (isIgnoredSystemPackage(rootPkg)) return ""

        val collected = LinkedHashSet<String>()
        collectNodeText(root, collected, maxChars)
        return collected.joinToString("\n").take(maxChars)
    }

    private fun collectNodeText(
        node: AccessibilityNodeInfo?,
        out: LinkedHashSet<String>,
        maxChars: Int,
        depth: Int = 0
    ) {
        if (node == null || depth > 25) return
        val totalLen = out.sumOf { it.length + 1 }
        if (totalLen >= maxChars) return

        val text = node.text?.toString()?.trim()
        if (!text.isNullOrBlank() && text.length >= 2) {
            out.add(text)
        } else {
            val desc = node.contentDescription?.toString()?.trim()
            if (!desc.isNullOrBlank() && desc.length >= 2) {
                out.add(desc)
            }
        }

        for (i in 0 until node.childCount) {
            collectNodeText(node.getChild(i), out, maxChars, depth + 1)
        }
    }

    /**
     * Acquisisce uno screenshot silenzioso del display corrente.
     *
     * Richiede `canTakeScreenshot = true` nel file XML del servizio e che
     * l'utente abbia abilitato il servizio nelle impostazioni di accessibilità.
     *
     * @return Bitmap dello schermo, o null se l'operazione fallisce (es.
     *         servizio non abilitato, errore di intervallo minimo tra screenshot).
     *
     * Errori gestiti:
     * - ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT: troppi screenshot ravvicinati.
     *   Il chiamante deve attendere e ritentare (backoff).
     */
    @SuppressLint("MissingPermission")
    suspend fun takeScreenshotSilently(): Bitmap? = suspendCancellableCoroutine { continuation ->
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hardwareBuffer = screenshot.hardwareBuffer
                        val bitmap = try {
                            Bitmap.wrapHardwareBuffer(hardwareBuffer, screenshot.colorSpace)
                        } finally {
                            hardwareBuffer.close()
                        }
                        if (bitmap == null) {
                            Timber.w("wrapHardwareBuffer() ha restituito null")
                        } else {
                            Timber.i("Screenshot acquisito: ${bitmap.width}x${bitmap.height}")
                        }
                        if (continuation.isActive) {
                            continuation.resume(bitmap)
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        Timber.w("takeScreenshot() fallito con errorCode=$errorCode")
                        if (continuation.isActive) {
                            continuation.resume(null)
                        }
                    }
                }
            )
        } catch (e: Exception) {
            Timber.e(e, "Errore durante takeScreenshotSilently()")
            if (continuation.isActive) {
                continuation.resume(null)
            }
        }
    }

    /**
     * Estrae l'URL esatto dalla barra indirizzi di un browser, leggendo l'albero
     * di accessibilità delle finestre interattive.
     *
     * Funziona con browser che espongono l'URL come node di testo cliccabile
     * o editabile (Chrome, Firefox, Brave, Edge, Opera, Samsung Internet).
     *
     * @return URL string se trovato, altrimenti null.
     */
    fun extractBrowserUrl(): String? {
        val root = rootInActiveWindow
        if (root == null) return null

        // Cerca nodi che potrebbero contenere l'URL.
        // Strategia: cerca nodi con classe EditText o TextView
        // e testo che inizia con http:// o https://.
        return findUrlInNode(root)
    }

    private fun findUrlInNode(node: AccessibilityNodeInfo?): String? {
        if (node == null) return null

        val text = node.text?.toString()?.trim()
        if (!text.isNullOrBlank()) {
            if (text.startsWith("http://") || text.startsWith("https://")) {
                return text
            }
            // URL senza schema (es. barra indirizzi browser: "example.com/percorso")
            // riconosciuta come dominio valido: contiene punto, slash, nessuno spazio.
            if (isBareDomainUrl(text)) {
                return "https://$text"
            }
        }

        // Ricorsione sui figli
        for (i in 0 until node.childCount) {
            val result = findUrlInNode(node.getChild(i))
            if (result != null) return result
        }

        return null
    }

    /**
     * Verifica se [text] sembra un URL di dominio senza schema (es. "example.com/percorso").
     * Criteri: contiene un punto (dominio), contiene uno slash (percorso), nessuno spazio,
     * e non inizia già con http(s).
     */
    private fun isBareDomainUrl(text: String): Boolean {
        return text.contains(".") &&
            text.contains("/") &&
            !text.contains(" ") &&
            text.length >= 5 &&
            !text.startsWith("http://") &&
            !text.startsWith("https://")
    }

    /**
     * Rilascia risorse (da chiamare quando il servizio non serve più).
     */
    fun release() {
        foregroundPackage = null
        foregroundLabel = null
    }
}
