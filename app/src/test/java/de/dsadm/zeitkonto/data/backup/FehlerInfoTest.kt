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
    fun `Rohe Exception-Texte werden nie zum Detail`() {
        assertThat(FehlerInfo.aus(java.net.UnknownHostException("Unable to resolve host \"nas.local\"")))
            .isEqualTo(FehlerInfo(FehlerGrund.NICHT_ERREICHBAR))
        assertThat(FehlerInfo.aus(IllegalStateException("boom"))).isEqualTo(FehlerInfo(FehlerGrund.UNBEKANNT))
    }

    @Test
    fun `Gespeicherte Rohtexte aelterer Versionen fallen beim Lesen weg`() {
        assertThat(FehlerInfo.ausText("NICHT_ERREICHBAR|Unable to resolve host")).isEqualTo(FehlerInfo(FehlerGrund.NICHT_ERREICHBAR))
        assertThat(FehlerInfo.ausText("UNBEKANNT|java.lang.IllegalStateException: boom")).isEqualTo(FehlerInfo(FehlerGrund.UNBEKANNT))
        assertThat(FehlerInfo.ausText("irgendein alter Text")).isEqualTo(FehlerInfo(FehlerGrund.UNBEKANNT))
        // Sprachneutrale Details bleiben
        assertThat(FehlerInfo.ausText("SERVER|503")).isEqualTo(FehlerInfo(FehlerGrund.SERVER, "503"))
        assertThat(FehlerInfo.ausText("ZU_GROSS|20 MB")).isEqualTo(FehlerInfo(FehlerGrund.ZU_GROSS, "20 MB"))
    }

    @Test
    fun `Wiederholt wird nur bei Netz und Serverfehler 5xx`() {
        assertThat(FehlerInfo(FehlerGrund.NICHT_ERREICHBAR).wiederholbar).isTrue()
        assertThat(FehlerInfo(FehlerGrund.SERVER, "500").wiederholbar).isTrue()
        assertThat(FehlerInfo(FehlerGrund.SERVER, "503").wiederholbar).isTrue()
        assertThat(FehlerInfo(FehlerGrund.SERVER, "403").wiederholbar).isFalse()
        assertThat(FehlerInfo(FehlerGrund.SERVER, "404").wiederholbar).isFalse()
        assertThat(FehlerInfo(FehlerGrund.ANMELDUNG, "401").wiederholbar).isFalse()
        assertThat(FehlerInfo(FehlerGrund.SCHLUESSEL).wiederholbar).isFalse()
        assertThat(FehlerInfo(FehlerGrund.WEBDAV_PASSWORT).wiederholbar).isFalse()
        assertThat(FehlerInfo(FehlerGrund.KEIN_ZUGRIFF).wiederholbar).isFalse()
        assertThat(FehlerInfo(FehlerGrund.UNBEKANNT).wiederholbar).isFalse()
    }

    @Test
    fun `Zertifikatsfehler sind kein Netzproblem und werden nicht wiederholt`() {
        val info = FehlerInfo.aus(javax.net.ssl.SSLHandshakeException("PKIX path building failed"))
        assertThat(info).isEqualTo(FehlerInfo(FehlerGrund.ZERTIFIKAT))
        assertThat(info.wiederholbar).isFalse()
        assertThat(FehlerInfo.ausText(info.alsText())).isEqualTo(info)
    }

    @Test
    fun `Neue Gruende ueberstehen das Speichern als Text`() {
        val info = FehlerInfo(FehlerGrund.FALSCHES_PASSWORT)
        assertThat(FehlerInfo.ausText(info.alsText())).isEqualTo(info)
    }
}
