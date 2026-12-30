package com.aitap.services.doubletap

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.aitap.data.datastore.SettingsDataStore
import com.aitap.services.doubletap.gates.CallGate
import com.aitap.services.doubletap.gates.GateChain
import com.aitap.services.doubletap.gates.GateVerdict
import com.aitap.services.doubletap.gates.PocketGate
import com.aitap.services.doubletap.gates.ScreenOffGate
import com.aitap.services.doubletap.gates.ShakeGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.math.sqrt

/**
 * Implementazione concreta di [DoubleTapDetector] ottimizzata per batteria:
 * - Registra i sensori SOLO a schermo acceso (deregistra automaticamente su ACTION_SCREEN_OFF).
 * - Valuta la catena di gate solo quando rileva un candidato doppio tap (non su ogni frame).
 * - Include un probe sul sensore virtuale Oplus `qti.sensor.back_tap_detect` (33171077) se presente.
 */
class DoubleTapDetectorImpl(
    private val context: Context,
    private val settingsDataStore: SettingsDataStore
) : DoubleTapDetector, SensorEventListener {

    private val appContext = context.applicationContext

    private val sensorManager by lazy {
        appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    }

    private val powerManager by lazy {
        appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    }

    private val vibrator: Vibrator? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private val accelerometer: Sensor? by lazy {
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    }

    private val oplusBackTapSensor: Sensor? by lazy {
        sensorManager.getSensorList(Sensor.TYPE_ALL).firstOrNull { sensor ->
            sensor.type == OPLUS_BACK_TAP_SENSOR_TYPE ||
                sensor.stringType.equals("qti.sensor.back_tap_detect", ignoreCase = true) ||
                sensor.name.equals("tap_detect", ignoreCase = true)
        }
    }

    private var onDoubleTapCallback: (() -> Unit)? = null

    @Volatile
    private var _isRunning = false
    override val isRunning: Boolean
        get() = _isRunning

    @Volatile
    private var sensorsRegistered = false

    private var sensitivity = 0.5f
    private var thresholdAccel = 9.0f

    // Filtro complementare accelerometro (rimozione gravità)
    private val alpha = 0.8f
    private val gravity = FloatArray(3)
    private val linearAcceleration = FloatArray(3)
    private var accelInitialized = false
    private var lastAccelEventMs = 0L

    // Stato rilevamento doppio tap
    private var firstPeakTimeMs = 0L
    private var hadQuietAfterFirstPeak = false
    private var lastTriggerTimeMs = 0L

    // Gate anti-falso positivo
    private val pocketGate = PocketGate(appContext)
    private val shakeGate = ShakeGate(appContext)
    private val gateChain = GateChain(
        listOf(
            ScreenOffGate(appContext),
            CallGate(appContext),
            pocketGate,
            shakeGate
        )
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var settingsJob: Job? = null
    private var screenReceiverRegistered = false

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (!_isRunning) return
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    Timber.i("Schermo spento: sospendo sensori doppio tap per risparmio batteria")
                    unregisterSensors()
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    Timber.i("Schermo acceso: riattivo sensori doppio tap")
                    registerSensorsIfInteractive()
                }
            }
        }
    }

    companion object {
        private const val OPLUS_BACK_TAP_SENSOR_TYPE = 33171077
        private const val ACCEL_SAMPLING_US = 10_000 // 100 Hz
        private const val MIN_INTERVAL_MS = 70L
        private const val MAX_INTERVAL_MS = 380L
        private const val COOLDOWN_AFTER_TRIGGER_MS = 1000L
        private const val CANDIDATE_LOG_MIN_ACCEL = 4.0f
    }

    override fun start(onDoubleTap: () -> Unit) {
        if (_isRunning) {
            Timber.w("DoubleTapDetectorImpl già in esecuzione")
            return
        }

        onDoubleTapCallback = onDoubleTap
        _isRunning = true

        observeSensitivityChanges()
        registerScreenStateReceiver()
        registerSensorsIfInteractive()

        Timber.i(
            "DoubleTapDetector avviato (interactive=%s, threshold=%.2f m/s^2, oplusSensor=%s)",
            powerManager.isInteractive,
            thresholdAccel,
            oplusBackTapSensor?.name ?: "assente"
        )
    }

    override fun stop() {
        if (!_isRunning) return

        _isRunning = false
        unregisterSensors()
        unregisterScreenStateReceiver()
        onDoubleTapCallback = null
        settingsJob?.cancel()
        settingsJob = null

        Timber.i("DoubleTapDetector fermato.")
    }

    private fun registerScreenStateReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        appContext.registerReceiver(screenStateReceiver, filter)
        screenReceiverRegistered = true
    }

    private fun unregisterScreenStateReceiver() {
        if (!screenReceiverRegistered) return
        try {
            appContext.unregisterReceiver(screenStateReceiver)
        } catch (e: Exception) {
            Timber.e(e, "Errore unregister screenStateReceiver")
        } finally {
            screenReceiverRegistered = false
        }
    }

    private fun registerSensorsIfInteractive() {
        if (!_isRunning || sensorsRegistered) return
        if (!powerManager.isInteractive) {
            Timber.d("Schermo non interattivo: sensori non registrati")
            return
        }

        resetDetectionState()

        var usingHardwareTap = false
        oplusBackTapSensor?.let { tapSensor ->
            val ok = sensorManager.registerListener(this, tapSensor, SensorManager.SENSOR_DELAY_NORMAL)
            Timber.i(
                "OplusTapProbe registrato=%s (name=%s, type=%d, stringType=%s, reportingMode=%d)",
                ok,
                tapSensor.name,
                tapSensor.type,
                tapSensor.stringType,
                tapSensor.reportingMode
            )
            usingHardwareTap = ok
        } ?: Timber.i("OplusTapProbe: sensore 33171077 non presente su questo device")

        var anyRegistered = usingHardwareTap
        if (!usingHardwareTap) {
            accelerometer?.let { acc ->
                val ok = sensorManager.registerListener(this, acc, ACCEL_SAMPLING_US)
                Timber.i("Fallback accelerometro registrato=%s (%s, 100Hz)", ok, acc.name)
                anyRegistered = anyRegistered || ok
            }
        } else {
            Timber.i("Modalità risparmio batteria attiva: uso esclusivo sensore hardware tap_detect")
        }

        if (anyRegistered) {
            pocketGate.start()
            if (!usingHardwareTap) {
                shakeGate.start()
            }
            sensorsRegistered = true
        } else {
            Timber.e("Nessun sensore registrabile per DoubleTapDetector.")
        }
    }

    private fun unregisterSensors() {
        if (sensorsRegistered) {
            try {
                sensorManager.unregisterListener(this)
            } catch (e: Exception) {
                Timber.e(e, "Errore unregister sensor listener")
            }
            sensorsRegistered = false
        }
        pocketGate.stop()
        shakeGate.stop()
        resetDetectionState()
    }

    private fun resetDetectionState() {
        accelInitialized = false
        lastAccelEventMs = 0L
        firstPeakTimeMs = 0L
        hadQuietAfterFirstPeak = false
    }

    // ========================================================================
    // SensorEventListener
    // ========================================================================

    override fun onSensorChanged(event: SensorEvent) {
        if (!_isRunning || !sensorsRegistered) return

        when {
            event.sensor.type == Sensor.TYPE_ACCELEROMETER -> onAccelerometerChanged(event)
            event.sensor.type == OPLUS_BACK_TAP_SENSOR_TYPE ||
                event.sensor == oplusBackTapSensor -> {
                val tapValue = event.values.firstOrNull() ?: 0f
                Timber.i(
                    "OplusTapProbe EVENTO RICEVUTO! value0=%.1f values=%s accuracy=%d ts=%d",
                    tapValue,
                    event.values.contentToString(),
                    event.accuracy,
                    event.timestamp
                )
                if (tapValue >= 2.0f) {
                    evaluateGatesAndTrigger("oplus_tap_detect")
                }
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        Timber.d("Accuratezza sensore ${sensor.name} cambiata: $accuracy")
    }

    private fun onAccelerometerChanged(event: SensorEvent) {
        val values = event.values
        val now = SystemClock.elapsedRealtime()

        // Se è passato troppo tempo dall'ultimo campione, riallineiamo il filtro gravità
        if (!accelInitialized || (lastAccelEventMs != 0L && now - lastAccelEventMs > 500L)) {
            gravity[0] = values[0]
            gravity[1] = values[1]
            gravity[2] = values[2]
            accelInitialized = true
            lastAccelEventMs = now
            return
        }
        lastAccelEventMs = now

        for (i in 0..2) {
            gravity[i] = alpha * gravity[i] + (1f - alpha) * values[i]
            linearAcceleration[i] = values[i] - gravity[i]
        }

        val x = linearAcceleration[0]
        val y = linearAcceleration[1]
        val z = linearAcceleration[2]
        val magnitude = sqrt(x * x + y * y + z * z)

        if (firstPeakTimeMs != 0L) {
            val elapsed = now - firstPeakTimeMs
            if (elapsed > MAX_INTERVAL_MS) {
                firstPeakTimeMs = 0L
                hadQuietAfterFirstPeak = false
            } else if (elapsed >= 25L && magnitude < thresholdAccel * 0.55f) {
                hadQuietAfterFirstPeak = true
            }
        }

        if (magnitude >= CANDIDATE_LOG_MIN_ACCEL) {
            Timber.d(
                "TapAccel sample mag=%.2f threshold=%.2f firstPeakDt=%d quiet=%s",
                magnitude,
                thresholdAccel,
                if (firstPeakTimeMs == 0L) -1L else now - firstPeakTimeMs,
                hadQuietAfterFirstPeak
            )
        }

        if (magnitude > thresholdAccel) {
            if (firstPeakTimeMs == 0L) {
                firstPeakTimeMs = now
                hadQuietAfterFirstPeak = false
            } else {
                val elapsed = now - firstPeakTimeMs
                if (elapsed >= MIN_INTERVAL_MS && elapsed <= MAX_INTERVAL_MS && hadQuietAfterFirstPeak) {
                    Timber.i("DoubleTap candidato su accelerometro: mag=%.2f, dt=%dms", magnitude, elapsed)
                    firstPeakTimeMs = 0L
                    hadQuietAfterFirstPeak = false
                    evaluateGatesAndTrigger("accelerometer")
                } else if (elapsed > MAX_INTERVAL_MS) {
                    firstPeakTimeMs = now
                    hadQuietAfterFirstPeak = false
                }
            }
        }
    }

    private fun evaluateGatesAndTrigger(source: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastTriggerTimeMs < COOLDOWN_AFTER_TRIGGER_MS) {
            Timber.d("Doppio tap ignorato per cooldown (source=$source)")
            return
        }

        val verdict = gateChain.evaluateAll(appContext)
        if (verdict is GateVerdict.Block) {
            Timber.i("Doppio tap bloccato da gate (%s): %s", source, verdict.reason)
            return
        }

        lastTriggerTimeMs = now
        Timber.i("DOPPIO TAP CONFERMATO! source=%s", source)
        vibrateShort()
        onDoubleTapCallback?.invoke()
    }

    private fun observeSensitivityChanges() {
        settingsJob = scope.launch {
            settingsDataStore.doubleTapSensitivity.collect { value ->
                sensitivity = value.coerceIn(0f, 1f)
                recalculateThreshold()
                Timber.d("Sensibilità aggiornata: %.2f -> soglia %.2f m/s^2", sensitivity, thresholdAccel)
            }
        }
    }

    private fun recalculateThreshold() {
        // 0.0 -> 14 m/s^2 (meno sensibile), 0.5 -> 9 m/s^2, 1.0 -> 4 m/s^2 (molto sensibile)
        thresholdAccel = (14.0f - (sensitivity * 10.0f)).coerceIn(4.0f, 14.0f)
    }

    private fun vibrateShort() {
        try {
            vibrator?.vibrate(VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) {
            Timber.e(e, "Impossibile attivare feedback aptico")
        }
    }
}
