package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import fyi.tekio.api.CardioDraft
import fyi.tekio.api.SportDraft
import fyi.tekio.api.once
import fyi.tekio.client.models.CardioEntry
import fyi.tekio.client.models.SportEntry
import fyi.tekio.client.models.StartRows

// The fields of a cardio and of a sport session, on the log form and in the
// correction of a logged one alike.

private val corner = RoundedCornerShape(3.dp)

/** Two fields beside each other, each half of the width. */
@Composable
fun Halves(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)

/** What is said under a field about what is typed in it. */
@Composable
private fun Under(text: String) = Text(text, style = type(11, Ink.secondary), modifier = Modifier.padding(top = 4.dp))

/** @param hrNote why a typed heart rate is not read, in the API's words. */
@Composable
fun ColumnScope.CardioFields(d: CardioDraft, date: String, hrNote: String? = null, onChange: (CardioDraft) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Halves {
            SelectField("Type", d.type, CardioEntry.Type.entries, { it.value }, { onChange(d.copy(type = it)) }, Modifier.weight(1f))
            DateField("Date", date, { onChange(d.copy(day = it)) }, Modifier.weight(1f))
        }
        Halves {
            Field("Duration (H:MM:SS)", d.duration, { onChange(d.copy(duration = it)) }, Modifier.weight(1f), placeholder = "30:00")
            Column(Modifier.weight(1f)) {
                Field("Distance (km, opt.)", d.distance, { onChange(d.copy(distance = it)) }, placeholder = "5.0", keyboardType = KeyboardType.Decimal)
                d.pace?.let { Under(it) }
            }
        }
        Halves {
            Column(Modifier.weight(1f)) {
                Field("Avg HR (bpm, opt.)", d.avgHr, { onChange(d.copy(avgHr = it)) }, placeholder = "145", keyboardType = KeyboardType.Number)
                // An intervals session's typed heart rate is not read either way.
                if (d.avgHr.isNotBlank() && d.format != CardioEntry.Format.INTERVALS) hrNote?.let { Under(it) }
            }
            // A second tap takes the choice back: most sessions are neither.
            Toggle(
                listOf(CardioEntry.Format.STEADY to "Steady", CardioEntry.Format.INTERVALS to "Intervals"), d.format,
                { onChange(d.copy(format = it.takeIf { f -> f != d.format })) }, Modifier.weight(1f), "Format (opt.)",
            )
        }
        // How long a work bout was decides which quality it trains (roadmap 005).
        if (d.format == CardioEntry.Format.INTERVALS) Halves {
            Field("Bout (MM:SS, opt.)", d.bout, { onChange(d.copy(bout = it)) }, Modifier.weight(1f), placeholder = "4:00")
            Box(Modifier.weight(1f))
        }
    }
    Field("Notes (opt.)", d.notes, { onChange(d.copy(notes = it)) }, placeholder = "e.g. Easy zone 2")
}

/** @param onName a sport is typed or picked. */
@Composable
fun ColumnScope.SportFields(d: SportDraft, date: String, rows: StartRows, onName: (String) -> Unit, onChange: (SportDraft) -> Unit) {
    val names = remember(rows.sports) { rows.sports.map { it.sport }.once() }
    val rivals = remember(rows.sports) { rows.sports.flatMap { it.competitorNames.orEmpty() }.once() }
    val team = remember(rows.sports) { rows.sports.flatMap { it.teammateNames.orEmpty() }.once() }
    Column(Modifier.zIndex(3f)) {
        FieldLabel("Sport")
        SuggestField("Sport", d.sport, names, onName, "e.g. Tennis, Swimming")
    }
    if (d.isNew(rows.sportTypes)) Column(
        Modifier.fillMaxWidth().background(Ink.hairline, corner).framed(Ink.edge, corner).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("NEW SPORT — WHAT SHOULD THIS TRACK?", style = Type.label(9, 0.14))
        Ticked("Competitor (opponent + win/loss)", d.newOpponent) { onChange(d.copy(newOpponent = it)) }
        Ticked("Teammate(s)", d.newTeam) { onChange(d.copy(newTeam = it)) }
    }
    Halves {
        DateField("Date", date, { onChange(d.copy(day = it)) }, Modifier.weight(1f))
        Toggle(listOf(false to "No", true to "Yes"), d.withTrainer, { onChange(d.copy(withTrainer = it)) }, Modifier.weight(1f), "With trainer?")
    }
    Halves {
        Field("Duration (H:MM:SS, opt.)", d.duration, { onChange(d.copy(duration = it)) }, Modifier.weight(1f), placeholder = "60:00")
        Field("Avg HR (bpm, opt.)", d.avgHr, { onChange(d.copy(avgHr = it)) }, Modifier.weight(1f), placeholder = "130", keyboardType = KeyboardType.Number)
    }
    Rating("Quality", d.quality) { onChange(d.copy(quality = it)) }
    if (d.hasOpponent(rows.sportTypes)) {
        Names("Competitor(s) (opt.)", d.competitors, rivals, "Add competitor", Modifier.zIndex(2f)) { onChange(d.copy(competitors = it)) }
        Toggle(
            listOf(SportEntry.Result.WIN to "Win", SportEntry.Result.LOSS to "Loss", SportEntry.Result.TIE to "Tie"), d.result,
            { onChange(d.copy(result = it.takeIf { r -> r != d.result })) }, label = "Result",
        )
    }
    if (d.hasTeam(rows.sportTypes)) {
        Names("Teammate(s) (opt.)", d.teammates, team, "Add teammate", Modifier.zIndex(1f)) { onChange(d.copy(teammates = it)) }
    }
    Field("Notes (opt.)", d.notes, { onChange(d.copy(notes = it)) }, placeholder = "How did it go?")
}

