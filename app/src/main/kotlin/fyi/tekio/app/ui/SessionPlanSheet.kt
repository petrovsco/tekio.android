package fyi.tekio.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.zIndex
import fyi.tekio.api.Days
import fyi.tekio.api.PlanDraft
import fyi.tekio.api.PlanKind
import fyi.tekio.api.once
import fyi.tekio.app.AppModel
import fyi.tekio.app.Sheet
import fyi.tekio.client.models.CardioEntry
import fyi.tekio.client.models.PlannedSession.Format
import fyi.tekio.client.models.PlannedSession.Kind

/** Writes or rewrites a planned cardio or sport session (RFC 0104), over its tab
 *  so the log form under it stays a log form. Saving logs nothing. */
@Composable
fun SessionPlanSheet(model: AppModel, asked: Sheet.Session) {
    val was = asked.was
    val today = Days.today()
    val missed = was != null && was.date < today
    val day = maxOf(was?.date ?: asked.day ?: today, today)
    var d by remember { mutableStateOf(was?.let { PlanDraft(it, day) } ?: PlanDraft(if (asked.kind == PlanKind.Sport) Kind.SPORT else Kind.CARDIO, day)) }
    val plan = d.plan(was).takeIf { d.day >= today }
    val save = {
        if (plan != null) model.write({ if (was != null) it.editPlan(was.id, plan) else it.addPlan(plan) }, planSaid(missed, was != null)) { model.closeSheet() }
    }
    PlanFrame(model, missed, was != null, plan != null, save) {
        // The kind is picked once: each keeps its own targets.
        if (was == null) Toggle(listOf(Kind.CARDIO to "Cardio", Kind.SPORT to "Sport"), d.kind, { d = d.copy(kind = it) })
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
        Field("Notes (opt.)", d.notes, { d = d.copy(notes = it) }, placeholder = if (d.kind == Kind.SPORT) "e.g. 16:00 game" else "e.g. Easy zone 2")
    }
}

@Composable
private fun Number(label: String, value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier) =
    Field(label, value, onChange, modifier, placeholder = placeholder, keyboardType = KeyboardType.Decimal)
