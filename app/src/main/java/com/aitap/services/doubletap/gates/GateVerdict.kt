package com.aitap.services.doubletap.gates

/**
 * Esito della valutazione di un singolo gate anti-falso positivo.
 *
 * Pass: il gate consente il proseguimento del rilevamento.
 * Block: il gate blocca il rilevamento e fornisce il motivo (utile per log/debug).
 */
sealed class GateVerdict {
    object Pass : GateVerdict()
    data class Block(val reason: String) : GateVerdict()
}
