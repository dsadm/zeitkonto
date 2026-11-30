package de.dsadm.zeitkonto.data.backup

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Bekannte Fehler bekommen eigene, übersetzte Texte statt der Exception-Meldung. */
class FehlerInfoTest {
    @Test
    fun `Bekannte Exceptions werden eigenen Gruenden zugeordnet`() {
        assertThat(FehlerInfo.aus(PasswortNoetigException())).isEqualTo(FehlerInfo(FehlerGrund.PASSWORT_NOETIG))
        assertThat(FehlerInfo.aus(FalschesPasswortException())).isEqualTo(FehlerInfo(FehlerGrund.FALSCHES_PASSWORT))
        assertThat(FehlerInfo.aus(BackupVersionException(9, 3))).isEqualTo(FehlerInfo(FehlerGrund.NEUERE_VERSION))
        assertThat(FehlerInfo.aus(SicherungsFehler(FehlerGrund.SERVER, "503"))).isEqualTo(FehlerInfo(FehlerGrund.SERVER, "503"))
    }

    @Test
    fun `Neue Gruende ueberstehen das Speichern als Text`() {
        val info = FehlerInfo(FehlerGrund.FALSCHES_PASSWORT)
        assertThat(FehlerInfo.ausText(info.alsText())).isEqualTo(info)
    }
}
