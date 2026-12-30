package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import fyi.tekio.api.DraftLift
import fyi.tekio.api.LiftNames
import fyi.tekio.api.beats
import fyi.tekio.api.dayAmongOthers
import fyi.tekio.api.nameKey
import fyi.tekio.api.problem
import fyi.tekio.api.sets
import fyi.tekio.api.timed
import fyi.tekio.api.words
import fyi.tekio.app.AppModel
import fyi.tekio.app.Ask
import fyi.tekio.app.LogForm
import fyi.tekio.client.models.FinishViewChange
import fyi.tekio.client.models.LiftSet
import fyi.tekio.client.models.LiftView
import fyi.tekio.client.models.PlannedExercise
import kotlinx.coroutines.flow.first

private val corner = RoundedCornerShape(3.dp)

/** The log form (RFC 0106): one lift, or several side by side, each set in the
 *  log the moment it is ticked.
 *
 *  @param onShow a lift was picked or switched to: the chart follows it.
 *  @param toTop brings the form's top into view. */
@Composable
fun LogCard(model: AppModel, onShow: (String) -> Unit, toTop: () -> Unit, modifier: Modifier = Modifier) {
    val form = model.log
    val draft = form.draft
    val lift = draft.lift
    val (names, namesFailed) = model.shown(Ask.Lifts)
    val timed = form.timed(lift)
    val past = past(model, lift)

    Card(modifier) {
        Column(Modifier.padding(10.dp)) {
            CardTitle("Log Exercise")
            // The switcher shows once a lift is on the form, so another one can join it.
            if (draft.lifts.size > 1 || lift.touched) Switcher(form, onShow, toTop)
            val plan = form.planOf(lift)
            plan?.let { FromPlan(it, lift, form) }
            Column(Modifier.zIndex(1f).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.zIndex(1f)) {
                    FieldLabel("Exercise")
                    if (lift.saved) Text(lift.name, style = type(13, weight = FontWeight.Bold), modifier = Modifier.padding(vertical = 4.dp))
                    else NameField(lift.name, names, form::name) {
                        form.pick(it)
                        onShow(it)
                    }
                }
                if (namesFailed) ReadFailed("The exercise list", { model.read(Ask.Lifts) })
                if (names != null && asksMovement(names, lift)) {
                    key(nameKey(lift.name)) {
                        MovementQuestion(names.movements, lift.pattern, form::movement, timed, form::hold)
                    }
                }
                past?.let { Past(it, lift, plan, form) }
                DateField("Date", draft.date, form::date, enabled = draft.lifts.none { it.saved })
            }
            Box(Modifier.padding(bottom = 12.dp)) {
                key(lift.id) {
                    MovableSets(lift.name.ifBlank { "New exercise" }, lift.sets, timed, form::type, form::less, form::more, form::move, form::tick)
                }
            }
            Best(model, lift, timed, past)
            Finish(form)
        }
    }
}

/** The plan the form was filled from (RFC 0098), and the way back to it. Sets
 *  already in the log would come out with it, so that is asked first. */
