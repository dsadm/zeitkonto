package de.dsadm.zeitkonto.ui.export

import de.dsadm.zeitkonto.ui.common.fehlerAnsage
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import de.dsadm.zeitkonto.ui.common.saldoFarbe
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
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
import de.dsadm.zeitkonto.export.ExportDienst
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Formatierung
import kotlinx.coroutines.CancellationException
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
    private val savedStateHandle: SavedStateHandle,
    private val dienst: ExportDienst,
    kontoRepository: KontoRepository,
    private val zeit: Zeitgeber,
) : ViewModel() {
    // Jahr und Monat auch im SavedStateHandle: Endet der Prozess während der Dateiauswahl, gehört zum
    // vorgeschlagenen Dateinamen sonst ein anderer Zeitraum
    private val zustand = MutableStateFlow(
        ExportUiState(
            savedStateHandle[JAHR] ?: zeit.heute().year,
            savedStateHandle.get<String>(MONAT)?.let(YearMonth::parse) ?: YearMonth.from(zeit.heute()),
        ),
    )
    val uiState: StateFlow<ExportUiState> =
        combine(zustand, kontoRepository.konto.filterNotNull()) { s, k ->
            val jetzt = zeit.jetzt()
            s.copy(
                steuer = Auswertung.steuer(k, s.jahr, jetzt, zeit.zone()),
                abschluss = Auswertung.monatsabschluss(k, s.monat, jetzt, zeit.zone()),
            )
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), zustand.value)

    fun jahr(delta: Int) {
        zustand.update { it.copy(jahr = it.jahr + delta, status = null) }
        merkeZeitraum()
    }

    fun monat(delta: Long) {
        zustand.update { it.copy(monat = it.monat.plusMonths(delta), status = null) }
        merkeZeitraum()
    }

    private fun merkeZeitraum() {
        savedStateHandle[JAHR] = zustand.value.jahr
        savedStateHandle[MONAT] = zustand.value.monat.toString()
    }

    /**
     * Der Bericht, für den gerade die Dateiauswahl offen ist. Im SavedStateHandle, weil die App währenddessen
     * neu aufgebaut oder beendet werden kann – sonst landete z. B. CSV in einer als PDF benannten Datei.
     */
    val gewaehlt: ExportArt?
        get() = savedStateHandle.get<String>(GEWAEHLT)?.let { name -> ExportArt.entries.firstOrNull { it.name == name } }

    fun waehlen(art: ExportArt) {
        savedStateHandle[GEWAEHLT] = art.name
        merkeZeitraum()
    }

    /** Ergebnis der Dateiauswahl: exportiert den zuvor gewählten Bericht; ohne Ziel (abgebrochen) nur die Wahl vergessen. */
    fun dateiGewaehlt(ziel: Uri?) {
        val art = gewaehlt
        savedStateHandle.remove<String>(GEWAEHLT)
        if (art != null && ziel != null) exportieren(art, ziel)
    }

    private companion object {
        const val GEWAEHLT = "export_gewaehlt"
        const val JAHR = "export_jahr"
        const val MONAT = "export_monat"
    }

    /** Vorgeschlagener Dateiname für die Dateiauswahl; [text] liefert den übersetzten Namensanfang. */
    fun dateiname(art: ExportArt, text: (Int) -> String): String {
        val s = zustand.value
        return when (art) {
            ExportArt.HOMEOFFICE_CSV -> "${text(R.string.exp_datei_homeoffice)}-${s.jahr}.csv"
            ExportArt.HOMEOFFICE_PDF -> "${text(R.string.exp_datei_homeoffice)}-${s.jahr}.pdf"
            ExportArt.ARBEITSZEIT_MONAT_CSV -> "${text(R.string.exp_datei_arbeitszeiten)}-${s.monat}.csv"
            ExportArt.ARBEITSZEIT_JAHR_CSV -> "${text(R.string.exp_datei_arbeitszeiten)}-${s.jahr}.csv"
            ExportArt.STEUER_CSV -> "${text(R.string.exp_datei_steuer)}-${s.jahr}.csv"
            ExportArt.STEUER_PDF -> "${text(R.string.exp_datei_steuer)}-${s.jahr}.pdf"
            ExportArt.MONATSABSCHLUSS_PDF -> "${text(R.string.exp_datei_monatsabschluss)}-${s.monat}.pdf"
        }
    }

    /**
     * Exportiert; Steuerübersicht und Monatsabschluss genau so, wie die Vorschau sie zeigt
     * (nur falls die Vorschau noch nicht zur Auswahl passt, frisch berechnet).
     */
    fun exportieren(art: ExportArt, ziel: Uri) {
        val s = zustand.value
        // Ein Export nach dem anderen
        if (s.status == ExportStatus.LAEUFT) return
        val vorschau = uiState.value
        zustand.update { it.copy(status = ExportStatus.LAEUFT) }
        viewModelScope.launch {
            val status = try {
                suspend fun steuer() = vorschau.steuer?.takeIf { it.jahr == s.jahr } ?: dienst.steuerUebersicht(s.jahr)
                val inhalt = when (art) {
                    ExportArt.HOMEOFFICE_CSV -> dienst.homeofficeCsv(s.jahr)
                    ExportArt.HOMEOFFICE_PDF -> dienst.homeofficePdf(s.jahr)
                    ExportArt.ARBEITSZEIT_MONAT_CSV -> dienst.arbeitszeitenMonatCsv(s.monat)
                    ExportArt.ARBEITSZEIT_JAHR_CSV -> dienst.arbeitszeitenJahrCsv(s.jahr)
                    ExportArt.STEUER_CSV -> dienst.steuerCsv(steuer())
                    ExportArt.STEUER_PDF -> dienst.steuerPdf(steuer())
                    ExportArt.MONATSABSCHLUSS_PDF ->
                        dienst.monatsabschlussPdf(vorschau.abschluss?.takeIf { it.monat == s.monat } ?: dienst.monatsabschluss(s.monat))
                }
                dienst.schreiben(ziel, inhalt)
                ExportStatus.FERTIG
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ExportStatus.FEHLER
            }
            zustand.update { it.copy(status = status) }
        }
    }
}


