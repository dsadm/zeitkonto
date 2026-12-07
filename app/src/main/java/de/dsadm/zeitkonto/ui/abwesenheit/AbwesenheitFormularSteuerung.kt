package de.dsadm.zeitkonto.ui.abwesenheit

import androidx.lifecycle.SavedStateHandle
import de.dsadm.zeitkonto.data.repository.AbwesenheitRepository
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.Ersetzung
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import de.dsadm.zeitkonto.ui.common.Entwurf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** Eingaben des Formulars für den SavedStateHandle (ohne Vorschau, Fehler und Speichern-Sperre). */
@Serializable
internal data class AbwesenheitEntwurf(
    val typ: String,
    val von: String?,
    val bis: String?,
    val umfang: String,
    val stundenText: String,
    val notiz: String,
    val typWaehlbar: Boolean,
    val ersetztSchluessel: String?,
    val ersetztIstBlock: Boolean,
    val geaendert: Boolean = false,
    val fehlerZeigen: Boolean = false,
) {
    fun formular() = AbwesenheitFormular(
        typ = AbwesenheitsTyp.valueOf(typ),
        von = von?.let(LocalDate::parse),
        bis = bis?.let(LocalDate::parse),
        umfang = Umfang.valueOf(umfang),
        stundenText = stundenText,
        notiz = notiz,
        typWaehlbar = typWaehlbar,
        ersetzt = ersetztSchluessel?.let { Ersetzung(it, ersetztIstBlock) },
        geaendert = geaendert,
        fehlerZeigen = fehlerZeigen,
    )

    companion object {
        fun aus(f: AbwesenheitFormular) = AbwesenheitEntwurf(
            f.typ.name, f.von?.toString(), f.bis?.toString(), f.umfang.name, f.stundenText, f.notiz, f.typWaehlbar,
            f.ersetzt?.schluessel, f.ersetzt?.istBlock ?: false, f.geaendert, f.fehlerZeigen,
        )
    }
}

/**
 * Das Abwesenheits-Formular eines Screens (Urlaub, Tag, Zeitkonto): hält die Roheingabe,
 * leitet Vorschau und Validierung aus dem aktuellen Datenstand ab und speichert – beim Ändern
 * ersetzt das Speichern die bisherige Fassung in einem Schritt. Ein offenes Formular übersteht das
 * Beenden des Prozesses (Eingaben im [SavedStateHandle]).
 */
class AbwesenheitFormularSteuerung(
    private val scope: CoroutineScope,
    handle: SavedStateHandle,
    private val kontoRepository: KontoRepository,
    private val repository: AbwesenheitRepository,
) {
    private val roh = Entwurf(handle, SCHLUESSEL, AbwesenheitEntwurf.serializer(), AbwesenheitEntwurf::aus, AbwesenheitEntwurf::formular)

    /** Roheingabe; in den UI-State kommt sie über [anzeige]. */
    val eingabe: StateFlow<AbwesenheitFormular?> = roh.fluss

    /** Formular mit Vorschau und Validierung für den Datenstand von [konto]. */
    fun anzeige(eingabe: AbwesenheitFormular?, konto: Zeitkonto): AbwesenheitFormular? =
        eingabe?.let { AbwesenheitFormularLogik.aktualisiere(it, konto) }

    fun oeffnen(formular: AbwesenheitFormular) {
        roh.wert = formular
    }

    fun aendern(aenderung: (AbwesenheitFormular) -> AbwesenheitFormular) {
        roh.aendern { f -> f?.let(aenderung)?.copy(geaendert = true) }
    }

    fun schliessen() {
        roh.wert = null
    }

    fun speichern() {
        val eingabe = roh.wert ?: return
        if (eingabe.speichert) return
        // Synchron sperren, bevor die Coroutine startet: ein zweiter Tipp sieht die Sperre schon
        roh.wert = eingabe.copy(speichert = true)
        scope.launch {
            if (AbwesenheitFormularLogik.speichereAktuell(eingabe, kontoRepository, repository)) {
                roh.wert = null
            } else {
                // Ungültig: ab jetzt zeigt das Formular, was fehlt
                roh.aendern { f -> f?.copy(speichert = false, fehlerZeigen = true) }
            }
        }
    }

    private companion object {
        const val SCHLUESSEL = "abwesenheit_formular"
    }
}
