package com.aitap.services.doubletap.gates

import android.content.Context
import android.media.AudioManager
import android.telephony.TelephonyManager
import timber.log.Timber

/**
 * Gate: blocca il doppio tap durante una chiamata telefonica.
 *
 * Evita falsi positivi quando il telefono è all'orecchio o in vivavoce
 * e subisce movimenti accidentali.
 *
 * Implementazione:
 * - [AudioManager.getMode()] == MODE_IN_CALL indica che siamo in chiamata.
 * - In alternativa [TelephonyManager.callState] richiede il permesso
 *   READ_PHONE_STATE (dichiarato in Manifest per app personale).
 */
class CallGate(private val context: Context) : Gate {

    override val name: String = "CallGate"

    override fun evaluate(context: Context): GateVerdict {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

        // Modalità in chiamata (rilevabile senza permessi speciali su molte ROM)
        val inCallByAudio = audioManager.mode == AudioManager.MODE_IN_CALL

        // TelephonyManager come conferma opzionale (se permesso concesso)
        var inCallByTelephony = false
        try {
            val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            val callState = telephonyManager.callState
            inCallByTelephony = callState == TelephonyManager.CALL_STATE_OFFHOOK ||
                                callState == TelephonyManager.CALL_STATE_RINGING
        } catch (e: SecurityException) {
            Timber.d("CallGate: permesso READ_PHONE_STATE non concesso, uso solo AudioManager")
        }

        val inCall = inCallByAudio || inCallByTelephony

        return if (inCall) {
            GateVerdict.Block("Chiamata in corso: doppio tap ignorato")
        } else {
            GateVerdict.Pass
        }
    }
}
