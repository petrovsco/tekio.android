package fyi.tekio.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fyi.tekio.api.Days
import fyi.tekio.api.Entry
import fyi.tekio.api.LiftNames
import fyi.tekio.api.Logged
import fyi.tekio.api.nameKey
import fyi.tekio.api.plain
import fyi.tekio.api.typed
import fyi.tekio.app.AppModel
import fyi.tekio.app.Ask
import fyi.tekio.client.models.LiftSet
import fyi.tekio.client.models.MovementAreaChoicesInner.Pattern
import fyi.tekio.client.models.MuscleLift
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToLong

// Logging sets from a muscle: which exercise, then its sets. It goes through an
// exercise on purpose: sets classify into adaptations by their reps, so a bare
// set count would write data no read can use.

private val corner = RoundedCornerShape(3.dp)

/** A first set to step from: eight reps, or a 30 s hold, at bodyweight. */
private fun firstSet(timed: Boolean) = if (timed) LiftSet(0.0, 1.0, 30.0) else LiftSet(0.0, 8.0)

/** The lift being logged, as its form stands. */
class LiftDraft(lift: MuscleLift) {
    val name = lift.name
    val fromLast = lift.sets.isNotEmpty()

    /** A hold, counted in seconds (RFC 0107). */
    var timed by mutableStateOf(lift.timed)
        private set
    var sets by mutableStateOf(lift.sets.ifEmpty { listOf(firstSet(lift.timed)) })

    /** The movement question's answer for a name nothing knows (RFC 0074). */
    var pattern by mutableStateOf<Pattern?>(null)

    fun hold(on: Boolean) {
        timed = on
        sets = sets.map { if ((it.seconds != null) == on) it else firstSet(on).copy(weight = it.weight) }
    }
}

/** How many rows of the list a frame draws: a screenful. */
private const val ROWS_A_FRAME = 16

/** Every exercise that can feed the muscle, as the API orders them. A search
 *  covers the whole catalogue and everything logged, by name or by any of its
 *  spellings; a match that does not train this muscle says so. */
