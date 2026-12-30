package com.aitap.services.doubletap.gates

import android.content.Context
import android.os.PowerManager
import android.os.Build

/**
 * Gate: blocca il doppio tap se lo schermo è spento.
 *
 * Su Android 10+ (API 29+) si usa [PowerManager.isInteractive].
 * Su versioni precedenti si può usare [PowerManager.isScreenOn] (deprecato).
 *
 * Questo evita falsi positivi quando il telefono giace su un tavolo o in tasca
 * con lo schermo spento e subisce urti accidentali.
 */
class ScreenOffGate(private val context: Context) : Gate {

    override val name: String = "ScreenOffGate"

    override fun evaluate(context: Context): GateVerdict {
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager

        val screenOff = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // API 30+: isInteractive è il metodo corretto per sapere se lo schermo è acceso e sbloccato
            !powerManager.isInteractive
        } else {
            // API < 30: fallback su isScreenOn
            !powerManager.isScreenOn
        }

        return if (screenOff) {
            GateVerdict.Block("Schermo spento: doppio tap ignorato")
        } else {
            GateVerdict.Pass
        }
    }
}
