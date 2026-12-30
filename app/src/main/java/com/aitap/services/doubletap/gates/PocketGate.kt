package com.aitap.services.doubletap.gates

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import timber.log.Timber

/**
 * Gate: blocca il doppio tap se il sensore di prossimità rileva il telefono
 * coperto (es. in tasca o in borsa).
 */
class PocketGate(context: Context) : Gate, SensorEventListener {

    override val name: String = "PocketGate"

    private val sensorManager =
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val proximitySensor: Sensor? =
        sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)

    @Volatile
    private var isProximityCovered = false

    @Volatile
    private var isRegistered = false

    fun start() {
        val sensor = proximitySensor ?: return
        if (isRegistered) return
        sensorManager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        isRegistered = true
    }

    fun stop() {
        if (!isRegistered) return
        try {
            sensorManager.unregisterListener(this)
        } catch (e: Exception) {
            Timber.e(e, "Errore rilascio listener prossimità")
        } finally {
            isRegistered = false
            isProximityCovered = false
        }
    }

    override fun evaluate(context: Context): GateVerdict {
        if (proximitySensor == null || !isRegistered) return GateVerdict.Pass

        return if (isProximityCovered) {
            GateVerdict.Block("Prossimità attiva (telefono in tasca): doppio tap ignorato")
        } else {
            GateVerdict.Pass
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        val maxRange = event.sensor.maximumRange
        isProximityCovered = event.values[0] < maxRange
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit

    fun release() = stop()
}
