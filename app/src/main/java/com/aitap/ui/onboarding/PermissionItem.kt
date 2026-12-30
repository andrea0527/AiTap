package com.aitap.ui.onboarding

/**
 * Descrive un singolo permesso richiesto nell'onboarding M1.
 *
 * Ogni item mappa un permesso Android (o una condizione di sistema ColorOS)
 * a una schermata di onboarding con spiegazione, rationale e azione di attivazione.
 *
 * @param name nome leggibile del permesso (es. "Accessibilità")
 * @param description spiegazione per l'utente del perché è necessario
 * @param androidPermission stringa del permesso Android (se applicabile)
 * @param settingsAction azione Intent per aprire le impostazioni di sistema pertinenti
 * @param isOptional se true, l'utente può saltare il permesso con avviso
 */
data class PermissionItem(
    val name: String,
    val description: String,
    val androidPermission: String? = null,
    val settingsAction: String? = null,
    val isOptional: Boolean = false
)
