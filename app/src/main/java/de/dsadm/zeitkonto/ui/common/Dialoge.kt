package de.dsadm.zeitkonto.ui.common

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import de.dsadm.zeitkonto.R
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.TextStyle

/** Einzelnes Datum wählen (Material-DatePicker arbeitet mit UTC-Mitternacht). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatumDialog(datum: LocalDate?, onAuswahl: (LocalDate) -> Unit, onSchliessen: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = datum?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onSchliessen,
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let { onAuswahl(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                },
                enabled = state.selectedDateMillis != null,
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onSchliessen) { Text(stringResource(R.string.abbrechen)) } },
    ) { DatePicker(state = state) }
}

/** Uhrzeit im 24-h-Format wählen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UhrzeitDialog(titel: String, uhrzeit: LocalTime, onAuswahl: (LocalTime) -> Unit, onSchliessen: () -> Unit) {
    val state = rememberTimePickerState(uhrzeit.hour, uhrzeit.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onSchliessen,
        title = { Text(titel) },
        text = { TimePicker(state = state) },
        confirmButton = {
            TextButton(onClick = { onAuswahl(LocalTime.of(state.hour, state.minute)) }, modifier = Modifier.testTag("uhrzeit_ok")) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onSchliessen) { Text(stringResource(R.string.abbrechen)) } },
    )
}

/**
 * Texteingabe-Dialog. [onSpeichern] liefert `false`, wenn die Eingabe ungültig ist
 * (Validierung im ViewModel); dann bleibt der Dialog mit [fehlertext] offen.
 */
@Composable
fun TextDialog(
    titel: String,
    wert: String,
    hinweis: String? = null,
    fehlertext: String,
    tastatur: KeyboardType = KeyboardType.Text,
    onSpeichern: (String) -> Boolean,
    onSchliessen: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(wert) }
    var fehler by rememberSaveable { mutableStateOf(false) }
    val speichern = { if (onSpeichern(text)) onSchliessen() else fehler = true }
    AlertDialog(
        onDismissRequest = onSchliessen,
        title = { Text(titel) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        fehler = false
                    },
                    singleLine = true,
                    isError = fehler,
                    // „Fertig“ auf der Tastatur speichert wie der Knopf
                    keyboardOptions = KeyboardOptions(keyboardType = tastatur, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { speichern() }),
                    supportingText = { if (fehler) Text(fehlertext, Modifier.fehlerAnsage()) else hinweis?.let { Text(it) } },
                    modifier = Modifier.fillMaxWidth().testTag("texteingabe"),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = speichern, modifier = Modifier.testTag("text_ok")) {
                Text(stringResource(R.string.speichern))
            }
        },
        dismissButton = { TextButton(onClick = onSchliessen) { Text(stringResource(R.string.abbrechen)) } },
    )
}

/** Auswahl aus einer Liste (Radio-Buttons). */
@Composable
fun <T> AuswahlDialog(
    titel: String,
    optionen: List<T>,
    gewaehlt: T,
    bezeichnung: @Composable (T) -> String,
    onAuswahl: (T) -> Unit,
    onSchliessen: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onSchliessen,
        title = { Text(titel) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp).selectableGroup()) {
                items(optionen) { option ->
                    // Eine Einheit je Option: Text und Auswahlzustand werden zusammen vorgelesen
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(selected = option == gewaehlt, role = Role.RadioButton, onClick = { onAuswahl(option) })
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = option == gewaehlt, onClick = null, modifier = Modifier.padding(12.dp))
                        Text(bezeichnung(option))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onSchliessen) { Text(stringResource(R.string.abbrechen)) } },
    )
}

/** Wochentage als Chips (Mo–So) zum An-/Abwählen. */
@Composable
fun WochentagAuswahl(gewaehlt: Set<DayOfWeek>, onUmschalten: (DayOfWeek) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        DayOfWeek.entries.forEach { tag ->
            // TalkBack liest den vollen Namen statt „Mo“, „Di“ …
            val name = Formatierung.wochentag(tag, TextStyle.FULL)
            FilterChip(
                selected = tag in gewaehlt,
                onClick = { onUmschalten(tag) },
                label = { Text(wochentagKurz(tag), style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.weight(1f).semantics { contentDescription = name }.testTag("tag_${tag.name}"),
            )
        }
    }
}

fun wochentagKurz(tag: DayOfWeek): String = Formatierung.wochentag(tag, TextStyle.SHORT_STANDALONE).removeSuffix(".")
