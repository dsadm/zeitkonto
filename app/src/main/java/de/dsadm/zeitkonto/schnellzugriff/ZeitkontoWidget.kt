package de.dsadm.zeitkonto.schnellzugriff

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.ButtonDefaults
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import de.dsadm.zeitkonto.R
import de.dsadm.zeitkonto.domain.rechner.StempelStatus
import de.dsadm.zeitkonto.ui.MainActivity
import de.dsadm.zeitkonto.ui.common.Formatierung
import de.dsadm.zeitkonto.ui.theme.DunklesSchema
import de.dsadm.zeitkonto.ui.theme.HellesSchema
import androidx.glance.material3.ColorProviders

/** Homescreen-Widget: Status, Zeit heute, Saldo, Kommen/Gehen und Pause. */
class ZeitkontoWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(FLACH, KLEIN, MITTEL))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val aktionen = SchnellzugriffEinstieg.aus(context).aktionen()
        val anfang = aktionen.status()
        provideContent {
            val status by aktionen.statusFlow.collectAsState(anfang)
            GlanceTheme(colors = WIDGET_FARBEN) { WidgetInhalt(status) }
        }
    }

    companion object {
        /** Dieselbe Palette wie die App statt der Wallpaper-Farben. */
        val WIDGET_FARBEN = ColorProviders(light = HellesSchema, dark = DunklesSchema)
        /** Eine Zeile hoch: Für Titel und Knopf reicht der Platz nicht – nur der Knopf (bzw. der Hinweis). */
        val FLACH = DpSize(110.dp, 48.dp)
        /** Platz für Titel und Knopf: 12 + 20 + 8 + 40 + 12 dp. */
        val KLEIN = DpSize(110.dp, 96.dp)
        val MITTEL = DpSize(180.dp, 110.dp)
    }
}

class ZeitkontoWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ZeitkontoWidget()
}

class KommenGehenAktion : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        SchnellzugriffEinstieg.aus(context).aktionen().kommenOderGehen()
    }
}

class PauseAktion : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        SchnellzugriffEinstieg.aus(context).aktionen().pauseUmschalten()
    }
}

/** Texte des Widgets, getrennt vom Layout testbar. */
object WidgetTexte {
    fun titel(c: Context, s: SchnellStatus): String = when {
        !s.eingerichtet -> c.getString(R.string.schnell_einrichten)
        s.vergessen -> c.getString(R.string.schnell_vergessen)
        s.status == StempelStatus.ARBEITET -> c.getString(R.string.schnell_anwesend_seit, s.seit?.let(Formatierung::uhrzeit).orEmpty())
        s.status == StempelStatus.IN_PAUSE -> c.getString(R.string.schnell_pause_seit, s.seit?.let(Formatierung::uhrzeit).orEmpty())
        else -> c.getString(R.string.schnell_nicht_anwesend)
    }

    fun heute(c: Context, s: SchnellStatus): String =
        c.getString(R.string.schnell_heute, Formatierung.dauer(s.istHeute), Formatierung.dauer(s.sollHeute), Formatierung.uhrzeit(s.stand))

    fun gehen(c: Context, s: SchnellStatus): String? = s.gehenUm?.let { c.getString(R.string.schnell_gehen_um, Formatierung.uhrzeit(it)) }

    fun saldo(c: Context, s: SchnellStatus): String =
        c.getString(R.string.schnell_saldo_vortag, Formatierung.dauer(s.saldoVortag, vorzeichen = true))

    fun kommenGehen(c: Context, s: SchnellStatus): String =
        c.getString(if (s.anwesend) R.string.heute_gehen else R.string.heute_kommen)

    fun pause(c: Context, s: SchnellStatus): String =
        c.getString(if (s.status == StempelStatus.IN_PAUSE) R.string.heute_pause_beenden else R.string.heute_pause)
}

@Composable
fun WidgetInhalt(s: SchnellStatus) {
    val c = LocalContext.current
    val gross = LocalSize.current.height >= ZeitkontoWidget.MITTEL.height && LocalSize.current.width >= ZeitkontoWidget.MITTEL.width
    val flach = LocalSize.current.height < ZeitkontoWidget.KLEIN.height
    val oeffnen = actionStartActivity<MainActivity>()
    Column(
        modifier = GlanceModifier.fillMaxSize().background(GlanceTheme.colors.widgetBackground).cornerRadius(16.dp)
            .padding(if (flach) 4.dp else 12.dp).clickable(oeffnen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Flach: Die Beschriftung „Kommen“/„Gehen“ sagt genug über den Status; ohne Knopf bleibt der Hinweis
        if (!flach || !s.stempelnMoeglich) Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
            Image(
                provider = ImageProvider(R.drawable.ic_stat_zeitkonto),
                contentDescription = null,
                colorFilter = ColorFilter.tint(if (s.anwesend) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant),
                modifier = GlanceModifier.size(20.dp),
            )
            Spacer(GlanceModifier.width(8.dp))
            Text(
                WidgetTexte.titel(c, s),
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontWeight = FontWeight.Medium, fontSize = 15.sp),
                maxLines = 2,
                modifier = GlanceModifier.defaultWeight(),
            )
        }
        if (gross && s.stempelnMoeglich) {
            Spacer(GlanceModifier.height(4.dp))
            Klein(WidgetTexte.heute(c, s))
            WidgetTexte.gehen(c, s)?.let { Klein(it) }
            Klein(WidgetTexte.saldo(c, s))
        }
        if (s.stempelnMoeglich) {
            if (!flach) Spacer(GlanceModifier.height(8.dp))
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                Button(
                    text = WidgetTexte.kommenGehen(c, s),
                    onClick = actionRunCallback<KommenGehenAktion>(),
                    modifier = GlanceModifier.defaultWeight(),
                    colors = ButtonDefaults.buttonColors(
                        backgroundColor = GlanceTheme.colors.primary,
                        contentColor = GlanceTheme.colors.onPrimary,
                    ),
                )
                if (gross && s.anwesend) {
                    Spacer(GlanceModifier.width(8.dp))
                    Button(
                        text = WidgetTexte.pause(c, s),
                        onClick = actionRunCallback<PauseAktion>(),
                        modifier = GlanceModifier.defaultWeight(),
                        colors = ButtonDefaults.buttonColors(
                            backgroundColor = GlanceTheme.colors.secondaryContainer,
                            contentColor = GlanceTheme.colors.onSecondaryContainer,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun Klein(text: String) {
    Text(text, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp), maxLines = 1)
}
