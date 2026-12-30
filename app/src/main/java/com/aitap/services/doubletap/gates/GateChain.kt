package com.aitap.services.doubletap.gates

import android.content.Context
import timber.log.Timber

/**
 * Esegue una sequenza di [Gate] in ordine. Il primo gate che restituisce
 * [GateVerdict.Block] ferma la catena e restituisce il blocco.
 *
 * Se tutti i gate restituiscono [GateVerdict.Pass], il rilevamento è autorizzato.
 */
class GateChain(private val gates: List<Gate>) {

    /**
     * Valuta tutti i gate contro il contesto corrente.
     *
     * @return il primo [GateVerdict.Block] incontrato, altrimenti [GateVerdict.Pass].
     */
    fun evaluateAll(context: Context): GateVerdict {
        for (gate in gates) {
            val verdict = gate.evaluate(context)
            if (verdict is GateVerdict.Block) {
                Timber.d("Gate bloccato: ${gate.name} - motivo: ${verdict.reason}")
                return verdict
            }
        }
        return GateVerdict.Pass
    }
}
