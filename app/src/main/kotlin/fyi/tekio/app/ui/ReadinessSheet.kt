package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import fyi.tekio.api.Days
import fyi.tekio.api.Entry
import fyi.tekio.api.Logged
import fyi.tekio.api.dayAmongOthers
import fyi.tekio.api.logged
import fyi.tekio.api.oneDecimal
import fyi.tekio.api.plain
import fyi.tekio.api.typed
import fyi.tekio.app.AppModel
import fyi.tekio.app.Sheet
import fyi.tekio.app.Tab
import fyi.tekio.client.models.CheckInAnswers
import fyi.tekio.client.models.ReadinessLogRow
import fyi.tekio.client.models.ReadinessView
import fyi.tekio.client.models.StartRows
import fyi.tekio.client.models.UserProfile
import kotlinx.coroutines.delay
import kotlin.math.roundToLong

/** Where the sheet stands: the read with its list of captures, or one of them. */
private enum class Step(val value: String) {
    Read("read"), MorningHrv("morning_hrv"), CheckIn("check_in"), Sauna("sauna"), Cold("cold"), Sleep("sleep");

    companion object {
        fun of(value: String) = entries.first { it.value == value }
    }
}

/** What was just logged, and what Undo would delete. */
private data class Saved(val text: String, val undo: Logged<*>? = null)

/** How long "… saved · Undo" stays up after a log. */
private const val SAVED_NOTE_MS = 6000L

/**
 * What a tap on Home's readiness card opens: where the day's reading came from
 * (0085, 0092), then what can be logged beside training, one capture per step
 * (RFC 0100). A log lands back on the read with Undo, so nothing writes on a
 * single stray tap and nothing writes twice.
 */
