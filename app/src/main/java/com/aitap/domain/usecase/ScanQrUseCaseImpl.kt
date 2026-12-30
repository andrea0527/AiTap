package com.aitap.domain.usecase

import timber.log.Timber

/**
 * Implementazione di [ScanQrUseCase] per il Flusso A (QR Scanner trasparente).
 *
 * Nota M3: la realizzazione effettiva di CameraX + ML Kit risiede in
 * [com.aitap.ui.qr.TransparentQrActivity] e [com.aitap.ui.qr.QrScannerEngine],
 * poiché la scansione è strettamente legata al ciclo di vita dell'Activity
 * trasparente (binding CameraX su PreviewView offscreen).
 *
 * Questo use case rimane come stub di raccordo per l'architettura Clean;
 * in una versione successiva (M3+ o M5) la logica potrà essere estratta in
 * un servizio o repository dedicato con callback al domain layer.
 */
class ScanQrUseCaseImpl : ScanQrUseCase {

    override suspend fun scan(timeoutMillis: Long): String? {
        Timber.w("ScanQrUseCaseImpl.scan() chiamato: usare direttamente TransparentQrActivity per M3.")
        return null
    }
}
