package com.aitap.services.doubletap.gates

import android.content.Context

/**
 * Interfaccia per un gate di filtrazione del doppio tap sul retro.
 *
 * Ogni gate implementa una condizione che, se verificata, impedisce il
 * riconoscimento del doppio tap (false positive).
 *
 * Esempi:
 * - schermo spento
 *   - chiamata telefonica in corso
 * - prossimità attiva (telefono in tasca)
 * - scuotimento continuo (shake)
 */
interface Gate {

    /** Nome leggibile del gate (per debug e log). */
    val name: String

    /**
     * Valuta la condizione del gate.
     *
     * @return [GateVerdict.Pass] se il rilevamento può procedere,
     *         [GateVerdict.Block] con il motivo se deve essere bloccato.
     */
    fun evaluate(context: Context): GateVerdict
}
