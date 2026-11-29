package de.dsadm.zeitkonto.ui.export

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.data.repository.KontoRepository
import de.dsadm.zeitkonto.data.repository.Zeitgeber
import de.dsadm.zeitkonto.domain.export.Arbeitsort
import de.dsadm.zeitkonto.domain.export.Auswertung
import de.dsadm.zeitkonto.domain.export.Monatsabschluss
import de.dsadm.zeitkonto.domain.export.SteuerUebersicht
import de.dsadm.zeitkonto.domain.rechner.Zeitkonto
import de.dsadm.zeitkonto.export.ExportDienst
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Formatierung
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import de.dsadm.zeitkonto.ui.common.Flaeche

enum class ExportArt(val mime: String) {
    HOMEOFFICE_CSV("text/csv"),
    HOMEOFFICE_PDF("application/pdf"),
    ARBEITSZEIT_MONAT_CSV("text/csv"),
    ARBEITSZEIT_JAHR_CSV("text/csv"),
    STEUER_CSV("text/csv"),
    STEUER_PDF("application/pdf"),
    MONATSABSCHLUSS_PDF("application/pdf"),
}

enum class ExportStatus { LAEUFT, FERTIG, FEHLER }

data class ExportUiState(
    val jahr: Int,
    val monat: YearMonth,
    val status: ExportStatus? = null,
    /** Vorschau der Steuerübersicht des gewählten Jahres. */
    val steuer: SteuerUebersicht? = null,
    /** Vorschau des Monatsabschlusses des gewählten Monats. */
    val abschluss: Monatsabschluss? = null,
)

@HiltViewModel
class ExportViewModel @Inject constructor(
    private val dienst: ExportDienst,
    kontoRepository: KontoRepository,
    private val zeit: Zeitgeber,
) : ViewModel() {
    private val zustand = MutableStateFlow(ExportUiState(zeit.heute().year, YearMonth.from(zeit.heute())))
    val uiState: StateFlow<ExportUiState> =
        combine(zustand, kontoRepository.kontoDaten.filterNotNull()) { s, d ->
            val k = Zeitkonto(d)
            val heute = zeit.heute()
            s.copy(
                steuer = Auswertung.steuer(k, d.buchungen, s.jahr, heute),
                abschluss = Auswertung.monatsabschluss(k, d.buchungen, s.monat, heute),
            )
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), zustand.value)

    fun jahr(delta: Int) = zustand.update { it.copy(jahr = it.jahr + delta, status = null) }
    fun monat(delta: Long) = zustand.update { it.copy(monat = it.monat.plusMonths(delta), status = null) }

    /** Vorgeschlagener Dateiname für die Dateiauswahl. */
    fun dateiname(art: ExportArt): String {
        val s = zustand.value
        return when (art) {
            ExportArt.HOMEOFFICE_CSV -> "homeoffice-${s.jahr}.csv"
            ExportArt.HOMEOFFICE_PDF -> "homeoffice-${s.jahr}.pdf"
            ExportArt.ARBEITSZEIT_MONAT_CSV -> "arbeitszeiten-${s.monat}.csv"
            ExportArt.ARBEITSZEIT_JAHR_CSV -> "arbeitszeiten-${s.jahr}.csv"
            ExportArt.STEUER_CSV -> "steuer-${s.jahr}.csv"
            ExportArt.STEUER_PDF -> "steuer-${s.jahr}.pdf"
            ExportArt.MONATSABSCHLUSS_PDF -> "monatsabschluss-${s.monat}.pdf"
        }
    }

    fun exportieren(art: ExportArt, ziel: Uri) {
        val s = zustand.value
        zustand.update { it.copy(status = ExportStatus.LAEUFT) }
        viewModelScope.launch {
            val status = runCatching {
                val inhalt = when (art) {
                    ExportArt.HOMEOFFICE_CSV -> dienst.homeofficeCsv(s.jahr)
                    ExportArt.HOMEOFFICE_PDF -> dienst.homeofficePdf(s.jahr)
                    ExportArt.ARBEITSZEIT_MONAT_CSV -> dienst.arbeitszeitenMonatCsv(s.monat)
                    ExportArt.ARBEITSZEIT_JAHR_CSV -> dienst.arbeitszeitenJahrCsv(s.jahr)
                    ExportArt.STEUER_CSV -> dienst.steuerCsv(s.jahr)
                    ExportArt.STEUER_PDF -> dienst.steuerPdf(s.jahr)
                    ExportArt.MONATSABSCHLUSS_PDF -> dienst.monatsabschlussPdf(s.monat)
                }
                dienst.schreiben(ziel, inhalt)
            }.fold({ ExportStatus.FERTIG }, { ExportStatus.FEHLER })
            zustand.update { it.copy(status = status) }
        }
    }
}

private val MONAT = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.GERMANY)

@Composable
fun ExportRoute(viewModel: ExportViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var art by remember { mutableStateOf(ExportArt.HOMEOFFICE_CSV) }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { viewModel.exportieren(art, it) }
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        uri?.let { viewModel.exportieren(art, it) }
    }
    ExportScreen(state, onJahr = viewModel::jahr, onMonat = viewModel::monat) { gewaehlt ->
        art = gewaehlt
        val name = viewModel.dateiname(gewaehlt)
        if (gewaehlt.mime == "application/pdf") pdf.launch(name) else csv.launch(name)
    }
}