@Composable
private fun FromPlan(plan: PlannedExercise, lift: DraftLift, form: LogForm) {
    var asks by remember(lift.id) { mutableStateOf(false) }
    Row(
        Modifier.padding(bottom = 10.dp).fillMaxWidth().background(Ink.plannedTint, corner).dashed(Ink.planned).padding(horizontal = 11.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val words = type(11, Ink.secondary, line = 1.375)
        // One line always: a long name is cut short, never the way back.
        Text(
            buildAnnotatedString {
                append("From today's plan: ")
                withStyle(SpanStyle(Ink.primary, fontWeight = FontWeight.Bold)) { append(plan.exercise) }
            },
            style = words, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (asks) {
            Text("Take ${lift.ticked} logged set${if (lift.ticked == 1) "" else "s"} out?", style = words)
            YesNo({ asks = false; form.backToPlan() }, { asks = false })
        } else Text(
            "Back to plan", style = words.copy(color = Ink.label),
            modifier = Modifier.clickable(role = Role.Button) { if (lift.ticked > 0) asks = true else form.backToPlan() },
        )
    }
}

/** What the API says of the lift on the form, or null while it has no past.
 *  The lift being logged is not its own "last": its ticked sets are in the log
 *  already. */
private class Past(val name: String, val view: LiftView?, val failed: Boolean, val retry: () -> Unit)

@Composable
private fun past(model: AppModel, lift: DraftLift): Past? {
    val name = lift.name.trim()
    val logged = model.rows?.weights.orEmpty().any { it.id != lift.entryId && it.exercise.equals(name, ignoreCase = true) }
    if (name.isEmpty() || !logged) return null
    val ask = Ask.Lift(name, lift.entryId)
    val (view, failed) = model.shown(ask)
    // The first tick gives the lift its entry, and so asks again: what was
    // there stays until the answer is here.
    var last by remember(name) { mutableStateOf<LiftView?>(null) }
    if (view != null && last !== view) last = view
    if (model.log.toFill == lift.id) LaunchedEffect(ask) {
        val now = snapshotFlow { model.viewed(ask) }.first { it.fresh && it.view != null }.view
        model.log.fillPicked(lift.id, now?.fills?.firstOrNull())
    }
    return Past(name, view ?: last, failed && last == null) { model.read(ask) }
}

/** The movement question (RFC 0074) is for a name nothing knows. While a name
 *  is still being typed, one the list can still complete is not a new lift: the
 *  question waits until nothing matches or the sets are being entered. */
private fun asksMovement(names: LiftNames, lift: DraftLift): Boolean {
    val key = nameKey(lift.name)
    if (key.isEmpty() || !names.isNew(lift.name)) return false
    return names.offered.none { names.matches(it.name, key) } || lift.texts.any { it.weight.isNotEmpty() || it.count.isNotEmpty() }
}

/** The lifts on the form, the one showing with a × on it, and a slot for one more. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Switcher(form: LogForm, onShow: (String) -> Unit, toTop: () -> Unit) {
    val draft = form.draft
    Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (draft.together) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SupersetBadge()
            Text(groupName(draft.lifts.size).uppercase(), style = MicroLabel)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for ((i, l) in draft.lifts.withIndex()) {
                val on = i == draft.active
                val name = l.name.trim().ifEmpty { "New exercise" }
                Row(
                    Modifier.height(IntrinsicSize.Min).background(if (on) Ink.primary else Ink.card, corner)
                        .framed(if (on) Ink.primary else Ink.edge, corner),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val ink = if (on) Ink.card else Ink.secondary
                    Row(
                        Modifier.clickable(role = Role.Tab) {
                            form.show(i)
                            if (l.name.isNotEmpty()) onShow(l.name)
                        }.selected(on).padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (l.ticked > 0) Icon(Glyph.Check, 10.dp, ink)
                        Text(name, style = type(10, ink, FontWeight.SemiBold))
                    }
                    // The × sits on the chip it removes, and asks first.
                    if (on) Row(
                        Modifier.fillMaxHeight().clickable(role = Role.Button) { form.askDrop(l.id) }
                            .semantics { contentDescription = "Remove ${l.name.trim().ifEmpty { "this exercise" }}" }.padding(start = 6.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.width(1.dp).height(12.dp).background(Ink.card.copy(alpha = 0.4f)))
                        Icon(Glyph.Close, 11.dp, ink)
                    }
                }
            }
            // Dashed: a slot for a lift, not one already on the form.
            Text(
                "+ Exercise", style = type(10, Ink.secondary, FontWeight.SemiBold),
                modifier = Modifier.background(Ink.card, corner).clickable(role = Role.Button) {
                    form.addLift()
                    toTop()
                }.dashed(Ink.label).padding(horizontal = 9.dp, vertical = 4.dp),
            )
        }
    }
}

/** A dashed edge: a slot, or something that has not happened. */
fun Modifier.dashed(ink: Color, corner: Dp = 3.dp) = drawBehind {
    val line = 1.dp.toPx()
    drawRoundRect(
        ink, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius(corner.toPx() - line / 2),
        Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3 * line, 3 * line))),
    )
}