@Composable
fun ReadinessSheet(model: AppModel) {
    val (view, failed) = model.viewed(Sheet.Readiness)
    var picked by rememberSaveable { mutableStateOf<Step?>(null) }
    // When today's reading is the thing missing, the sheet opens on it, also
    // when the view that says so arrives after the sheet.
    val step = picked ?: view?.let { Step.of(it.opensOn.value) } ?: Step.Read
    var saved by remember { mutableStateOf<Saved?>(null) }
    LaunchedEffect(saved) {
        if (saved != null) {
            delay(SAVED_NOTE_MS)
            saved = null
        }
    }
    val back = { picked = Step.Read }
    val done = { note: Saved ->
        saved = note
        picked = Step.Read
    }
    // Each step is a sheet of its own: its scroll and its height start afresh.
    key(step) {
        when (step) {
            Step.Read -> BottomSheet(
                "Readiness and recovery inputs", model::closeSheet,
                footer = saved?.let { note ->
                    {
                        SavedNote(note) {
                            saved = null
                            model.write({ it.remove(note.undo!!) })
                        }
                    }
                },
            ) { close ->
                SheetHeader(close, Modifier.padding(bottom = 8.dp), eyebrow = "READINESS")
                if (view != null) ReadinessSource(view, onProfile = { model.go(Tab.Profile) })
                else if (failed) ReadFailed("Readiness", { model.read(Sheet.Readiness) })
                Text("LOG", style = Type.label(10, 0.12), modifier = Modifier.padding(top = 16.dp))
                for (row in view?.log.orEmpty()) LogRow(row) { picked = Step.of(row.step.value) }
                Text(
                    "Sauna and cold are systemic inputs and never move the map.",
                    style = type(10, Ink.label).merge(pretty), modifier = Modifier.padding(top = 10.dp),
                )
            }
            Step.Sauna -> BoutStep(model, sauna, back, done)
            Step.Cold -> BoutStep(model, cold, back, done)
            Step.Sleep -> SleepStep(model, back, done)
            Step.MorningHrv -> BottomSheet("Morning HRV", model::closeSheet) { close ->
                StepHeader("MORNING HRV", back, close)
                WithRows(model) { MorningHrv(model, it) { done(Saved("Morning HRV saved")) } }
            }
            Step.CheckIn -> BottomSheet("Check-in", model::closeSheet) { close ->
                StepHeader("CHECK-IN", back, close)
                WithRows(model) { CheckIn(model, it) { done(Saved("Check-in saved")) } }
            }
        }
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

/** One thing that can be logged, and where it stands. */
@Composable
private fun LogRow(row: ReadinessLogRow, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen).heightIn(min = 51.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(row.label, style = type(12, weight = FontWeight.Bold, tracking = 0.06), modifier = Modifier.width(92.dp))
        Text(row.meta, style = type(12, Ink.secondary), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Icon(Glyph.ArrowRight, 14.dp, Ink.label)
    }
    Hairline()
}

@Composable
private fun ColumnScope.SavedNote(note: Saved, onUndo: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 8.dp).background(Ink.primary, RoundedCornerShape(3.dp))
            .heightIn(min = 44.dp).padding(start = 12.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(note.text, style = type(13, Ink.card), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (note.undo != null) {
            Box(Modifier.heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onUndo).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                Text("Undo", style = type(13, Ink.card, FontWeight.Bold).copy(textDecoration = TextDecoration.Underline))
            }
        }
    }
}

/** What a sauna or a cold plunge is picked from. */
private class BoutKind(val kind: Entry.Bout.Kind, val label: String, val minutes: List<Double>, val tempC: Double, val of: (StartRows) -> List<Logged<Entry.Bout>>)

private val sauna = BoutKind(Entry.Bout.Kind.Sauna, "Sauna", listOf(10.0, 15.0, 20.0), 80.0) { r -> r.sauna.map { it.logged(Entry.Bout.Kind.Sauna) } }
private val cold = BoutKind(Entry.Bout.Kind.Cold, "Cold", listOf(2.0, 3.0, 5.0), 10.0) { r -> r.cold.map { it.logged(Entry.Bout.Kind.Cold) } }

/** Sauna or cold: pick the minutes, then one Log. This week's edit on tap. */
@Composable
private fun BoutStep(model: AppModel, what: BoutKind, back: () -> Unit, done: (Saved) -> Unit) {
    val rows = model.rows
    val today = Days.today()
    val week = rows?.let {
        val from = Days.startOfWeek(today, it.profile.weekStartDay == UserProfile.WeekStartDay.SUNDAY)
        what.of(it).filter { e -> e.entry.date in from..today }
    }.orEmpty()
    var picked by rememberSaveable { mutableStateOf<Double?>(null) }
    // The last bout's length, when it is one of the choices.
    val minutes = picked ?: week.firstOrNull()?.entry?.minutes?.takeIf { it in what.minutes } ?: what.minutes[1]
    val unit = what.label.lowercase()
    BottomSheet(
        what.label, model::closeSheet,
        footer = if (rows == null) null else {
            {
                FootButton(if (model.writing) "Saving…" else "Log ${plain(minutes)} min $unit", enabled = !model.writing, onClick = {
                    val entry = Entry.Bout(what.kind, today, minutes, what.tempC)
                    model.write({ it.add(entry) }) { id -> done(Saved("${what.label} ${plain(minutes)} min saved", Logged(id, entry))) }
                })
            }
        },
    ) { close ->
        StepHeader(what.label.uppercase(), back, close)
        WithRows(model) {
            Text("How long, today", style = type(11, Ink.label), modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
            Choices(what.minutes, minutes, { "${plain(it)} min" }) { picked = it }
            EntryList("THIS WEEK", week.map { "${dayAmongOthers(it.entry.date, weekday = true)} · ${plain(it.entry.minutes)} min" to it }, model::edit)
        }
    }
}

/** Sleep: step last night's hours, then one Log. Only for a night the watch missed. */
@Composable
private fun SleepStep(model: AppModel, back: () -> Unit, done: (Saved) -> Unit) {
    val nights = model.rows?.sleep
    val today = Days.today()
    var stepped by rememberSaveable { mutableStateOf<Double?>(null) }
    val hours = stepped ?: nights?.firstOrNull()?.hours ?: 7.5
    val step = { by: Double -> stepped = (((hours + by) * 2).roundToLong() / 2.0).coerceIn(0.0, 16.0) }
    BottomSheet(
        "Sleep", model::closeSheet,
        footer = if (nights == null) null else {
            {
                FootButton(if (model.writing) "Saving…" else "Log ${oneDecimal(hours)} h for last night", enabled = !model.writing, onClick = {
                    val entry = Entry.Sleep(today, hours)
                    // A night already on record (usually the watch's) is replaced by a
                    // typed one, so Undo would delete it: only a new night has Undo.
                    val had = nights.any { it.date == today }
                    model.write({ it.add(entry) }) { id -> done(Saved("Sleep ${plain(hours)} h saved", if (had) null else Logged(id, entry))) }
                })
            }
        },
    ) { close ->
        StepHeader("SLEEP", back, close)
        WithRows(model) { rows ->
            Text(
                "Sleep normally arrives from the watch. Log it here only for a night it missed.",
                style = type(11, Ink.label).merge(pretty), modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                StepButton("−", "Half an hour less") { step(-0.5) }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(oneDecimal(hours), style = type(32, weight = FontWeight.Bold, tracking = -0.02), modifier = Modifier.alignByBaseline())
                    Text("h", style = type(13, Ink.secondary), modifier = Modifier.alignByBaseline())
                }
                StepButton("+", "Half an hour more") { step(0.5) }
            }
            EntryList(
                "RECENT NIGHTS",
                rows.sleep.take(4).map { n ->
                    "${dayAmongOthers(n.date, weekday = true)} · ${plain(n.hours)} h${n.score?.let { " · score ${plain(it)}" }.orEmpty()}" to n.logged()
                },
                model::edit,
            )
        }
    }
}

@Composable
private fun StepButton(sign: String, says: String, onClick: () -> Unit) {
    Box(
        Modifier.size(56.dp, 48.dp).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = says }.framed(Ink.edge, RoundedCornerShape(3.dp)),
        contentAlignment = Alignment.Center,
    ) { Text(sign, style = type(20, weight = FontWeight.Bold)) }
}