@Composable
fun ExportRoute(viewModel: ExportViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val resources = LocalResources.current
    // Die Wahl liegt im ViewModel (SavedStateHandle) und übersteht so Neuaufbau und Prozessende
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv"), viewModel::dateiGewaehlt)
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf"), viewModel::dateiGewaehlt)
    ExportScreen(state, onJahr = viewModel::jahr, onMonat = viewModel::monat) { gewaehlt ->
        viewModel.waehlen(gewaehlt)
        val name = viewModel.dateiname(gewaehlt, resources::getString)
        if (gewaehlt.mime == "application/pdf") pdf.launch(name) else csv.launch(name)
    }
}

@Composable
fun ExportScreen(state: ExportUiState, onJahr: (Int) -> Unit, onMonat: (Long) -> Unit, onExport: (ExportArt) -> Unit) {
    val scroll = rememberScrollState()
    // Das Ergebnis steht oben: nach unten gescrollt sähe man sonst nach „PDF“ keine Rückmeldung
    LaunchedEffect(state.status) {
        if (state.status != null && state.status != ExportStatus.LAEUFT) scroll.animateScrollTo(0)
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Während eines Exports sind alle Export-Knöpfe gesperrt
        val aktiv = state.status != ExportStatus.LAEUFT
        if (!aktiv) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.status?.takeIf { it != ExportStatus.LAEUFT }?.let { ExportMeldung(it == ExportStatus.FERTIG) }

        // Jahresberichte
        Wahl(state.jahr.toString(), stringResource(R.string.url_vorjahr), stringResource(R.string.url_folgejahr), { onJahr(-1) }, { onJahr(1) })
        Bericht(
            stringResource(R.string.ber_steuer_titel),
            stringResource(R.string.ber_steuer_hinweis),
            pdf = ExportArt.STEUER_PDF to "steuer_pdf",
            csv = ExportArt.STEUER_CSV to "steuer_csv",
            onExport = onExport,
            aktiv = aktiv,
        ) { state.steuer?.let { SteuerVorschau(it) } }
        Bericht(
            stringResource(R.string.exp_homeoffice_titel),
            stringResource(R.string.exp_homeoffice_hinweis),
            pdf = ExportArt.HOMEOFFICE_PDF to "ho_pdf",
            csv = ExportArt.HOMEOFFICE_CSV to "ho_csv",
            onExport = onExport,
            aktiv = aktiv,
        )
        Bericht(
            stringResource(R.string.exp_arbeitszeit_titel),
            stringResource(R.string.exp_arbeitszeit_jahr_hinweis, state.jahr),
            csv = ExportArt.ARBEITSZEIT_JAHR_CSV to "jahr_csv",
            onExport = onExport,
            aktiv = aktiv,
        )

        // Monatsberichte
        Wahl(
            Formatierung.monat(state.monat),
            stringResource(R.string.kal_vormonat),
            stringResource(R.string.kal_folgemonat),
            { onMonat(-1) },
            { onMonat(1) },
            Modifier.padding(top = 12.dp),
        )
        Bericht(
            stringResource(R.string.ber_monat_titel),
            null,
            pdf = ExportArt.MONATSABSCHLUSS_PDF to "monat_pdf",
            onExport = onExport,
            aktiv = aktiv,
        ) { state.abschluss?.let { AbschlussVorschau(it) } }
        Bericht(
            stringResource(R.string.exp_arbeitszeit_titel),
            stringResource(R.string.exp_arbeitszeit_monat_hinweis),
            csv = ExportArt.ARBEITSZEIT_MONAT_CSV to "monat_csv",
            onExport = onExport,
            aktiv = aktiv,
        )
        Text(
            stringResource(R.string.exp_zeitraum_hinweis),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        )
    }
}