@Composable
fun PickLift(model: AppModel, muscle: String, saved: Saved?, onUndone: () -> Unit, onBack: () -> Unit, onPick: (LiftDraft) -> Unit) {
    val lifts = model.viewed(Ask.MuscleLifts(muscle))
    val (names, namesFailed) = model.viewed(Ask.Lifts)
    val choices = lifts.view?.lifts
    var query by remember { mutableStateOf("") }
    val sought = nameKey(query)
    val shown = remember(sought, choices, names) { found(muscle, sought, choices, names) }
    val newName = query.trim().takeIf { sought.isNotEmpty() && names?.unknown(query) == true }
    BottomSheet(
        "Log sets for $muscle", model::closeSheet,
        footer = {
            saved?.let { SavedNote(model, it, onUndone) }
            FootButton("Done", onBack, solid = false)
        },
    ) { close ->
        val again = saved != null || choices.orEmpty().any { it.today }
        StepHeader("${if (again) "ADD ANOTHER" else "LOG SETS"} FOR ${muscle.uppercase()}", onBack, close)
        Search(query) { query = it }
        // A broad search finds hundreds: the first screenful at once, the rest
        // over the next frames, so typing never waits for them.
        var drawn by remember(shown) { mutableIntStateOf(ROWS_A_FRAME) }
        LaunchedEffect(shown) {
            while (drawn < shown.size) {
                withFrameNanos { }
                drawn += ROWS_A_FRAME
            }
        }
        for (lift in shown.take(drawn)) key(lift.name) { LiftRow(lift) { onPick(LiftDraft(lift)) } }
        if (lifts.failed) ReadFailed("The exercises for $muscle", { model.read(Ask.MuscleLifts(muscle)) }, Modifier.padding(vertical = 12.dp))
        if (sought.isNotEmpty() && namesFailed) ReadFailed("The exercise list", { model.read(Ask.Lifts) }, Modifier.padding(vertical = 12.dp))
        if (choices != null && (sought.isEmpty() || names != null) && shown.isEmpty() && newName == null) {
            Text("Nothing in your log feeds $muscle yet.", style = type(12, Ink.secondary).merge(pretty), modifier = Modifier.padding(vertical = 12.dp))
        }
        newName?.let { name ->
            Row(
                Modifier.padding(top = if (shown.isEmpty()) 2.dp else 8.dp).fillMaxWidth()
                    .clickable(role = Role.Button) { onPick(LiftDraft(MuscleLift(name, "", false, names?.find(name)?.timed == true, emptyList()))) }
                    .framed(Ink.primary, corner).heightIn(min = 50.dp).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Glyph.Plus, 14.dp, Ink.primary)
                Text("Log “$name” as a new exercise", style = type(13, weight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun found(muscle: String, sought: String, choices: List<MuscleLift>?, names: LiftNames?): List<MuscleLift> {
    if (choices == null || sought.isEmpty()) return choices.orEmpty()
    val own = choices.map { nameKey(it.name) }.toSet()
    val others = names?.searchable.orEmpty().filter { nameKey(it.name) !in own }
        .map { MuscleLift(it.name, "does not count for $muscle", false, it.timed, emptyList()) }
    return (choices + others).filter { names?.matches(it.name, sought) ?: (sought in nameKey(it.name)) }
}

@Composable
private fun Search(value: String, onChange: (String) -> Unit) {
    BasicTextField(
        value, onChange, singleLine = true, textStyle = type(14), cursorBrush = SolidColor(Ink.primary),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp).fillMaxWidth().semantics { contentDescription = "Search exercises" },
        decorationBox = { field ->
            Row(
                Modifier.framed(Ink.primary, corner).heightIn(min = 42.dp).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Glyph.Search, 14.dp, Ink.label)
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text("Search exercises", style = type(14, Ink.label))
                    field()
                }
            }
        },
    )
}

@Composable
private fun LiftRow(lift: MuscleLift, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 51.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(lift.name, style = type(14, weight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(lift.line, style = type(11, Ink.secondary))
        }
        if (lift.today) Text("TODAY ✓", style = type(10, Ink.accent, FontWeight.Bold, tracking = 0.08))
        else Icon(Glyph.ArrowRight, 14.dp, Ink.label)
    }
    Hairline()
}

/** One lift's sets, stepped or typed, then one Save to today's session. */
@Composable
fun LogSets(model: AppModel, muscle: String, draft: LiftDraft, onBack: () -> Unit, onSaved: (Saved) -> Unit) {
    val names = model.viewed(Ask.Lifts).view
    val count = "${draft.sets.size} ${if (draft.sets.size == 1) "set" else "sets"}"
    BottomSheet(
        "${draft.name} sets", model::closeSheet,
        footer = {
            FootButton(if (model.writing) "Saving…" else "Save $count", enabled = !model.writing && draft.sets.isNotEmpty(), onClick = {
                val entry = Entry.Lift(Days.today(), draft.name, draft.sets, pattern = draft.pattern)
                model.write({ it.add(entry) }) { id -> onSaved(Saved("${draft.name}: $count saved", Logged(id, entry))) }
            })
        },
    ) { close ->
        StepHeader(draft.name.uppercase(), onBack, close)
        if (names != null && names.unknown(draft.name)) {
            Column(Modifier.padding(bottom = 8.dp)) {
                MovementQuestion(names.movements, draft.pattern, { draft.pattern = it }, draft.timed, draft::hold)
                val movement = names.movements.flatMap { it.choices }.find { it.pattern == draft.pattern }
                if (movement != null && muscle !in movement.muscles) {
                    Text("That movement does not count for $muscle.", style = type(11, Ink.secondary), modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        Text(
            if (draft.fromLast) "From last time. Step the numbers to today’s." else "Step the numbers to what you did.",
            style = type(11, Ink.label), modifier = Modifier.padding(bottom = 4.dp),
        )
        val change = { i: Int, to: LiftSet -> draft.sets = draft.sets.mapIndexed { j, s -> if (j == i) to else s } }
        for ((i, set) in draft.sets.withIndex()) {
            val said = "Set ${i + 1}"
            Row(Modifier.heightIn(min = 51.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("SET ${i + 1}", style = type(10, Ink.label, tracking = 0.06), modifier = Modifier.width(34.dp))
                if (draft.timed) {
                    Stepper(set.seconds ?: 0.0, "s", 5.0, "$said seconds", Modifier.weight(1f), whole = true) { change(i, set.copy(reps = 1.0, seconds = it)) }
                } else {
                    Stepper(set.reps, "reps", 1.0, "$said reps", Modifier.weight(1f), whole = true) { change(i, set.copy(reps = it)) }
                }
                Stepper(set.weight, "kg", 2.5, "$said weight", Modifier.weight(1f)) { change(i, set.copy(weight = it)) }
                Box(
                    Modifier.size(36.dp, 44.dp).clickable(role = Role.Button) { draft.sets = draft.sets.filterIndexed { j, _ -> j != i } }
                        .semantics { contentDescription = "Remove set ${i + 1}" },
                    contentAlignment = Alignment.Center,
                ) { Icon(Glyph.Close, 14.dp, Ink.label) }
            }
            Hairline()
        }
        Box(
            Modifier.padding(top = 8.dp).fillMaxWidth().height(44.dp)
                .clickable(role = Role.Button) { draft.sets += draft.sets.lastOrNull() ?: firstSet(draft.timed) }
                .drawBehind {
                    val line = 1.dp.toPx()
                    val dash = PathEffect.dashPathEffect(floatArrayOf(3 * line, 3 * line))
                    drawRoundRect(
                        Ink.outline, Offset(line / 2, line / 2), Size(size.width - line, size.height - line),
                        CornerRadius(2.5.dp.toPx()), Stroke(line, pathEffect = dash),
                    )
                },
            contentAlignment = Alignment.Center,
        ) { Text("+ Add a set", style = type(13, Ink.secondary, FontWeight.SemiBold)) }
        Text(
            "Saves to today’s session. Reps are what classify the sets into an adaptation.",
            style = type(10, Ink.label).merge(pretty), modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** − value + around a typed field, every part a full thumb's height. */
@Composable
private fun Stepper(value: Double, unit: String, step: Double, label: String, modifier: Modifier, whole: Boolean = false, onChange: (Double) -> Unit) {
    // What the field shows while it is being typed in. An emptied field stays
    // empty, rather than snapping to 0 and putting a 0 in front of the next digit.
    var draft by remember { mutableStateOf<String?>(null) }
    val set = { v: Double -> onChange(max(0.0, if (whole) floor(v) else v)) }
    val bump = { by: Double ->
        draft = null
        set(((value + by) * 100).roundToLong() / 100.0)
    }
    Row(modifier.height(44.dp).framed(Ink.edge, corner), verticalAlignment = Alignment.CenterVertically) {
        Sign("−", "Less, $label") { bump(-step) }
        BasicTextField(
            draft ?: plain(value),
            {
                draft = it
                if (it.isBlank()) set(0.0) else typed(it)?.let(set)
            },
            singleLine = true, textStyle = type(15, weight = FontWeight.Bold).copy(textAlign = TextAlign.Center), cursorBrush = SolidColor(Ink.primary),
            keyboardOptions = KeyboardOptions(keyboardType = if (whole) KeyboardType.Number else KeyboardType.Decimal, imeAction = ImeAction.Done),
            modifier = Modifier.weight(1f).fillMaxHeight().onFocusChanged { if (!it.isFocused) draft = null }.semantics { contentDescription = label },
            decorationBox = { field ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(Modifier.weight(1f)) { field() }
                    Text(unit, style = type(10, Ink.label), modifier = Modifier.padding(end = 2.dp))
                }
            },
        )
        Sign("+", "More, $label") { bump(step) }
    }
}

@Composable
private fun Sign(sign: String, says: String, onClick: () -> Unit) {
    Box(
        Modifier.width(36.dp).fillMaxHeight().clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = says },
        contentAlignment = Alignment.Center,
    ) { Text(sign, style = type(18, weight = FontWeight.Bold)) }
}
