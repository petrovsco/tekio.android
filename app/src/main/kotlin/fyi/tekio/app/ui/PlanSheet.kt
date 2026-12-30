package fyi.tekio.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import fyi.tekio.api.Days
import fyi.tekio.api.DraftLift
import fyi.tekio.api.LiftPlan
import fyi.tekio.api.Pairing
import fyi.tekio.api.problem
import fyi.tekio.api.savePlan
import fyi.tekio.api.sets
import fyi.tekio.api.timed
import fyi.tekio.app.AppModel
import fyi.tekio.app.Ask
import fyi.tekio.app.Sheet

/** Writes or rewrites a planned lift (RFC 0098), over Weights so the log form
 *  under it stays a log form. Saving logs nothing: a plan counts for nothing
 *  until it is logged. Its day is today or later: work on a past day either
 *  happened, and is logged, or it did not. */
@Composable
fun PlanSheet(model: AppModel, asked: Sheet.Lift) {
    val was = asked.was
    val today = Days.today()
    // A missed plan opens on today: editing it moves it.
    val missed = was != null && was.date < today
    var date by remember { mutableStateOf(maxOf(was?.date ?: asked.day ?: today, today)) }
    var lift by remember {
        mutableStateOf(was?.let { DraftLift(name = it.exercise, timed = it.targets.any { s -> s.timed }).fill(it.targets, null) } ?: DraftLift())
    }
    val (names, failed) = model.shown(Ask.Lifts)
    // A name the app knows decides; a new one is asked, as on the log form
    // (RFC 0107). A plan being edited keeps what it was written as.
    val known = if (was != null && was.exercise == lift.name.trim()) lift.timed else names?.find(lift.name)?.timed
    val timed = known ?: lift.timed ?: false

    // Another open lift of the same day, or one this plan is grouped with: that
    // one comes along to another day, so it stays on offer whatever the date.
    val all = model.rows?.plans.orEmpty()
    val partners = all.filter { p ->
        p.id != was?.id && p.loggedAs == null && (p.date == date || (was?.supersetId != null && p.supersetId == was.supersetId))
    }
    val first = remember { was?.supersetId?.let { g -> partners.find { it.supersetId == g }?.id } }
    var partner by remember { mutableStateOf(first) }

    val ready = (partner == null || partners.any { it.id == partner }) && (names != null || known != null) && lift.name.isNotBlank() &&
        date >= today && lift.texts.sets(timed).isNotEmpty() && lift.texts.problem(timed) == null
    val save = {
        val to = LiftPlan(date, lift.name.trim(), lift.texts.sets(timed))
        val pairing = when (partner) {
            first -> Pairing.AsItWas
            null -> Pairing.Alone
            else -> Pairing.With(partners.first { it.id == partner })
        }
        model.write({ it.savePlan(to, was, pairing, all) }, planSaid(missed, was != null)) { model.closeSheet() }
    }

    PlanFrame(model, missed, was != null, ready, save) {
        Column(Modifier.zIndex(1f)) {
            FieldLabel("Exercise")
            NameField(lift.name, names, { lift = lift.copy(name = it) }) { lift = lift.copy(name = it) }
        }
        if (failed) ReadFailed("The exercise list", { model.read(Ask.Lifts) })
        if (names != null && known == null && lift.name.isNotBlank()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Is it counted in reps or held for time?", style = type(11, Ink.secondary))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (t in listOf(false, true)) Pick(if (t) "Time" else "Reps", timed == t, { lift = lift.copy(timed = t) }, small = true)
            }
        }
        DateField("Date", date, { date = it }, from = today)
        if (partners.isNotEmpty() || partner != null) SelectField(
            "Superset with", partner, listOf(null) + partners.map { it.id }, { id -> partners.find { it.id == id }?.exercise ?: "None" }, { partner = it },
        )
        Column {
            FieldLabel("Targets")
            MovableSets(
                lift.name.ifBlank { "New exercise" }, lift.sets, timed,
                { i, s -> lift = lift.type(i, s) }, { lift = lift.less(it) }, { lift = lift.more() }, { a, b -> lift = lift.move(a, b) },
            )
        }
    }
}
/** What a saved plan's toast says. */
internal fun planSaid(missed: Boolean, edited: Boolean) = if (missed) "Rescheduled" else if (edited) "Plan updated" else "Planned"

/** The sheet a plan is written in, of any kind: what it is for at its head, and
 *  Save at its foot. */
@Composable
internal fun PlanFrame(model: AppModel, missed: Boolean, edited: Boolean, ready: Boolean, onSave: () -> Unit, fields: @Composable ColumnScope.() -> Unit) =
    BottomSheet(if (missed) "Reschedule plan" else if (edited) "Edit plan" else "Add to plan", model::closeSheet, footer = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("Save plan", onSave, Modifier.weight(1f), enabled = ready && !model.writing, working = model.writing)
            Btn("Cancel", model::closeSheet, tone = Tone.Outline)
        }
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column {
                Text(if (missed) "RESCHEDULE" else if (edited) "EDIT PLAN" else "ADD TO PLAN", style = type(10, weight = FontWeight.Bold, tracking = 0.1))
                Text(
                    (if (missed) "Missed. Pick a new day." else if (edited) "Changes the plan, not your log." else "For today or a later day.") +
                        " Nothing counts until you log it.",
                    style = type(11, Ink.secondary), modifier = Modifier.padding(top = 2.dp),
                )
            }
            fields()
        }
    }