/** Ein Bericht als eigene Fläche: Titel, Erklärung, optionale Vorschau, Knöpfe (PDF betont, CSV daneben). */
@Composable
private fun Bericht(
    titel: String,
    hinweis: String?,
    pdf: Pair<ExportArt, String>? = null,
    csv: Pair<ExportArt, String>? = null,
    onExport: (ExportArt) -> Unit,
    aktiv: Boolean = true,
    vorschau: @Composable () -> Unit = {},
) {
    Flaeche(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(titel, style = MaterialTheme.typography.titleMedium)
            hinweis?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            vorschau()
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pdf?.let { (art, tag) ->
                    FilledTonalButton(onClick = { onExport(art) }, enabled = aktiv, modifier = Modifier.weight(1f).testTag(tag)) {
                        Icon(Icons.Outlined.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.exp_pdf), modifier = Modifier.padding(start = 8.dp))
                    }
                }
                csv?.let { (art, tag) ->
                    OutlinedButton(onClick = { onExport(art) }, enabled = aktiv, modifier = Modifier.weight(1f).testTag(tag)) {
                        Icon(Icons.Outlined.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(R.string.exp_csv), modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportMeldung(fertig: Boolean) {
    val farben = MaterialTheme.colorScheme
    Card(
        Modifier.fillMaxWidth().testTag("export_status").fehlerAnsage(),
        shape = MaterialTheme.shapes.large,
        colors = if (fertig) {
            CardDefaults.cardColors(containerColor = farben.secondaryContainer, contentColor = farben.onSecondaryContainer)
        } else {
            CardDefaults.cardColors(containerColor = farben.errorContainer, contentColor = farben.onErrorContainer)
        },
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (fertig) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                stringResource(if (fertig) R.string.exp_fertig else R.string.exp_fehler),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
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
        Kennzahl(saldoText, Formatierung.dauer(m.saldoEnde, vorzeichen = true), hervorheben = true, farbe = saldoFarbe(m.saldoEnde))
        m.abwesenheiten.forEach { (typ, tage) ->
            Kennzahl(stringResource(typ.bezeichnung), stringResource(if (tage == 1.0) R.string.ber_tag else R.string.ber_tage, Formatierung.tage(tage)))
        }
        if (m.homeofficeTage > 0) Kennzahl(stringResource(R.string.ber_homeofficetage), m.homeofficeTage.toString())
    }
}

@Composable
private fun Kennzahl(bezeichnung: String, wert: String, hervorheben: Boolean = false, farbe: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Text(
            bezeichnung,
            style = MaterialTheme.typography.bodyMedium,
            color = if (hervorheben) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(wert, style = if (hervorheben) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium, color = farbe)
    }
}

@Composable
private fun Wahl(text: String, zurueck: String, vor: String, onZurueck: () -> Unit, onVor: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onZurueck) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = zurueck) }
        Text(text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        IconButton(onClick = onVor) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = vor) }
    }
}
