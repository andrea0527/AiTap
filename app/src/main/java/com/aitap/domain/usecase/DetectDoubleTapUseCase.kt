package com.aitap.domain.usecase

/**
 * Use case: rilevamento del doppio tap sul retro tramite sensori.
 *
 * Implementato in M2 (DoubleTapDetector + Foreground Service + Gate).
 */
interface DetectDoubleTapUseCase {

    fun startListening(callback: () -> Unit)
    fun stopListening()
}
