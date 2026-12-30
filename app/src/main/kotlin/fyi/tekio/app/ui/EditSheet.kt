package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import fyi.tekio.api.Entry
import fyi.tekio.api.Logged
import fyi.tekio.api.plain
import fyi.tekio.api.typed
import fyi.tekio.app.AppModel
import fyi.tekio.client.models.DonationEntry

/** An entry already on record, corrected in place. */
@Composable
fun EditSheet(model: AppModel, logged: Logged<*>) = when (val entry = logged.entry) {
    is Entry.Lift -> Unit // Corrected on Weights, which the phone does not have yet.
    is Entry.Bout -> BoutForm(model, logged, entry)
    is Entry.Sleep -> SleepForm(model, logged, entry)
    is Entry.Weight -> WeightForm(model, logged, entry)
    is Entry.Donation -> DonationForm(model, logged, entry)
}

/** @param changed the entry as the fields now say it, or null while one of them
 *    does not hold a number: Save waits for it. */
@Composable
private fun Form(model: AppModel, logged: Logged<*>, title: String, changed: Entry?, fields: @Composable () -> Unit) {
    Modal(
        title, model::closeEdit,
        footer = {
            Btn("Cancel", model::closeEdit, Modifier.weight(1f), tone = Tone.Outline)
            Btn("Save", {
                changed?.let { to -> model.write({ it.edit(logged.id, to) }, "Updated!", "Failed to update.") { model.closeEdit() } }
            }, Modifier.weight(1f), enabled = changed != null && !model.writing, working = model.writing)
        },
    ) {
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
    Field(label, value, onChange, modifier, placeholder, KeyboardType.Decimal)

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
