package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import fyi.tekio.api.CardioDraft
import fyi.tekio.api.Entry
import fyi.tekio.api.Logged
import fyi.tekio.api.MobilityDraft
import fyi.tekio.api.SetText
import fyi.tekio.api.SportDraft
import fyi.tekio.api.StretchDraft
import fyi.tekio.api.once
import fyi.tekio.api.plain
import fyi.tekio.api.problem
import fyi.tekio.api.sets
import fyi.tekio.api.text
import fyi.tekio.api.timed
import fyi.tekio.api.typed
import fyi.tekio.app.AppModel
import fyi.tekio.client.models.DonationEntry
import fyi.tekio.client.models.LiftSet

/** What is already on record, corrected in place: one entry, or a superset's
 *  lifts together. */
@Composable
fun EditSheet(model: AppModel, together: List<Logged<*>>) {
    val lifts = together.mapNotNull { l -> (l.entry as? Entry.Lift)?.let { Logged(l.id, it) } }
    if (lifts.isNotEmpty()) LiftsForm(model, lifts) else EntryForm(model, together.single())
}

@Composable
private fun EntryForm(model: AppModel, logged: Logged<*>) = when (val entry = logged.entry) {
    is Entry.Lift -> Unit
    is Entry.Bout -> BoutForm(model, logged, entry)
    is Entry.Sleep -> SleepForm(model, logged, entry)
    is Entry.Weight -> WeightForm(model, logged, entry)
    is Entry.Donation -> DonationForm(model, logged, entry)
    is Entry.Cardio -> CardioForm(model, logged, entry)
    is Entry.Sport -> SportForm(model, logged, entry)
    is Entry.Mobility -> MobilityForm(model, logged, entry)
}

/** @param changed what the fields now say, or null while one of them does not
 *    hold a number: Save waits for it. */
@Composable
private fun Corrected(model: AppModel, title: String, changed: List<Logged<*>>?, fields: @Composable ColumnScope.() -> Unit) = Modal(
    title, model::closeEdit,
    footer = {
        Btn("Cancel", model::closeEdit, Modifier.weight(1f), tone = Tone.Outline)
        Btn("Save", {
            changed?.let { to -> model.write({ p -> to.forEach { p.edit(it.id, it.entry) } }, "Updated!", "Failed to update.") { model.closeEdit() } }
        }, Modifier.weight(1f), enabled = changed != null && !model.writing, working = model.writing)
    },
) { fields() }

/** A lift's sets and their day, or every lift of a superset's (RFC 0106). */
@Composable
private fun LiftsForm(model: AppModel, lifts: List<Logged<Entry.Lift>>) {
    var date by remember { mutableStateOf(lifts[0].entry.date) }
    val grids = remember { lifts.map { mutableStateOf<List<SetText>>(it.entry.sets.map(LiftSet::text)) } }
    // A logged hold stays a hold (RFC 0107).
    val timed = remember { lifts.map { l -> l.entry.sets.any { it.timed } } }
    val changed = lifts.mapIndexed { i, l -> Logged(l.id, l.entry.copy(date = date, sets = grids[i].value.sets(timed[i]))) }
    // Savable only with at least one set each, and none the log would refuse.
    val ok = changed.all { it.entry.sets.isNotEmpty() } && grids.withIndex().all { (i, g) -> g.value.problem(timed[i]) == null }
    val name = lifts[0].entry.exercise
    Corrected(model, "Edit ${if (lifts.size == 1) "Exercise" else groupName(lifts.size)}", changed.takeIf { ok }) {
        if (lifts.size == 1) {
            Text(name, style = type(13, weight = FontWeight.Bold))
            DateField("Date", date, { date = it })
            SetsGrid(name, grids[0].value, timed[0]) { grids[0].value = it }
        } else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            DateField("Date", date, { date = it })
            for ((i, l) in lifts.withIndex()) {
                Column(Modifier.fillMaxWidth().background(Ink.hairline, RoundedCornerShape(3.dp)).framed(Ink.edge, RoundedCornerShape(3.dp)).padding(10.dp)) {
                    Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SupersetBadge()
                        Text(l.entry.exercise, style = type(12, weight = FontWeight.Bold, line = XS))
                    }
                    SetsGrid(l.entry.exercise, grids[i].value, timed[i]) { grids[i].value = it }
                }
            }
        }
    }
}

