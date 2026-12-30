package com.aitap.domain.usecase

/**
 * Use case: scansione QR su superficie trasparente (Flusso A).
 *
 * Implementato in M3 (CameraX offscreen + ML Kit Barcode).
 */
interface ScanQrUseCase {

    suspend fun scan(timeoutMillis: Long): String?
}