/** A typed name, and under it the lifts it could still become. */
@Composable
fun NameField(value: String, names: LiftNames?, onChange: (String) -> Unit, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val found = remember(value, names) { names?.suggest(value).orEmpty() }
    Box(Modifier.zIndex(1f).onFocusChanged { open = it.hasFocus }) {
        Field("Exercise", value, { onChange(it); open = true }, bare = true, placeholder = "e.g. Bench Press", onDone = focus::clearFocus)
        if (open && found.isNotEmpty()) Under {
            Column(Modifier.fillMaxWidth().background(Ink.card, corner).framed(Ink.primary, corner)) {
                for (m in found) {
                    Text(
                        buildAnnotatedString {
                            append(m.name)
                            // Why this row is here, so picking it never feels like the app's guess.
                            m.via?.let {
                                withStyle(SpanStyle(color = Ink.secondary)) {
                                    append(" · matched ")
                                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(it) }
                                }
                            }
                        },
                        style = type(12, line = XS),
                        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) {
                            onPick(m.name)
                            open = false
                            focus.clearFocus()
                        }.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

/** Content laid over whatever follows, 4 dp under its box, so that opening it
 *  moves nothing. */
@Composable
private fun BoxScope.Under(content: @Composable () -> Unit) = Box(
    Modifier.align(Alignment.BottomStart).layout { it, limits ->
        val list = it.measure(limits.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        layout(list.width, 0) { list.place(0, 4.dp.roundToPx()) }
    },
) { content() }

/** The sessions the sets can be filled from (RFC 0117), and the one quoted. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Past(past: Past, lift: DraftLift, plan: PlannedExercise?, form: LogForm) {
    val fills = past.view?.fills.orEmpty()
    // Only until the first set is in the log, and only with a choice to make.
    val choice = if (plan != null) fills.isNotEmpty() else fills.distinctBy { it.id }.size > 1
    if (!lift.saved && choice) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("FILL SETS FROM", style = Type.label(9, 0.14))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            plan?.let { Pick("Plan", lift.from == null, { form.fill(it) }) }
            for (f in fills) Pick(f.label, lift.from == f.from, { form.fill(f) })
        }
    }
    (fills.find { it.from == lift.from } ?: fills.firstOrNull())?.let {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(Ink.primary, fontWeight = FontWeight.Bold)) { append("${it.label} (${it.day}):") }
                append(" ${it.line}")
            },
            style = type(11, Ink.secondary),
            modifier = Modifier.fillMaxWidth().background(Ink.hairline, corner).padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
    if (past.failed) ReadFailed("Your last ${past.name} sessions", past.retry)
}

/** The answer to "was that set to failure?", for exactly the sets it was asked of. */
private enum class Max { Asking, ToFailure, Submax }

/** A personal best among the typed sets, and the one-rep max on demand. */
@Composable
private fun Best(model: AppModel, lift: DraftLift, timed: Boolean, past: Past?) {
    // Only sets that could be saved: an impossible one is nobody's best.
    val typed = remember(lift.sets, timed) { lift.texts.sets(timed).filter { it.problem() == null } }
    val about = model.viewed(Ask.Weights).view?.oneRepMax
    // Without a past every set is a best; until its past is read, none is.
    val bests = if (past == null) emptyList() else past.view?.bests
    val best = bests?.let { b -> typed.find { it.beats(b) } }
    val offered = typed.any { !it.timed && it.weight > 0 && it.reps <= (about?.upToReps ?: 0) }
    if (best == null && !offered) return
    var asked by remember(lift.id, nameKey(lift.name), typed) { mutableStateOf<Max?>(null) }
    Column(
        Modifier.padding(bottom = 12.dp).fillMaxWidth().background(Ink.hairline, corner).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // A best is a stated fact, not an urgency, so it takes the outline tone.
        best?.let {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (it.timed) "LONGEST HOLD" else "PERSONAL BEST", style = Type.label(9, 0.14), modifier = Modifier.weight(1f))
                Text(it.words(), style = type(11, Ink.secondary))
                Text(
                    "PR", style = type(8, Ink.secondary, FontWeight.Bold, tracking = 0.08),
                    modifier = Modifier.framed(Ink.edge, RoundedCornerShape(2.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        if (!offered) return@Column
        val note = type(10, Ink.label, line = 1.375)
        when (asked) {
            null -> ActChip("Estimate 1RM") { asked = Max.Asking }
            Max.Asking -> WasItToFailure { YesNo({ asked = Max.ToFailure }, { asked = Max.Submax }) }
            Max.Submax -> about?.let { Text(it.notToFailure, style = note) }
            Max.ToFailure -> OneRepMax(model, typed)
        }
    }
}

@Composable
private fun WasItToFailure(beside: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text("Was that set taken to failure?", style = type(11, Ink.secondary), modifier = Modifier.weight(1f))
    beside()
}

@Composable
private fun OneRepMax(model: AppModel, sets: List<LiftSet>) {
    val ask = Ask.Max(sets)
    val (answer, failed) = model.shown(ask)
    if (failed) ReadFailed("Your 1RM", { model.read(ask) })
    // The question stays until its answer is here.
    else if (answer == null) WasItToFailure { Spinner(13.dp, Ink.primary) }
    answer?.max?.let {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(it.label.uppercase(), style = Type.label(9, 0.14), modifier = Modifier.weight(1f))
                Text(it.value, style = type(13, weight = FontWeight.Bold))
            }
            Text(it.note, style = type(10, Ink.label, line = 1.375))
        }
    }
}

/** The form's own buttons, or what Finish has to ask first. */
@Composable
private fun Finish(form: LogForm) {
    val draft = form.draft
    val unticked = form.unticked
    if (unticked.isNotEmpty()) {
        val n = unticked.sumOf { it.sets.size }
        Column(Modifier.fillMaxWidth().background(Ink.hairline, corner).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val which = unticked.joinToString("; ") { "${it.lift.name.trim()} set${if (it.sets.size == 1) "" else "s"} ${it.sets.joinToString(", ")}" }
            Text(
                "${if (n == 1) "1 set isn’t" else "$n sets aren’t"} ticked: $which. Log ${if (n == 1) "it" else "them"} as done?",
                style = type(12, line = 1.375),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Cancel", form::leaveUnticked, Modifier.weight(1f), tone = Tone.Outline)
                Btn("Only ticked", { form.answer(LogForm.Rest.Leave) }, Modifier.weight(1f), tone = Tone.Outline)
                Btn("Log all", { form.answer(LogForm.Rest.Log) }, Modifier.weight(1f))
            }
        }
        return
    }
    val busy = form.busy
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // With more than one lift on the form, the one showing can be finished alone.
        if (draft.lifts.size > 1) Btn(
            "${if (draft.lift.ticked > 0) "Finish" else "Save"} this one", { form.finish(listOf(draft.lift.id)) },
            Modifier.weight(1f), tone = Tone.Outline, enabled = busy == null, working = busy == LogForm.Busy.One,
        )
        // The button names everything it will save, not only the lift showing.
        val what = when {
            draft.together -> groupName(draft.lifts.size).lowercase()
            draft.lifts.size > 1 -> "${draft.lifts.size} exercises"
            else -> "exercise"
        }
        Btn(
            "${if (draft.lifts.any { it.ticked > 0 }) "Finish" else "Save"} $what", { form.finish() },
            Modifier.weight(1f), enabled = busy == null, working = busy == LogForm.Busy.All,
        )
    }
}

/** What the form asks over the whole screen: to take a lift off it, and to
 *  finish one whose last set was just ticked. */
@Composable
fun LogQuestions(model: AppModel) {
    val form = model.log
    val said = type(13, line = 1.375)
    // Asked for with one set left to tick, so the dialog opens with its map.
    val change = form.finishing?.let { Ask.Finish(it) }?.let { it to model.shown(it) }
    form.draft.lifts.find { it.id == form.dropping }?.let { l ->
        Modal("Remove ${l.name.trim().ifEmpty { "this exercise" }}?", { form.askDrop(null) }, footer = {
            Btn("Cancel", { form.askDrop(null) }, Modifier.weight(1f), tone = Tone.Outline)
            Btn("Remove", { form.drop(l.id) }, Modifier.weight(1f), tone = Tone.Danger)
        }) { Text(dropped(l, form), style = said) }
        return
    }
    form.finished?.let { group ->
        val names = group.map { it.name.trim() }
        Modal("Finish ${if (group.size > 1) "the ${groupName(group.size).lowercase()}" else names[0]}?", form::notYet, footer = {
            Btn("Not yet", form::notYet, Modifier.weight(1f), tone = Tone.Outline)
            Btn("Finish", form::finishDone, Modifier.weight(1f))
        }) {
            Text("Every set of ${names.joinToString(" and ")} is ticked.", style = said)
            change?.let { (ask, viewed) ->
                viewed.view?.change?.let { FinishMaps(it) }
                if (viewed.failed) ReadFailed("The body map", { model.read(ask) })
            }
        }
    }
}

/** What taking the lift off the form does and does not change. */
private fun dropped(l: DraftLift, form: LogForm): String {
    val timed = form.timed(l)
    val left = l.sets.count { !it.ticked && it.text.filled(timed) }
    if (l.ticked == 0 && form.planOf(l) != null) return "It goes back to your Planned card. Nothing in your log changes."
    if (l.ticked == 0) return "It comes off the form, with what you typed for it. Nothing in your log changes."
    val stays = if (l.ticked == 1) "Its logged set stays" else "Its ${l.ticked} logged sets stay"
    val lost = when (left) {
        0 -> ""
        1 -> " The unticked set is dropped."
        else -> " The $left unticked sets are dropped."
    }
    return "$stays in your log, dated ${dayAmongOthers(form.draft.date, midSentence = true)}.$lost"
}

/** Home's body map before and after, side by side, and the sets each reached
 *  muscle gains (RFC 0115), as the API prints it. */
@Composable
private fun FinishMaps(change: FinishViewChange) = Column {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (m in change.maps) Column(Modifier.weight(1f)) {
            Text(m.label.uppercase(), style = type(10, Ink.secondary, tracking = 0.08), modifier = Modifier.padding(bottom = 2.dp))
            BodyMapView(m.zones, trained = change.trained.toSet(), compact = true)
        }
    }
    Text(change.caption, style = type(10, Ink.secondary), modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
    val row = type(12, Ink.secondary)
    for (r in change.rows) {
        Hairline()
        Row(Modifier.padding(vertical = 4.dp).semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
            Text(r.muscle, style = type(12, weight = FontWeight.SemiBold, tracking = 0.04), modifier = Modifier.weight(1f))
            Text(r.before, style = row)
            Text("→", style = row.copy(textAlign = TextAlign.Center), modifier = Modifier.width(24.dp).semantics { contentDescription = "to" })
            Text(r.after, style = type(12, weight = FontWeight.SemiBold, align = TextAlign.End), modifier = Modifier.width(32.dp))
        }
    }
    // "This exercise: mostly hypertrophy, 6 of 6 sets."
    Column(Modifier.padding(top = 8.dp)) {
        for (m in change.mix) Text(
            buildAnnotatedString {
                withStyle(SpanStyle(Ink.secondary)) { append("${m.label}:") }
                append(" mostly ")
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(m.mostly) }
                withStyle(SpanStyle(Ink.secondary)) { append(", ${m.count}") }
            },
            style = type(12, line = 1.375),
        )
    }
}
