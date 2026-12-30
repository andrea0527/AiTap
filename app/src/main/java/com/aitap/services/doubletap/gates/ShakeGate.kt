package com.aitap.services.doubletap.gates

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import timber.log.Timber
import kotlin.math.sqrt

/**
 * Gate: blocca il doppio tap se il giroscopio rileva uno scuotimento continuo
 * (shake) piuttosto che un tap secco sul retro.
 */
class ShakeGate(context: Context) : Gate, SensorEventListener {

    override val name: String = "ShakeGate"

    private val sensorManager =
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gyroscope: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    @Volatile
    private var isShaking = false
    @Volatile
    private var isRegistered = false

    private var angularVelocitySum = 0f
    private var sampleCount = 0
    private var windowStartNs = 0L

    companion object {
        // Soglia: velocità angolare media > 5 rad/s indica shake continuo
        private const val SHAKE_THRESHOLD = 5.0f
        private const val WINDOW_NS = 300_000_000L // 300 ms
    }

    fun start() {
        val sensor = gyroscope ?: return
        if (isRegistered) return
        sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        isRegistered = true
    }

    fun stop() {
        if (!isRegistered) return
        try {
            sensorManager.unregisterListener(this)
        } catch (e: Exception) {
            Timber.e(e, "Errore rilascio listener giroscopio (ShakeGate)")
        } finally {
            isRegistered = false
            isShaking = false
            angularVelocitySum = 0f
            sampleCount = 0
            windowStartNs = 0L
        }
    }

    override fun evaluate(context: Context): GateVerdict {
        return if (isShaking) {
            GateVerdict.Block("Shake continuo rilevato: doppio tap ignorato")
        } else {
            GateVerdict.Pass
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_GYROSCOPE) return

        val vx = event.values[0]
        val vy = event.values[1]
        val vz = event.values[2]
        val angularSpeed = sqrt(vx * vx + vy * vy + vz * vz)

        if (windowStartNs == 0L) {
            windowStartNs = event.timestamp
        }

        angularVelocitySum += angularSpeed
        sampleCount++

        if (event.timestamp - windowStartNs >= WINDOW_NS && sampleCount > 0) {
            val avg = angularVelocitySum / sampleCount
            isShaking = avg > SHAKE_THRESHOLD
            angularVelocitySum = 0f
            sampleCount = 0
            windowStartNs = event.timestamp
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

    fun release() = stop()
}
