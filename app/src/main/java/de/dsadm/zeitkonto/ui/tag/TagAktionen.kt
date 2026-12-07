package de.dsadm.zeitkonto.ui.tag

import de.dsadm.zeitkonto.domain.model.Abwesenheit
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.ui.abwesenheit.AbwesenheitFormular

/**
 * Was der Tag-Screen auslösen kann. Der Screen kennt nur [TagUiState] und diese Aktionen – nicht
 * das ViewModel –, sodass er sich mit festem Zustand und einer aufzeichnenden Attrappe testen lässt.
 */
interface TagAktionen {
    fun setzeHomeoffice(an: Boolean)

    // Buchungen und ihr Editor
    fun buchungNeu(typ: BuchungsTyp)
    fun buchungBearbeiten(id: String)
    fun editorAendern(aenderung: (BuchungEditor) -> BuchungEditor)
    fun editorSchliessen()
    fun editorSpeichern()
    fun buchungLoeschenAnfragen(id: String)

    // Abwesenheiten
    fun abwesenheitNeu()
    fun formularAendern(aenderung: (AbwesenheitFormular) -> AbwesenheitFormular)
    fun formularSchliessen()
    fun formularSpeichern()
    fun abwesenheitLoeschenAnfragen(a: Abwesenheit)

    // Rückfrage vor dem Löschen
    fun loeschenAbbrechen()
    fun loeschenBestaetigen()
}
