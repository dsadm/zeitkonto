package de.dsadm.zeitkonto.ui.abwesenheit

import de.dsadm.zeitkonto.data.repository.AbwesenheitRepository
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Das Abwesenheits-Formular eines Screens (Urlaub, Tag, Zeitkonto): hält die Roheingabe,
 * leitet Vorschau und Validierung aus dem aktuellen Datenstand ab und speichert – beim Ändern
 * ersetzt das Speichern die bisherige Fassung in einem Schritt.
 */
class AbwesenheitFormularSteuerung(
    private val scope: CoroutineScope,
    private val kontoRepository: KontoRepository,
    private val repository: AbwesenheitRepository,
) {
    private val roh = MutableStateFlow<AbwesenheitFormular?>(null)

    /** Roheingabe; in den UI-State kommt sie über [anzeige]. */
    val eingabe: StateFlow<AbwesenheitFormular?> = roh

    /** Formular mit Vorschau und Validierung für den Datenstand von [konto]. */
    fun anzeige(eingabe: AbwesenheitFormular?, konto: Zeitkonto): AbwesenheitFormular? =
        eingabe?.let { AbwesenheitFormularLogik.aktualisiere(it, konto) }

    fun oeffnen(formular: AbwesenheitFormular) {
        roh.value = formular
    }

    fun aendern(aenderung: (AbwesenheitFormular) -> AbwesenheitFormular) {
        roh.update { f -> f?.let(aenderung) }
    }

    fun schliessen() {
        roh.value = null
    }

    fun speichern() {
        val eingabe = roh.value ?: return
        if (eingabe.speichert) return
        // Synchron sperren, bevor die Coroutine startet: ein zweiter Tipp sieht die Sperre schon
        roh.value = eingabe.copy(speichert = true)
        scope.launch {
            if (AbwesenheitFormularLogik.speichereAktuell(eingabe, kontoRepository, repository)) {
                roh.value = null
            } else {
                roh.update { f -> f?.copy(speichert = false) }
            }
        }
    }
}
