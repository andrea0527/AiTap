package com.aitap.ui.qr

import android.content.Context
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import timber.log.Timber
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Risultato decodificato da ML Kit (QR code o codice a barre).
 */
data class ScannedCode(
    val rawValue: String,
    val format: Int
) {
    val isLinearBarcode: Boolean
        get() = format != Barcode.FORMAT_QR_CODE &&
            format != Barcode.FORMAT_AZTEC &&
            format != Barcode.FORMAT_DATA_MATRIX &&
            format != Barcode.FORMAT_PDF417
}

/**
 * Motore di scansione QR + codici a barre trasparente.
 *
 * Incapsula CameraX (Preview offscreen + ImageAnalysis YUV_420_888) e ML Kit Barcode Scanning.
 */
class QrScannerEngine(private val context: Context) {

    private val lock = Any()
    private var cameraProvider: ProcessCameraProvider? = null
    private val isScanning = AtomicBoolean(false)
    private val analysisExecutor = Executors.newSingleThreadExecutor()

    private val scanner: BarcodeScanner by lazy {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            .build()
        BarcodeScanning.getClient(options)
    }

    fun start(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        onBarcodeFound: (ScannedCode) -> Unit,
        onTimeout: () -> Unit
    ) {
        if (!isScanning.compareAndSet(false, true)) return

        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            if (!isScanning.get()) return@addListener
            try {
                val provider = cameraProviderFuture.get()
                synchronized(lock) { cameraProvider = provider }

                val resolutionSelector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1280, 720),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                        )
                    )
                    .build()

                // YUV_420_888 (default) richiesto da InputImage.fromMediaImage()
                val imageAnalysis = ImageAnalysis.Builder()
                    .setResolutionSelector(resolutionSelector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy: ImageProxy ->
                    processFrame(imageProxy, onBarcodeFound)
                }

                val preview = Preview.Builder().build().apply {
                    setSurfaceProvider(previewView.surfaceProvider)
                }

                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageAnalysis
                )

                Timber.i("QrScannerEngine avviato (ALL_FORMATS, YUV_420_888 1280x720).")
            } catch (e: Exception) {
                Timber.e(e, "Errore avvio QrScannerEngine")
                isScanning.set(false)
                onTimeout.invoke()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    @androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
    private fun processFrame(
        imageProxy: ImageProxy,
        onBarcodeFound: (ScannedCode) -> Unit
    ) {
        if (!isScanning.get()) {
            imageProxy.close()
            return
        }

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        try {
            val rotationDegrees = imageProxy.imageInfo.rotationDegrees
            val inputImage = InputImage.fromMediaImage(mediaImage, rotationDegrees)

            scanner.process(inputImage)
                .addOnSuccessListener { barcodes ->
                    if (!isScanning.get()) return@addOnSuccessListener
                    val match = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }
                    val raw = match?.rawValue
                    if (match != null && !raw.isNullOrBlank()) {
                        val code = ScannedCode(rawValue = raw, format = match.format)
                        Timber.i("Codice rilevato da ML Kit (format=%d, linear=%s): %s", code.format, code.isLinearBarcode, raw)
                        stop()
                        ContextCompat.getMainExecutor(context).execute {
                            onBarcodeFound(code)
                        }
                    }
                }
                .addOnFailureListener { e ->
                    Timber.e(e, "ML Kit barcode scan fallito")
                }
                .addOnCompleteListener {
                    imageProxy.close()
                }
        } catch (e: Exception) {
            Timber.e(e, "Errore durante analisi frame QR/barcode")
            imageProxy.close()
        }
    }

    fun stop() {
        isScanning.set(false)
        synchronized(lock) {
            try {
                cameraProvider?.unbindAll()
            } catch (e: Exception) {
                Timber.w(e, "Errore unbind CameraX")
            }
            cameraProvider = null
        }
        Timber.i("QrScannerEngine fermato. Risorse rilasciate.")
    }
}
