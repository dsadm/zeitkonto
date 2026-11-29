package de.dsadm.zeitkonto.domain.export

import de.dsadm.zeitkonto.domain.TestDaten
import de.dsadm.zeitkonto.domain.TestDaten.abwesenheit
import de.dsadm.zeitkonto.domain.TestDaten.buchung
import de.dsadm.zeitkonto.domain.TestDaten.d
import de.dsadm.zeitkonto.domain.TestDaten.h
import de.dsadm.zeitkonto.domain.feiertage.FeiertagArt
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.BuchungsTyp
import de.dsadm.zeitkonto.domain.model.Tagesinfo
import de.dsadm.zeitkonto.domain.rechner.KontoDaten
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.LocalTime

class AuswertungTest {
    private val modell = TestDaten.modell(d("2026-01-01"))
    private val einst = TestDaten.einstellungen(d("2026-01-01"))

    @Test
    fun `Homeoffice-Tage eines Jahres mit Arbeitszeit`() {
        val buchungen = listOf(
            buchung(d("2026-03-02"), "08:00", "16:30"),
            buchung(d("2026-03-02"), "12:00", "12:30", BuchungsTyp.PAUSE),
        )
        val infos = listOf(
            Tagesinfo("1", d("2026-03-02"), true),
            Tagesinfo("2", d("2026-03-03"), true),
            Tagesinfo("3", d("2026-03-04"), false),
            Tagesinfo("4", d("2025-12-31"), true),
        )
        val konto = Zeitkonto(KontoDaten(einst, listOf(modell), buchungen, listOf(abwesenheit(d("2026-03-03"), AbwesenheitsTyp.KRANK)), infos))
        val tage = Auswertung.homeofficeTage(konto, 2026)
        assertEquals(listOf(d("2026-03-02"), d("2026-03-03")), tage.map { it.datum })
        assertEquals(h(8), tage[0].arbeitszeit)
        assertEquals(AbwesenheitsTyp.KRANK, tage[1].abwesenheit)
    }

    @Test
    fun `Tagesauswertung mit Beginn, Ende, Pausen, Feiertag und Notizen`() {
        val vormittag = buchung(d("2026-06-03"), "07:00", "11:00").copy(notiz = "Kunde A")
        val nachmittag = buchung(d("2026-06-03"), "11:45", "16:00")
        val konto = Zeitkonto(KontoDaten(einst, listOf(modell), listOf(vormittag, nachmittag)))
        val zeilen = Auswertung.tage(konto, listOf(vormittag, nachmittag), d("2026-06-03"), d("2026-06-04"))
        val mi = zeilen[0]
        assertEquals(LocalTime.of(7, 0), mi.beginn)
        assertEquals(LocalTime.of(16, 0), mi.ende)
        assertEquals(Duration.ofMinutes(45), mi.pause)
        assertEquals(h(8, 15), mi.arbeitszeit)
        assertEquals(Duration.ofMinutes(15), mi.saldo)
        assertEquals(listOf("Kunde A"), mi.notizen)
        val fronleichnam = zeilen[1]
        assertEquals(FeiertagArt.FRONLEICHNAM, fronleichnam.feiertag)
        assertNull(fronleichnam.beginn)
        assertEquals(Duration.ZERO, fronleichnam.soll)
    }
}
