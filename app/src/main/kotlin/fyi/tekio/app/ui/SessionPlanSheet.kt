package fyi.tekio.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import fyi.tekio.api.Days
import fyi.tekio.api.MOST_STRETCHES
import fyi.tekio.api.PlanDraft
import fyi.tekio.api.PlanKind
import fyi.tekio.api.StretchDraft
import fyi.tekio.api.once
import fyi.tekio.app.AppModel
import fyi.tekio.app.Sheet
import fyi.tekio.client.models.CardioEntry
import fyi.tekio.client.models.PlannedSession.Format
import fyi.tekio.client.models.PlannedSession.Kind

/** Writes or rewrites a planned session (RFC 0104), over its tab
 *  so the log form under it stays a log form. Saving logs nothing. */
@Composable
fun SessionPlanSheet(model: AppModel, asked: Sheet.Session) {
    val was = asked.was
    val today = Days.today()
    val missed = was != null && was.date < today
    val day = maxOf(was?.date ?: asked.day ?: today, today)
    var d by remember { mutableStateOf(was?.let { PlanDraft(it, day) } ?: PlanDraft(asked.kind.session, day)) }
    val plan = d.plan(was).takeIf { d.day >= today }
    val save = {
        if (plan != null) model.write({ if (was != null) it.editPlan(was.id, plan) else it.addPlan(plan) }, planSaid(missed, was != null)) { model.closeSheet() }
    }
    PlanFrame(model, missed, was != null, plan != null, save) {
        // The kind is picked once: each keeps its own targets.
        if (was == null && d.kind != Kind.MOBILITY) Toggle(listOf(Kind.CARDIO to "Cardio", Kind.SPORT to "Sport"), d.kind, { d = d.copy(kind = it) })
        if (d.kind == Kind.CARDIO) {
            Halves {
                SelectField("Type", d.type, CardioEntry.Type.entries.map { it.value }, { it }, { d = d.copy(type = it) }, Modifier.weight(1f))
                DateField("Date", d.day, { d = d.copy(day = it) }, Modifier.weight(1f), from = today)
            }
            Halves {
                Number("Minutes (opt.)", d.minutes, { d = d.copy(minutes = it) }, "40", Modifier.weight(1f))
                Number("Distance (km, opt.)", d.distance, { d = d.copy(distance = it) }, "6", Modifier.weight(1f))
            }
            Toggle(
                listOf(Format.STEADY to "Steady", Format.INTERVALS to "Intervals"), d.format,
                { d = d.copy(format = it.takeIf { f -> f != d.format }) }, label = "Format (opt.)",
            )
            if (d.format == Format.INTERVALS) Halves {
                Field("Bout (MM:SS, opt.)", d.bout, { d = d.copy(bout = it) }, Modifier.weight(1f), placeholder = "4:00")
                Box(Modifier.weight(1f))
            }
        } else if (d.kind == Kind.MOBILITY) {
            DateField("Date", d.day, { d = d.copy(day = it) }, from = today)
            Stretches(model, d.stretches) { d = d.copy(stretches = it) }
        } else {
            val known = remember(model.rows) { model.rows?.sports.orEmpty().map { it.sport }.once() }
            Column(Modifier.zIndex(1f)) {
                FieldLabel("Sport")
                SuggestField("Sport", d.sport, known, { d = d.copy(sport = it) }, "e.g. Volleyball")
            }
            Halves {
                DateField("Date", d.day, { d = d.copy(day = it) }, Modifier.weight(1f), from = today)
                Number("Minutes (opt.)", d.minutes, { d = d.copy(minutes = it) }, "90", Modifier.weight(1f))
            }
        }
        Field("Notes (opt.)", d.notes, { d = d.copy(notes = it) }, placeholder = d.kind.hint)
    }
}

private val PlanKind.session get() = when (this) {
    PlanKind.Sport -> Kind.SPORT
    PlanKind.Mobility -> Kind.MOBILITY
    else -> Kind.CARDIO
}

private val Kind.hint get() = when (this) {
    Kind.CARDIO -> "e.g. Easy zone 2"
    Kind.SPORT -> "e.g. 16:00 game"
    Kind.MOBILITY -> "e.g. Easy, hips first"
}

/** A mobility plan's rows. One left without a name is not part of it. */
@Composable
private fun Stretches(model: AppModel, rows: List<StretchDraft>, onChange: (List<StretchDraft>) -> Unit) {
    val known = remember(model.rows) { model.rows?.mobility.orEmpty().flatMap { m -> m.exercises.map { it.name } }.once() }
    Column(Modifier.zIndex(1f)) {
        Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("STRETCH", style = MicroLabel, modifier = Modifier.weight(1f))
            Text("MIN", style = MicroLabel, modifier = Modifier.width(64.dp))
        }
        for ((i, s) in rows.withIndex()) {
            val put = { to: StretchDraft -> onChange(rows.mapIndexed { j, r -> if (i == j) to else r }) }
            Row(Modifier.zIndex((MOST_STRETCHES - i).toFloat()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StretchName(i, s, "Stretch", known, modifier = Modifier.weight(1f)) { put(s.copy(name = it)) }
                StretchMinutes("Stretch ${i + 1}", s, "3", Modifier.width(64.dp), put)
            }
        }
        if (rows.size < MOST_STRETCHES) Underlined("+ Add stretch") { onChange(rows + StretchDraft()) }
    }
}

@Composable
private fun Number(label: String, value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier) =
    Field(label, value, onChange, modifier, placeholder = placeholder, keyboardType = KeyboardType.Decimal)