@Composable
fun ExportScreen(state: ExportUiState, onJahr: (Int) -> Unit, onMonat: (Long) -> Unit, onExport: (ExportArt) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.status == ExportStatus.LAEUFT) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.status?.takeIf { it != ExportStatus.LAEUFT }?.let {
            Text(
                stringResource(if (it == ExportStatus.FERTIG) R.string.exp_fertig else R.string.exp_fehler),
                color = if (it == ExportStatus.FERTIG) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("export_status"),
            )
        }
        Flaeche(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Wahl(state.jahr.toString(), { onJahr(-1) }, { onJahr(1) })
                Text(stringResource(R.string.exp_homeoffice_titel), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.exp_homeoffice_hinweis), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onExport(ExportArt.HOMEOFFICE_CSV) }, modifier = Modifier.weight(1f).testTag("ho_csv")) { Text("CSV") }
                    OutlinedButton(onClick = { onExport(ExportArt.HOMEOFFICE_PDF) }, modifier = Modifier.weight(1f).testTag("ho_pdf")) { Text("PDF") }
                }
                Text(stringResource(R.string.ber_steuer_titel), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.ber_steuer_hinweis), style = MaterialTheme.typography.bodySmall)
                state.steuer?.let { SteuerVorschau(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onExport(ExportArt.STEUER_CSV) }, modifier = Modifier.weight(1f).testTag("steuer_csv")) { Text("CSV") }
                    OutlinedButton(onClick = { onExport(ExportArt.STEUER_PDF) }, modifier = Modifier.weight(1f).testTag("steuer_pdf")) { Text("PDF") }
                }
                Text(stringResource(R.string.exp_arbeitszeit_jahr_titel), style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = { onExport(ExportArt.ARBEITSZEIT_JAHR_CSV) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.exp_csv_jahr, state.jahr))
                }
            }
        }
        Flaeche(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Wahl(state.monat.format(MONAT).replaceFirstChar { it.uppercase() }, { onMonat(-1) }, { onMonat(1) })
                Text(stringResource(R.string.ber_monat_titel), style = MaterialTheme.typography.titleMedium)
                state.abschluss?.let { AbschlussVorschau(it) }
                OutlinedButton(onClick = { onExport(ExportArt.MONATSABSCHLUSS_PDF) }, modifier = Modifier.fillMaxWidth().testTag("monat_pdf")) {
                    Text(stringResource(R.string.ber_monat_pdf))
                }
                Text(stringResource(R.string.exp_arbeitszeit_monat_titel), style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = { onExport(ExportArt.ARBEITSZEIT_MONAT_CSV) }, modifier = Modifier.fillMaxWidth().testTag("monat_csv")) {
                    Text(stringResource(R.string.exp_csv_monat))
                }
            }
        }
        Text(stringResource(R.string.exp_zeitraum_hinweis), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SteuerVorschau(s: SteuerUebersicht) {
    Text(
        stringResource(R.string.ber_steuer_kurz, s.anzahl(Arbeitsort.BUERO), s.anzahl(Arbeitsort.HOMEOFFICE), s.anzahl(Arbeitsort.DIENSTREISE)),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.testTag("steuer_vorschau"),
    )
    s.anzahl(Arbeitsort.SCHULUNG).takeIf { it > 0 }?.let {
        Text(pluralStringResource(R.plurals.ber_steuer_schulung_kurz, it, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AbschlussVorschau(m: Monatsabschluss) {
    Column(Modifier.testTag("abschluss_vorschau"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Kennzahl(stringResource(R.string.ber_saldo_vormonat), Formatierung.dauer(m.saldoVormonat, vorzeichen = true))
        Kennzahl(stringResource(R.string.ber_soll), Formatierung.dauer(m.soll))
        Kennzahl(stringResource(R.string.ber_ist), Formatierung.dauer(m.ist))
        Kennzahl(stringResource(R.string.ber_differenz), Formatierung.dauer(m.differenz, vorzeichen = true))
        val stand = m.stand
        val saldoText = if (stand == null || stand == m.monat.atEndOfMonth()) {
            stringResource(R.string.ber_saldo_ende)
        } else {
            stringResource(R.string.ber_saldo_stand, Formatierung.datum(stand))
        }
        Kennzahl(saldoText, Formatierung.dauer(m.saldoEnde, vorzeichen = true), hervorheben = true)
        m.abwesenheiten.forEach { (typ, tage) ->
            Kennzahl(stringResource(typ.bezeichnung), stringResource(if (tage == 1.0) R.string.ber_tag else R.string.ber_tage, Formatierung.tage(tage)))
        }
        if (m.homeofficeTage > 0) Kennzahl(stringResource(R.string.ber_homeofficetage), m.homeofficeTage.toString())
    }
}

@Composable
private fun Kennzahl(bezeichnung: String, wert: String, hervorheben: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        Text(bezeichnung, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(wert, style = if (hervorheben) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Wahl(text: String, onZurueck: () -> Unit, onVor: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onZurueck) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = stringResource(R.string.zurueck)) }
        Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = onVor) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = stringResource(R.string.einr_weiter)) }
    }
}
