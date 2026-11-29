package de.dsadm.zeitkonto.ui.common

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/** Mindeststrecke, ab der ein horizontales Wischen blättert. */
private val WISCH_SCHWELLE = 60.dp

/**
 * Blättern per Wischen (Monat, Jahr …): nach links → [onWeiter], nach rechts → [onZurueck].
 * Vertikales Scrollen und Tippen bleiben unberührt. `null` sperrt die Richtung.
 */
fun Modifier.blaetternWischen(onZurueck: (() -> Unit)?, onWeiter: (() -> Unit)?): Modifier = composed {
    val zurueck by rememberUpdatedState(onZurueck)
    val weiter by rememberUpdatedState(onWeiter)
    pointerInput(Unit) {
        val schwelle = WISCH_SCHWELLE.toPx()
        var strecke = 0f
        detectHorizontalDragGestures(
            onDragStart = { strecke = 0f },
            onDragCancel = { strecke = 0f },
            onDragEnd = {
                when {
                    strecke <= -schwelle -> weiter?.invoke()
                    strecke >= schwelle -> zurueck?.invoke()
                }
                strecke = 0f
            },
        ) { change, delta ->
            change.consume()
            strecke += delta
        }
    }
}
