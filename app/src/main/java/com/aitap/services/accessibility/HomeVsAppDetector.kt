package com.aitap.services.accessibility

import android.content.Context
import com.aitap.services.accessibility.LauncherPackageDetector
import timber.log.Timber

/**
 * Determina se, al momento di un doppio tap, l'utente si trova sulla
 * schermata Home (launcher) oppure dentro un'applicazione di terze parti.
 *
 * Questa informazione è il discriminante tra:
 * - Flusso A: Doppio Tap sulla Home → QR Scanner trasparente
 * - Flusso B: Doppio Tap dentro un'App → AI Planner + Mind Space
 *
 * Il rilevamento combina:
 * 1. [AitapAccessibilityService] per conoscere il package in primo piano.
 * 2. [LauncherPackageDetector] per sapere quali package sono launcher.
 */
class HomeVsAppDetector(
    private val context: Context,
    private val accessibilityService: AitapAccessibilityService
) {

    // Lista launcher caricata una tantum (può cambiare se l'utente installa/disinstalla launcher)
    private val launcherPackages by lazy {
        LauncherPackageDetector.getLauncherPackages(context)
    }

    /**
     * Restituisce true se il package in primo piano è un launcher/Home screen.
     *
     * @return true = Home screen, false = un'altra app (o sconosciuto).
     */
    fun isHomeScreen(): Boolean {
        val pkg = accessibilityService.getForegroundPackage()

        if (pkg.isNullOrBlank()) {
            Timber.d("HomeVsAppDetector: package in primo piano sconosciuto, considerato non-Home")
            return false
        }

        val isHome = pkg in launcherPackages
        Timber.d("HomeVsAppDetector: package=%s, isHome=%s", pkg, isHome)
        return isHome
    }

    /**
     * Restituisce il contesto sorgente per il Flusso B:
     * - packageName
     * - label app
     * - se è un browser (per estrazione URL successiva)
     */
    data class ForegroundContext(
        val packageName: String?,
        val appLabel: String?,
        val isHome: Boolean,
        val isBrowser: Boolean
    )

    fun getForegroundContext(): ForegroundContext {
        val pkg = accessibilityService.getForegroundPackage()
        val label = accessibilityService.getForegroundLabel()
        val isHome = isHomeScreen()

        // Browser noti: se il package corrisponde, attiviamo l'estrazione URL
        val browserPackages = setOf(
            "com.android.chrome",
            "org.mozilla.firefox",
            "com.brave.browser",
            "com.microsoft.emmx",
            "com.opera.browser",
            "com.sec.android.app.sbrowser"
        )
        val isBrowser = pkg?.let { it in browserPackages } ?: false

        return ForegroundContext(pkg, label, isHome, isBrowser)
    }
}
