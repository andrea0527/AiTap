package com.aitap.domain.usecase

/**
 * Contesto sorgente estratto dopo un doppio tap dentro un'app (Flusso B).
 */
data class SourceContext(
    val packageName: String?,
    val appLabel: String?,
    val isHome: Boolean,
    val isBrowser: Boolean,
    val url: String?,
    val isSocial: Boolean
)

/**
 * Use case: estrazione del contesto sorgente (app, URL browser, social).
 *
 * Implementazione: [com.aitap.domain.usecase.ExtractSourceContextUseCaseImpl].
 */
interface ExtractSourceContextUseCase {

    fun extract(): SourceContext
}
