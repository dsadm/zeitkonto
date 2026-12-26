package de.dsadm.zeitkonto.ui.abwesenheit

import de.dsadm.zeitkonto.data.repository.AbwesenheitRepository
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.domain.rechner.AbwesenheitsEntwurf
import de.dsadm.zeitkonto.domain.rechner.Ersetzung
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import de.dsadm.zeitkonto.ui.common.Formatierung
import java.time.Duration
import java.time.LocalDate

enum class FormularFehler { KEIN_ZEITRAUM, ENDE_VOR_BEGINN, KEINE_ARBEITSTAGE, STUNDEN_UNGUELTIG }

data class AbwesenheitVorschau(
    /** Anzahl der Tage, die eingetragen werden (ohne Wochenenden, freie Tage, Feiertage). */
    val arbeitstage: Int,
    /** Verbrauchte Urlaubstage (nur bei URLAUB; Tage mit vorrangiger Abwesenheit zählen nicht). */
    val urlaubstage: Double,
    /** Abgedeckter Teil des Solls (z. B. Wirkung eines Gleittags auf den Saldo). */
    val soll: Duration,
)

/** Zustand des Dialogs „Abwesenheit eintragen“ bzw. „Gleittag planen“. */
data class AbwesenheitFormular(
    val typ: AbwesenheitsTyp,
    val von: LocalDate? = null,
    val bis: LocalDate? = null,
    val umfang: Umfang = Umfang.GANZ,
    val stundenText: String = "",
    val notiz: String = "",
    /** false: Typ ist fest vorgegeben (z. B. „Gleittag planen“). */
    val typWaehlbar: Boolean = true,
    val vorschau: AbwesenheitVorschau? = null,
    val fehler: FormularFehler? = null,
    /** Gesetzt beim Ändern: Diese Abwesenheit wird nach dem Speichern entfernt. */
    val ersetzt: Ersetzung? = null,
    /** Speichern läuft: weitere Tipps werden ignoriert (sonst entstünde die Abwesenheit doppelt). */
    val speichert: Boolean = false,
    /** Etwas wurde geändert: Schließen fragt erst nach. */
    val geaendert: Boolean = false,
    /** Speichern wurde versucht: erst dann zeigt das Formular [fehler] an (nicht schon beim Öffnen). */
    val fehlerZeigen: Boolean = false,
) {
    val stundenErfassbar: Boolean get() = typ.wirkung == AbwesenheitsTyp.Wirkung.ARBEITSZEIT
    val speicherbar: Boolean get() = fehler == null && vorschau != null && vorschau.arbeitstage > 0

    /** Fehler am Zeitraum bzw. an den Stunden – nur nach einem Speicherversuch. */
    val zeitraumFehler: FormularFehler? get() = fehler?.takeIf { fehlerZeigen && it != FormularFehler.STUNDEN_UNGUELTIG }
    val stundenFehler: Boolean get() = fehlerZeigen && fehler == FormularFehler.STUNDEN_UNGUELTIG
}

/** Reine Logik des Formulars: Validierung, Vorschau und Speichern. */
object AbwesenheitFormularLogik {

    fun aktualisiere(formular: AbwesenheitFormular, konto: Zeitkonto?): AbwesenheitFormular {
        val von = formular.von
        val bis = formular.bis ?: von
        val stundenOk = !formular.stundenErfassbar || runCatching { Formatierung.parseStunden(formular.stundenText) }.isSuccess
        val fehler = when {
            von == null || bis == null -> FormularFehler.KEIN_ZEITRAUM
            bis.isBefore(von) -> FormularFehler.ENDE_VOR_BEGINN
            !stundenOk -> FormularFehler.STUNDEN_UNGUELTIG
            else -> null
        }
        if (konto == null || von == null || bis == null || bis.isBefore(von)) {
            return formular.copy(vorschau = null, fehler = fehler)
        }
        val stunden = if (formular.stundenErfassbar) runCatching { Formatierung.parseStunden(formular.stundenText) }.getOrNull() else null
        // Dieselben Regeln wie nach dem Speichern: Vorrang (z. B. Krank), halbe Sondertage, ersetzte Fassung
        fun rechne(a: LocalDate, b: LocalDate) =
            konto.vorschau(AbwesenheitsEntwurf(a, b, formular.typ, formular.umfang, stunden), formular.ersetzt)
        // Gleicher Zeitraum beim Ändern: Es bleiben genau die vorhandenen Tage (siehe Repository)
        val bisher = formular.ersetzt?.let { e -> konto.daten.abwesenheiten.filter(e::trifft).map { it.datum } }.orEmpty()
        val vorschau = if (bisher.minOrNull() == von && bisher.maxOrNull() == bis) {
            val jeTag = bisher.map { rechne(it, it) }
            AbwesenheitVorschau(bisher.size, jeTag.sumOf { it.urlaubstage }, jeTag.fold(Duration.ZERO) { s, v -> s + v.freiesSoll })
        } else {
            val v = rechne(von, bis)
            AbwesenheitVorschau(v.tage.size, v.urlaubstage, v.freiesSoll)
        }
        return formular.copy(
            vorschau = vorschau,
            fehler = fehler ?: if (vorschau.arbeitstage == 0) FormularFehler.KEINE_ARBEITSTAGE else null,
        )
    }

    /**
     * Validiert die Roheingabe gegen den aktuellen Datenstand und speichert sie.
     * @return true, wenn gespeichert wurde
     */
    suspend fun speichereAktuell(
        roh: AbwesenheitFormular,
        kontoRepository: KontoRepository,
        repository: AbwesenheitRepository,
    ): Boolean {
        val konto = kontoRepository.aktuellesKonto() ?: return false
        val formular = aktualisiere(roh, konto)
        if (!formular.speicherbar) return false
        speichere(formular, repository)
        return true
    }

    /** Speichert das Formular; gibt die Anzahl angelegter Tage zurück. */
    suspend fun speichere(formular: AbwesenheitFormular, repository: AbwesenheitRepository): Int {
        check(formular.speicherbar) { "Formular ist nicht speicherbar" }
        val von = formular.von!!
        val stunden = if (formular.stundenErfassbar) Formatierung.parseStunden(formular.stundenText) else null
        return repository.eintragen(
            von = von,
            bis = formular.bis ?: von,
            typ = formular.typ,
            umfang = formular.umfang,
            stunden = stunden,
            notiz = formular.notiz.trim().ifEmpty { null },
            ersetzt = formular.ersetzt,
        ).size
    }
}
