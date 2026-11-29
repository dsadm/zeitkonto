package de.dsadm.zeitkonto.domain.model

/** Die 16 Bundesländer mit amtlichem Kürzel. */
enum class Bundesland(val kuerzel: String) {
    BADEN_WUERTTEMBERG("BW"),
    BAYERN("BY"),
    BERLIN("BE"),
    BRANDENBURG("BB"),
    BREMEN("HB"),
    HAMBURG("HH"),
    HESSEN("HE"),
    MECKLENBURG_VORPOMMERN("MV"),
    NIEDERSACHSEN("NI"),
    NORDRHEIN_WESTFALEN("NW"),
    RHEINLAND_PFALZ("RP"),
    SAARLAND("SL"),
    SACHSEN("SN"),
    SACHSEN_ANHALT("ST"),
    SCHLESWIG_HOLSTEIN("SH"),
    THUERINGEN("TH"),
}

/** Behandlung von Heiligabend und Silvester, sofern sie auf einen regulären Arbeitstag fallen. */
enum class Sondertagregel {
    /** Soll = halbes Tagessoll. */
    HALBER_TAG,

    /** Normales Tagessoll. */
    GANZER_TAG,

    /** Soll = 0. */
    FREI,
}

enum class BuchungsTyp { ARBEIT, PAUSE }

enum class Umfang(val faktor: Double) {
    GANZ(1.0),
    HALB(0.5),
}

/**
 * Abwesenheitstypen. [vorrang]: kleinerer Wert = höhere Priorität, wenn an einem Tag
 * mehrere Abwesenheiten eingetragen sind (nur die mit höchster Priorität wird gewertet).
 */
enum class AbwesenheitsTyp(val vorrang: Int, val wirkung: Wirkung) {
    KRANK(0, Wirkung.ERFUELLT),
    KIND_KRANK(1, Wirkung.ERFUELLT),
    SONDERURLAUB(2, Wirkung.ERFUELLT),
    URLAUB(3, Wirkung.ERFUELLT),
    GLEITTAG(4, Wirkung.KEINE_GUTSCHRIFT),
    DIENSTREISE(5, Wirkung.ARBEITSZEIT),
    SCHULUNG(6, Wirkung.ARBEITSZEIT);

    enum class Wirkung {
        /** Tag gilt als erfüllt (Gutschrift = Soll bzw. anteiliges Soll). */
        ERFUELLT,

        /** Soll bleibt bestehen, keine Gutschrift – reduziert den Saldo. */
        KEINE_GUTSCHRIFT,

        /** Zählt als Arbeitszeit; Stunden erfassbar, sonst Tagessoll. */
        ARBEITSZEIT,
    }

    val verbrauchtUrlaub: Boolean get() = this == URLAUB
}
