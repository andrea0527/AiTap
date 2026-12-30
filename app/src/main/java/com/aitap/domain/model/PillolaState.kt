package com.aitap.domain.model

/**
 * Stati della pillola dinamica ancorata al foro fotocamera (Flusso B).
 *
 * Gli stati guidano colore e testo dell'overlay proprietario (TYPE_ACCESSIBILITY_OVERLAY)
 * e, opzionalmente, le notifiche promosse (Live Updates).
 */
sealed class PillolaState {
    object Idle : PillolaState()
    object Acquisizione : PillolaState()
    object Analisi : PillolaState()
    object EventoTrovato : PillolaState()
    object Salvato : PillolaState()
    object Errore : PillolaState()
}