/** This morning's HRV, typed (0092). A second save replaces it. */
@Composable
private fun MorningHrv(model: AppModel, rows: StartRows, onSaved: () -> Unit) {
    val todays = rows.readinessInputs.firstOrNull { it.date == Days.today() }?.morningHrv
    var draft by rememberSaveable { mutableStateOf("") }
    val value = typed(draft)?.takeIf { it > 0 && it < 400 }
    Column(Modifier.padding(top = 4.dp)) {
        CaptureLabel("THIS MORNING", todays?.let { "today ${plain(it)} ms" } ?: "not typed today")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val number = type(18, weight = FontWeight.Bold)
            BasicTextField(
                draft, { draft = it }, singleLine = true, textStyle = number, cursorBrush = SolidColor(Ink.primary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.width(112.dp).semantics { contentDescription = "Morning HRV in ms" },
                decorationBox = { inner ->
                    Box(Modifier.height(48.dp).framed(Ink.primary, RoundedCornerShape(3.dp)).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
                        if (draft.isEmpty()) Text("rMSSD", style = number.copy(color = Ink.aside))
                        inner()
                    }
                },
            )
            Text("ms", style = type(13, Ink.secondary))
        }
        FootButton(
            if (model.writing) "Saving…" else value?.let { "Log ${plain(it)} ms" } ?: "Type a reading to log it",
            { value?.let { v -> model.write({ it.morningHrv(v) }) { onSaved() } } },
            Modifier.padding(top = 12.dp), enabled = value != null && !model.writing,
        )
        Text(
            "From a phone-camera app or chest strap, lying down right after waking, the same way each day.",
            style = type(11, Ink.label).merge(pretty), modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** The check-in's five items, 1 to 5 with 5 always the good end. The ends say
 *  what 1 and 5 mean, so nobody has to flip a scale in their head. */
private enum class Item(val label: String, val low: String, val high: String, val of: (CheckInAnswers) -> Int) {
    Energy("Energy", "drained", "fresh", { it.energy }),
    Soreness("Soreness", "very sore", "none", { it.soreness }),
    Sleep("Sleep", "awful", "great", { it.sleepQuality }),
    Stress("Stress", "very high", "calm", { it.stress }),
    Mood("Mood", "low", "great", { it.mood }),
}

/** Today's check-in (0092): five items, saved once all five are answered. */
@Composable
private fun CheckIn(model: AppModel, rows: StartRows, onSaved: () -> Unit) {
    val saved = rows.readinessInputs.firstOrNull { it.date == Days.today() }?.checkIn
    var answers by remember(saved) { mutableStateOf(saved?.let { s -> Item.entries.associateWith { it.of(s) } }.orEmpty()) }
    fun pick(item: Item, v: Int) {
        if (model.writing) return
        answers = answers + (item to v)
        if (answers.size < Item.entries.size) return
        val a = answers
        val all = CheckInAnswers(a.getValue(Item.Energy), a.getValue(Item.Soreness), a.getValue(Item.Sleep), a.getValue(Item.Stress), a.getValue(Item.Mood))
        model.write({ it.checkIn(all) }) { onSaved() }
    }
    Column(Modifier.padding(top = 4.dp)) {
        CaptureLabel("TODAY", if (model.writing) "saving…" else if (saved != null) "saved today" else "saved on the fifth answer")
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (item in Item.entries) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.label, style = type(11, weight = FontWeight.SemiBold), modifier = Modifier.width(64.dp))
                    Column(Modifier.weight(1f)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (v in 1..5) {
                                val on = answers[item] == v
                                val shape = RoundedCornerShape(3.dp)
                                Box(
                                    Modifier.weight(1f).height(44.dp).background(if (on) Ink.primary else Ink.card, shape)
                                        .clickable(role = Role.RadioButton) { pick(item, v) }.selected(on)
                                        .semantics { contentDescription = "${item.label} $v of 5" }
                                        .framed(if (on) Ink.primary else Ink.edge, shape),
                                    contentAlignment = Alignment.Center,
                                ) { Text("$v", style = type(13, if (on) Ink.card else Ink.secondary, FontWeight.SemiBold)) }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(item.low, style = type(9, Ink.label))
                            Text(item.high, style = type(9, Ink.label))
                        }
                    }
                }
            }
        }
    }
}
