package de.dsadm.zeitkonto.ui.common

import de.dsadm.zeitkonto.data.repository.Zeitgeber
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Liefert sofort und danach periodisch den aktuellen Zeitpunkt (für Live-Anzeigen). */
fun ticker(zeit: Zeitgeber, intervallMillis: Long = 30_000): Flow<java.time.Instant> = flow {
    while (true) {
        emit(zeit.jetzt())
        delay(intervallMillis)
    }
}
