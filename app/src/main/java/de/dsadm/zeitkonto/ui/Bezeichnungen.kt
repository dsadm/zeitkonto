package de.dsadm.zeitkonto.ui

import androidx.annotation.StringRes
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.feiertage.FeiertagArt
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Bundesland
import de.dsadm.zeitkonto.domain.model.Sondertagregel
import de.dsadm.zeitkonto.domain.model.Umfang

/** Zuordnung der Domain-Enums zu String-Ressourcen (keine Hardcodes in der UI). */
@get:StringRes
val Bundesland.bezeichnung: Int
    get() = when (this) {
        Bundesland.BADEN_WUERTTEMBERG -> R.string.bl_baden_wuerttemberg
        Bundesland.BAYERN -> R.string.bl_bayern
        Bundesland.BERLIN -> R.string.bl_berlin
        Bundesland.BRANDENBURG -> R.string.bl_brandenburg
        Bundesland.BREMEN -> R.string.bl_bremen
        Bundesland.HAMBURG -> R.string.bl_hamburg
        Bundesland.HESSEN -> R.string.bl_hessen
        Bundesland.MECKLENBURG_VORPOMMERN -> R.string.bl_mecklenburg_vorpommern
        Bundesland.NIEDERSACHSEN -> R.string.bl_niedersachsen
        Bundesland.NORDRHEIN_WESTFALEN -> R.string.bl_nordrhein_westfalen
        Bundesland.RHEINLAND_PFALZ -> R.string.bl_rheinland_pfalz
        Bundesland.SAARLAND -> R.string.bl_saarland
        Bundesland.SACHSEN -> R.string.bl_sachsen
        Bundesland.SACHSEN_ANHALT -> R.string.bl_sachsen_anhalt
        Bundesland.SCHLESWIG_HOLSTEIN -> R.string.bl_schleswig_holstein
        Bundesland.THUERINGEN -> R.string.bl_thueringen
    }

@get:StringRes
val FeiertagArt.bezeichnung: Int
    get() = when (this) {
        FeiertagArt.NEUJAHR -> R.string.ft_neujahr
        FeiertagArt.HEILIGE_DREI_KOENIGE -> R.string.ft_heilige_drei_koenige
        FeiertagArt.FRAUENTAG -> R.string.ft_frauentag
        FeiertagArt.KARFREITAG -> R.string.ft_karfreitag
        FeiertagArt.OSTERSONNTAG -> R.string.ft_ostersonntag
        FeiertagArt.OSTERMONTAG -> R.string.ft_ostermontag
        FeiertagArt.TAG_DER_ARBEIT -> R.string.ft_tag_der_arbeit
        FeiertagArt.TAG_DER_BEFREIUNG -> R.string.ft_tag_der_befreiung
        FeiertagArt.CHRISTI_HIMMELFAHRT -> R.string.ft_christi_himmelfahrt
        FeiertagArt.PFINGSTSONNTAG -> R.string.ft_pfingstsonntag
        FeiertagArt.PFINGSTMONTAG -> R.string.ft_pfingstmontag
        FeiertagArt.FRONLEICHNAM -> R.string.ft_fronleichnam
        FeiertagArt.AUGSBURGER_FRIEDENSFEST -> R.string.ft_augsburger_friedensfest
        FeiertagArt.MARIAE_HIMMELFAHRT -> R.string.ft_mariae_himmelfahrt
        FeiertagArt.WELTKINDERTAG -> R.string.ft_weltkindertag
        FeiertagArt.TAG_DER_DEUTSCHEN_EINHEIT -> R.string.ft_tag_der_deutschen_einheit
        FeiertagArt.REFORMATIONSTAG -> R.string.ft_reformationstag
        FeiertagArt.ALLERHEILIGEN -> R.string.ft_allerheiligen
        FeiertagArt.BUSS_UND_BETTAG -> R.string.ft_buss_und_bettag
        FeiertagArt.ERSTER_WEIHNACHTSTAG -> R.string.ft_erster_weihnachtstag
        FeiertagArt.ZWEITER_WEIHNACHTSTAG -> R.string.ft_zweiter_weihnachtstag
    }

@get:StringRes
val AbwesenheitsTyp.bezeichnung: Int
    get() = when (this) {
        AbwesenheitsTyp.URLAUB -> R.string.abw_urlaub
        AbwesenheitsTyp.GLEITTAG -> R.string.abw_gleittag
        AbwesenheitsTyp.KRANK -> R.string.abw_krank
        AbwesenheitsTyp.KIND_KRANK -> R.string.abw_kind_krank
        AbwesenheitsTyp.SONDERURLAUB -> R.string.abw_sonderurlaub
        AbwesenheitsTyp.DIENSTREISE -> R.string.abw_dienstreise
        AbwesenheitsTyp.SCHULUNG -> R.string.abw_schulung
    }

@get:StringRes
val Umfang.bezeichnung: Int
    get() = when (this) {
        Umfang.GANZ -> R.string.umfang_ganz
        Umfang.HALB -> R.string.umfang_halb
    }

@get:StringRes
val Sondertagregel.bezeichnung: Int
    get() = when (this) {
        Sondertagregel.HALBER_TAG -> R.string.sondertag_halber_tag
        Sondertagregel.GANZER_TAG -> R.string.sondertag_ganzer_tag
        Sondertagregel.FREI -> R.string.sondertag_frei
    }
