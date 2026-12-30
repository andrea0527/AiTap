package com.aitap.domain.usecase

/**
 * Use case: creazione evento calendario da analisi AI.
 *
 * Implementato in M5 (CalendarContract.Events o Intent.ACTION_INSERT).
 */
interface CreateCalendarEventUseCase {

    suspend fun insert(title: String, startMillis: Long, endMillis: Long, location: String?): Boolean
}
