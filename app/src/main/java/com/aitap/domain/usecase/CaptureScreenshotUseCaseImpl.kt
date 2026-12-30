package com.aitap.domain.usecase

import android.graphics.Bitmap
import com.aitap.services.accessibility.AitapAccessibilityService
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import timber.log.Timber

/**
 * Implementazione reale di [CaptureScreenshotUseCase].
 *
 * Delega ad [AitapAccessibilityService.takeScreenshotSilently()] per l'acquisizione
 * silenziosa (nessun dialog MediaProjection ripetuto).
 *
 * Gestisce il caso in cui il servizio restituisca null per
 * `ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT` (troppi screenshot ravvicinati):
 * attende un breve backoff e ritenta una volta.
 */
class CaptureScreenshotUseCaseImpl(
    private val accessibilityService: AitapAccessibilityService
) : CaptureScreenshotUseCase {

    companion object {
        // Intervallo minimo imposto da Android tra screenshot consecutivi (ms).
        private const val MIN_INTERVAL_MS = 1000L
        private const val MAX_RETRY = 1
    }

    override suspend fun capture(): Bitmap? {
        var attempt = 0

        while (attempt <= MAX_RETRY) {
            val bitmap = accessibilityService.takeScreenshotSilently()
            if (bitmap != null) {
                Timber.i("Screenshot acquisito al tentativo $attempt")
                return bitmap
            }

            attempt++
            if (attempt <= MAX_RETRY) {
                Timber.d("Screenshot tentativo $attempt fallito, retry dopo $MIN_INTERVAL_MS ms")
                withContext(Dispatchers.Main) {
                    delay(MIN_INTERVAL_MS)
                }
            }
        }

        Timber.w("Impossibile acquisire screenshot dopo $MAX_RETRY retry")
        return null
    }
}
