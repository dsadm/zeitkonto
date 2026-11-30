package de.dsadm.zeitkonto.data.repository

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Liefert Zeit und Zeitzone; in Tests ersetzbar. */
interface Zeitgeber {
    fun jetzt(): Instant
    fun zone(): ZoneId
    fun heute(): LocalDate = jetzt().atZone(zone()).toLocalDate()
}

fun interface IdGenerator {
    fun neu(): String
}
