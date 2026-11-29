package de.dsadm.zeitkonto.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.dsadm.zeitkonto.data.repository.KonfigurationRepository
import de.dsadm.zeitkonto.data.repository.StandardKonfiguration
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    konfiguration: KonfigurationRepository,
    standard: StandardKonfiguration,
) : ViewModel() {

    /** true, sobald eine Konfiguration vorhanden ist. */
    val bereit: StateFlow<Boolean> = konfiguration.einstellungen
        .map { it != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    init {
        // Übergang bis Phase 3: Defaults anlegen, später übernimmt der Einrichtungsassistent.
        viewModelScope.launch { standard.anlegenFallsNoetig() }
    }
}
