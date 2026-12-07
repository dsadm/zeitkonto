package de.dsadm.zeitkonto.ui.common

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * Ein offenes Formular, das das Beenden des Prozesses übersteht: Jede Änderung landet zusätzlich als
 * JSON im [SavedStateHandle]; nach dem Neustart ist das Formular mit den Eingaben wieder offen.
 *
 * Gesichert wird nur der Entwurf [E] (Eingaben, einfache Typen) – keine abgeleiteten Werte wie
 * Vorschau, Fehler oder „speichert“, und nie Passwörter. Ein unlesbarer Entwurf gilt als geschlossen.
 */
class Entwurf<T : Any, E>(
    private val handle: SavedStateHandle,
    private val schluessel: String,
    private val serializer: KSerializer<E>,
    private val zuEntwurf: (T) -> E,
    private val ausEntwurf: (E) -> T,
) {
    private val zustand = MutableStateFlow(
        handle.get<String>(schluessel)?.let { json ->
            runCatching { ausEntwurf(Json.decodeFromString(serializer, json)) }.getOrNull()
        },
    )

    val fluss: StateFlow<T?> = zustand.asStateFlow()

    var wert: T?
        get() = zustand.value
        set(neu) {
            zustand.value = neu
            sichern(neu)
        }

    fun aendern(aenderung: (T?) -> T?) {
        wert = aenderung(zustand.value)
    }

    private fun sichern(neu: T?) {
        if (neu == null) {
            handle.remove<String>(schluessel)
        } else {
            handle[schluessel] = Json.encodeToString(serializer, zuEntwurf(neu))
        }
    }
}
