package com.aitap.domain.usecase

import com.aitap.services.accessibility.AitapAccessibilityService
import com.aitap.services.accessibility.HomeVsAppDetector
import timber.log.Timber

/**
 * Implementazione reale di [ExtractSourceContextUseCase].
 *
 * Combina [AitapAccessibilityService] (package, label, URL browser) e
 * [HomeVsAppDetector] (rifiuto Home vs App, rilevamento browser/social).
 */
class ExtractSourceContextUseCaseImpl(
    private val accessibilityService: AitapAccessibilityService,
    private val homeVsAppDetector: HomeVsAppDetector
) : ExtractSourceContextUseCase {

    // Pacchetti social noti per cui l'URL del post non è esposto nell'albero UI.
    private val socialPackages = setOf(
        "com.instagram.android",
        "com.zhiliaoapp.musically",
        "com.facebook.katana",
        "com.twitter.android",
        "com.google.android.youtube",
        "com.reddit.frontpage"
    )

    override fun extract(): SourceContext {
        val ctx = homeVsAppDetector.getForegroundContext()
        val pkg = ctx.packageName
        val label = ctx.appLabel
        val isHome = ctx.isHome
        val isBrowser = ctx.isBrowser

        // Estrazione URL solo se browser
        var url: String? = null
        if (isBrowser) {
            url = accessibilityService.extractBrowserUrl()
            if (url != null) {
                Timber.d("URL browser estratto: $url")
            } else {
                Timber.d("URL browser non trovata nell'albero UI")
            }
        }

        val isSocial = pkg?.let { it in socialPackages } ?: false
        if (isSocial) {
            Timber.d("App social rilevata: $pkg (URL post non esposto in UI tree)")
        }

        return SourceContext(
            packageName = pkg,
            appLabel = label,
            isHome = isHome,
            isBrowser = isBrowser,
            url = url,
            isSocial = isSocial
        )
    }
}