/** One of a few, across the width: solid ink is the chosen one (§8).
 *
 *  @param label none where the control switches the screen rather than fills a field. */
@Composable
fun <T> Toggle(options: List<Pair<T, String>>, value: T?, onPick: (T) -> Unit, modifier: Modifier = Modifier, label: String? = null) {
    Column(modifier) {
        label?.let { FieldLabel(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((o, says) in options) {
                val on = o == value
                Box(
                    Modifier.weight(1f).background(if (on) Ink.primary else Ink.card, corner).clickable(role = Role.RadioButton) { onPick(o) }.selected(on)
                        .semantics { if (label != null) contentDescription = "$label $says" }
                        .framed(if (on) Ink.primary else Ink.edge, corner).padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(says, style = type(11, if (on) Ink.card else Ink.secondary, FontWeight.SemiBold)) }
            }
        }
    }
}

/** A line that is on or off. */
@Composable
private fun Ticked(text: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox, onValueChange = onChange),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    TickBox(on)
    Text(text, style = type(12, line = XS))
}

@Composable
internal fun TickBox(on: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(2.dp)
    Box(modifier.size(13.dp).background(if (on) Ink.primary else Ink.card, shape).framed(if (on) Ink.primary else Ink.label, shape), contentAlignment = Alignment.Center) {
        if (on) Icon(Glyph.Tick, 10.dp, Ink.card)
    }
}

/** Names typed or picked one at a time, a chip each. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Names(label: String, names: List<String>, known: List<String>, placeholder: String, modifier: Modifier, onChange: (List<String>) -> Unit) {
    var typed by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val add = {
        // The list of known names would lie over the chips.
        focus.clearFocus()
        val name = typed.trim()
        if (name.isNotEmpty() && name !in names) {
            onChange(names + name)
            typed = ""
        }
    }
    Column(modifier) {
        FieldLabel(label)
        Row(Modifier.zIndex(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SuggestField(placeholder, typed, known - names.toSet(), { typed = it }, placeholder, Modifier.weight(1f), onDone = add)
            Text(
                "Add", style = type(11, weight = FontWeight.SemiBold),
                modifier = Modifier.background(Ink.card, corner).clickable(role = Role.Button, onClick = add)
                    .framed(Ink.primary, corner).padding(horizontal = 10.dp, vertical = 8.dp),
            )
        }
        if (names.isNotEmpty()) FlowRow(
            Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (n in names) Row(Modifier.background(Ink.card, corner).framed(Ink.edge, corner), verticalAlignment = Alignment.CenterVertically) {
                Text(n, style = type(11, weight = FontWeight.SemiBold), modifier = Modifier.padding(start = 8.dp, top = 3.dp, bottom = 3.dp))
                Box(
                    Modifier.clickable(role = Role.Button) { onChange(names - n) }.semantics { contentDescription = "Remove $n" }
                        .padding(start = 4.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                ) { Icon(Glyph.Close, 11.dp, Ink.label) }
            }
        }
    }
}