@Composable
private fun Form(model: AppModel, logged: Logged<*>, title: String, changed: Entry?, fields: @Composable ColumnScope.() -> Unit) {
    Corrected(model, title, changed?.let { listOf(Logged(logged.id, it)) }) {
        fields()
        // Sauna, cold and sleep have no history screen of their own to be deleted from.
        if (logged.entry is Entry.Bout || logged.entry is Entry.Sleep) {
            Btn(
                "Delete entry", { model.write({ it.remove(logged) }, "Deleted", "Failed to delete.") { model.closeEdit() } },
                Modifier.padding(top = 4.dp), tone = Tone.Danger, small = true, enabled = !model.writing, glyph = Glyph.Trash,
            )
        }
    }
}

@Composable
private fun InRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)

@Composable
private fun Number(label: String, value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier) =
    Field(label, value, onChange, modifier, placeholder = placeholder, keyboardType = KeyboardType.Decimal)

/** An empty box is no value; anything else has to be a number. */
private fun optional(text: String): Pair<Double?, Boolean> = typed(text).let { it to (it != null || text.isBlank()) }

@Composable
private fun BoutForm(model: AppModel, logged: Logged<*>, entry: Entry.Bout) {
    var date by remember { mutableStateOf(entry.date) }
    var minutes by remember { mutableStateOf(plain(entry.minutes)) }
    var temp by remember { mutableStateOf(entry.tempC?.let(::plain).orEmpty()) }
    var notes by remember { mutableStateOf(entry.notes.orEmpty()) }
    val (tempC, tempOk) = optional(temp)
    val sauna = entry.kind == Entry.Bout.Kind.Sauna
    Form(
        model, logged, if (sauna) "Edit Sauna Session" else "Edit Cold Session",
        typed(minutes)?.takeIf { tempOk }?.let { Entry.Bout(entry.kind, date, it, tempC, notes.ifBlank { null }) },
    ) {
        InRow {
            DateField("Date", date, { date = it }, Modifier.weight(1f))
            Number("Minutes", minutes, { minutes = it }, "15", Modifier.weight(1f))
            Number("°C (opt.)", temp, { temp = it }, if (sauna) "80" else "10", Modifier.weight(1f))
        }
        Field("Notes (opt.)", notes, { notes = it }, placeholder = "Optional notes")
    }
}

@Composable
private fun SleepForm(model: AppModel, logged: Logged<*>, entry: Entry.Sleep) {
    var date by remember { mutableStateOf(entry.date) }
    var hours by remember { mutableStateOf(plain(entry.hours)) }
    var quality by remember { mutableStateOf(entry.quality) }
    var notes by remember { mutableStateOf(entry.notes.orEmpty()) }
    val night = remember { model.rows?.sleep?.firstOrNull { it.id == logged.id } }
    Form(model, logged, "Edit Sleep", typed(hours)?.let { Entry.Sleep(date, it, quality, notes.ifBlank { null }) }) {
        InRow {
            DateField("Date", date, { date = it }, Modifier.weight(1f))
            Number("Hours", hours, { hours = it }, "7.5", Modifier.weight(1f))
        }
        night?.score?.let { score ->
            Row(
                Modifier.fillMaxWidth().background(Ink.hairline, RoundedCornerShape(3.dp)).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("GARMIN SLEEP SCORE", style = Type.label(9, 0.14))
                Text(plain(score), style = type(13, weight = FontWeight.Bold))
                night.scoreQualifier?.let { Text(it.lowercase(), style = type(11, Ink.label)) }
            }
        }
        Rating("Quality (opt.)", quality) { quality = it }
        Field("Notes (opt.)", notes, { notes = it }, placeholder = "e.g. woke up once")
    }
}

