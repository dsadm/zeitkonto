package de.dsadm.zeitkonto.ui.abwesenheit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.model.AbwesenheitsTyp
import de.dsadm.zeitkonto.domain.model.Umfang
import de.dsadm.zeitkonto.ui.bezeichnung
import de.dsadm.zeitkonto.ui.common.Formatierung
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Dialog zum Eintragen einer Abwesenheit; sämtliche Logik liegt in [AbwesenheitFormularLogik]. */
@Composable
fun AbwesenheitDialog(
    formular: AbwesenheitFormular,
    onAendern: ((AbwesenheitFormular) -> AbwesenheitFormular) -> Unit,
    onSpeichern: () -> Unit,
    onSchliessen: () -> Unit,
) {
    var zeitraumOffen by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onSchliessen,
        title = {
            Text(
                stringResource(
                    when {
                        formular.ersetzt != null -> R.string.abw_titel_aendern
                        formular.typWaehlbar -> R.string.abw_titel_eintragen
                        else -> R.string.abw_titel_gleittag
                    },
                ),
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (formular.typWaehlbar) {
                    TypAuswahl(formular.typ) { typ -> onAendern { it.copy(typ = typ) } }
                }
                Text(stringResource(R.string.abw_zeitraum), style = MaterialTheme.typography.labelLarge)
                OutlinedButton(onClick = { zeitraumOffen = true }, modifier = Modifier.fillMaxWidth().testTag("zeitraum")) {
                    Icon(Icons.Outlined.DateRange, contentDescription = null)
                    val von = formular.von
                    Text(
                        if (von == null) stringResource(R.string.abw_zeitraum_waehlen) else Formatierung.zeitraum(von, formular.bis ?: von),
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(stringResource(R.string.abw_umfang), style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Umfang.entries.forEachIndexed { index, umfang ->
                        SegmentedButton(
                            selected = formular.umfang == umfang,
                            onClick = { onAendern { it.copy(umfang = umfang) } },
                            shape = SegmentedButtonDefaults.itemShape(index, Umfang.entries.size),
                        ) { Text(stringResource(umfang.bezeichnung)) }
                    }
                }
                if (formular.stundenErfassbar) {
                    OutlinedTextField(
                        value = formular.stundenText,
                        onValueChange = { text -> onAendern { it.copy(stundenText = text) } },
                        label = { Text(stringResource(R.string.abw_stunden)) },
                        singleLine = true,
                        isError = formular.fehler == FormularFehler.STUNDEN_UNGUELTIG,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = formular.notiz,
                    onValueChange = { text -> onAendern { it.copy(notiz = text) } },
                    label = { Text(stringResource(R.string.abw_notiz)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Vorschau(formular)
            }
        },
        confirmButton = {
            TextButton(onClick = onSpeichern, enabled = formular.speicherbar && !formular.speichert, modifier = Modifier.testTag("speichern")) {
                Text(stringResource(R.string.speichern))
            }
        },
        dismissButton = { TextButton(onClick = onSchliessen) { Text(stringResource(R.string.abbrechen)) } },
    )
    if (zeitraumOffen) {
        ZeitraumDialog(
            von = formular.von,
            bis = formular.bis,
            onAuswahl = { von, bis ->
                onAendern { it.copy(von = von, bis = bis ?: von) }
                zeitraumOffen = false
            },
            onSchliessen = { zeitraumOffen = false },
        )
    }
}

@Composable
private fun TypAuswahl(typ: AbwesenheitsTyp, onAuswahl: (AbwesenheitsTyp) -> Unit) {
    var offen by remember { mutableStateOf(false) }
    Text(stringResource(R.string.abw_art), style = MaterialTheme.typography.labelLarge)
    Box {
        OutlinedButton(onClick = { offen = true }, modifier = Modifier.fillMaxWidth().testTag("typ")) {
            Text(stringResource(typ.bezeichnung), modifier = Modifier.weight(1f))
            Icon(Icons.Outlined.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = offen, onDismissRequest = { offen = false }) {
            AbwesenheitsTyp.entries.forEach { t ->
                DropdownMenuItem(text = { Text(stringResource(t.bezeichnung)) }, onClick = {
                    onAuswahl(t)
                    offen = false
                })
            }
        }
    }
}

@Composable
private fun Vorschau(formular: AbwesenheitFormular) {
    val fehler = formular.fehler
    if (fehler != null) {
        Text(
            stringResource(
                when (fehler) {
                    FormularFehler.KEIN_ZEITRAUM -> R.string.fehler_kein_zeitraum
                    FormularFehler.ENDE_VOR_BEGINN -> R.string.fehler_ende_vor_beginn
                    FormularFehler.KEINE_ARBEITSTAGE -> R.string.fehler_keine_arbeitstage
                    FormularFehler.STUNDEN_UNGUELTIG -> R.string.fehler_stunden
                },
            ),
            color = MaterialTheme.colorScheme.error,
        )
    }
    val v = formular.vorschau ?: return
    if (v.arbeitstage > 0) {
        Text(pluralStringResource(R.plurals.abw_vorschau_tage, v.arbeitstage, v.arbeitstage), style = MaterialTheme.typography.titleSmall)
        if (formular.typ == AbwesenheitsTyp.URLAUB) {
            Text(stringResource(R.string.abw_vorschau_urlaub, Formatierung.tage(v.urlaubstage)))
        }
        if (formular.typ == AbwesenheitsTyp.GLEITTAG) {
            Text(stringResource(R.string.abw_vorschau_saldo, Formatierung.dauer(v.soll.negated(), vorzeichen = true)))
        }
    }
    Text(
        stringResource(R.string.abw_hinweis_auslassen),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ZeitraumDialog(
    von: LocalDate?,
    bis: LocalDate?,
    onAuswahl: (LocalDate, LocalDate?) -> Unit,
    onSchliessen: () -> Unit,
) {
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = von?.alsUtcMillis(),
        initialSelectedEndDateMillis = bis?.alsUtcMillis(),
    )
    DatePickerDialog(
        onDismissRequest = onSchliessen,
        confirmButton = {
            TextButton(
                onClick = {
                    val start = state.selectedStartDateMillis?.alsDatum() ?: return@TextButton
                    onAuswahl(start, state.selectedEndDateMillis?.alsDatum())
                },
                enabled = state.selectedStartDateMillis != null,
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onSchliessen) { Text(stringResource(R.string.abbrechen)) } },
    ) {
        DateRangePicker(state = state, modifier = Modifier.height(520.dp))
    }
}

/** Material-DatePicker arbeiten mit UTC-Mitternacht. */
private fun LocalDate.alsUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.alsDatum(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
