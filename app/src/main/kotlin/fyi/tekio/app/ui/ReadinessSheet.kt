package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import fyi.tekio.app.AppModel
import fyi.tekio.app.Sheet
import fyi.tekio.app.Tab
import fyi.tekio.client.models.ReadinessView

/** What a tap on Home's readiness card opens: where the day's reading came
 *  from, one tap from the card (0085, 0092). */
@Composable
fun ReadinessSheet(model: AppModel) {
    val (view, failed) = model.viewed(Sheet.Readiness)
    BottomSheet("Readiness and recovery inputs", model::closeSheet) { close ->
        SheetHeader(close, Modifier.padding(bottom = 8.dp), eyebrow = "READINESS")
        if (view != null) ReadinessSource(view, onProfile = { model.go(Tab.Profile) })
        else if (failed) ReadFailed("Readiness", { model.read(Sheet.Readiness) })
    }
}

/** The band, the reading placed on the person's normal, the night or morning
 *  behind it, and the days that normal is built from. */
@Composable
private fun ReadinessSource(view: ReadinessView, onProfile: () -> Unit) {
    val words = type(12, line = 1.45)
    val said = words.copy(color = Ink.secondary)
    Column {
        val reading = view.reading
        if (reading != null) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(reading.band) }
                    append(" · from ${reading.from}")
                },
                style = words,
            )
            ReadinessGauge(reading.gauge?.let { Place(it.at, it.normal) }, GaugeSize.Sheet, labels = reading.labels)
            for (line in reading.lines) Text(line, style = said)
            Text(reading.source, style = words.copy(color = Ink.label))
            reading.fellBack?.let { Text(it, style = said) }
        } else {
            view.missing?.let { Text(it, style = said) }
        }
        for (note in view.notes) Text(note, style = said)
        view.trend?.let { ReadinessTrend(it, Modifier.padding(top = 12.dp)) }
        view.footnote?.let { Text(it, style = words.copy(color = Ink.label), modifier = Modifier.padding(top = 8.dp)) }
        Box(Modifier.height(44.dp).clickable(role = Role.Button, onClick = onProfile), contentAlignment = Alignment.CenterStart) {
            Text("Change method in Profile →", style = type(12, Ink.accent, FontWeight.SemiBold, line = 1.45))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.edge))
    }
}