@Composable
private fun WeightForm(model: AppModel, logged: Logged<*>, entry: Entry.Weight) {
    var date by remember { mutableStateOf(entry.date) }
    var kg by remember { mutableStateOf(plain(entry.kg)) }
    Form(model, logged, "Edit Body Weight", typed(kg)?.let { Entry.Weight(date, it) }) {
        InRow {
            DateField("Date", date, { date = it }, Modifier.weight(1f))
            Number("Weight (kg)", kg, { kg = it }, "70.5", Modifier.weight(1f))
        }
    }
}

@Composable
private fun DonationForm(model: AppModel, logged: Logged<*>, entry: Entry.Donation) {
    var date by remember { mutableStateOf(entry.date) }
    var type by remember { mutableStateOf(entry.type) }
    var notes by remember { mutableStateOf(entry.notes) }
    Form(model, logged, "Edit Donation", Entry.Donation(date, type, notes)) {
        InRow {
            DateField("Date", date, { date = it }, Modifier.weight(1f))
            SelectField("Type", type, DonationEntry.Type.entries, { it.value }, { type = it }, Modifier.weight(1f))
        }
        Field("Notes (opt.)", notes, { notes = it }, placeholder = "Optional notes")
    }
}

@Composable
private fun CardioForm(model: AppModel, logged: Logged<*>, entry: Entry.Cardio) {
    var d by remember { mutableStateOf(CardioDraft(entry)) }
    Form(model, logged, "Edit Cardio Session", d.entry()) { CardioFields(d, d.day ?: entry.date) { d = it } }
}

@Composable
private fun SportForm(model: AppModel, logged: Logged<*>, entry: Entry.Sport) {
    var d by remember { mutableStateOf(SportDraft(entry)) }
    val rows = model.rows
    // Another name here is a correction, so it brings nothing with it.
    Form(model, logged, "Edit Sport Session", rows?.let { d.entry(it.sportTypes) }) {
        if (rows != null) SportFields(d, d.day ?: entry.date, rows, { d = d.copy(sport = it) }) { d = it }
    }
}

@Composable
private fun MobilityForm(model: AppModel, logged: Logged<*>, entry: Entry.Mobility) {
    var d by remember { mutableStateOf(MobilityDraft(entry)) }
    val known = remember { model.rows?.mobility.orEmpty().flatMap { m -> m.exercises.map { it.name } }.once() }
    Form(model, logged, "Edit Mobility Session", d.entry()) {
        DateField("Date", d.day ?: entry.date, { d = d.copy(day = it) })
        for ((i, s) in d.stretches.withIndex()) {
            Column(Modifier.zIndex((d.stretches.size - i).toFloat())) {
                Row(Modifier.zIndex(1f).padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StretchName(i, s, "Exercise", known, model.rows?.exerciseAliases.orEmpty(), Modifier.weight(1f)) { d = d.with(i, s.copy(name = it)) }
                    SmallGlyph(Glyph.Trash, "Remove exercise ${i + 1}") { d = d.copy(stretches = d.stretches.filterIndexed { j, _ -> j != i }) }
                }
                Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StretchMinutes("Exercise ${i + 1}", s, "Duration (min)", Modifier.weight(1f)) { d = d.with(i, it) }
                    Field("Exercise ${i + 1}, notes", s.notes, { d = d.with(i, s.copy(notes = it)) }, Modifier.weight(1f), bare = true, placeholder = "Notes (opt.)")
                }
                Hairline(ink = Ink.hairline)
            }
        }
        Underlined("+ Add exercise") { d = d.copy(stretches = d.stretches + StretchDraft()) }
    }
}
