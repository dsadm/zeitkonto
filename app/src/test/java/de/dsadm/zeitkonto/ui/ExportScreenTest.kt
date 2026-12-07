package de.dsadm.zeitkonto.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import de.dsadm.zeitkonto.ui.export.ExportScreen
import de.dsadm.zeitkonto.ui.export.ExportStatus
import de.dsadm.zeitkonto.ui.export.ExportUiState
import de.dsadm.zeitkonto.ui.theme.ZeitkontoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.YearMonth

@RunWith(RobolectricTestRunner::class)
class ExportScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `Export-Knoepfe sind waehrend eines laufenden Exports gesperrt`() {
        var status by mutableStateOf<ExportStatus?>(ExportStatus.LAEUFT)
        compose.setContent {
            ZeitkontoTheme { ExportScreen(ExportUiState(2026, YearMonth.of(2026, 11), status = status), {}, {}, {}) }
        }
        val knoepfe = listOf("steuer_pdf", "steuer_csv", "ho_pdf", "ho_csv", "jahr_csv", "monat_pdf", "monat_csv")
        knoepfe.forEach { compose.onNodeWithTag(it).performScrollTo().assertIsNotEnabled() }
        status = ExportStatus.FERTIG
        knoepfe.forEach { compose.onNodeWithTag(it).performScrollTo().assertIsEnabled() }
    }
}
