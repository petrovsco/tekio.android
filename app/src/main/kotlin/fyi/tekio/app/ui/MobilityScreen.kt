package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import fyi.tekio.api.Days
import fyi.tekio.api.MOST_STRETCHES
import fyi.tekio.api.PlanKind
import fyi.tekio.api.StretchDraft
import fyi.tekio.api.logged
import fyi.tekio.api.plain
import fyi.tekio.app.AppModel
import fyi.tekio.app.Ask
import fyi.tekio.app.MobilityForm
import fyi.tekio.app.Sheet
import fyi.tekio.client.models.ExerciseAlias
import fyi.tekio.client.models.MobilitySessionRow
import fyi.tekio.client.models.MobilityView
import fyi.tekio.client.models.MobilityViewVolume
import fyi.tekio.client.models.StretchLine
import fyi.tekio.client.models.StretchVolumeRow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val between = Arrangement.spacedBy(6.dp)

/** How wide the minutes of a stretch are. */
private val MINUTES = 64.dp

/** Mobility, as the web's MobilityTab prints it. */
@Composable
fun MobilityScreen(model: AppModel) {
    val (view, failed) = model.shown(Ask.Mobility)
    val form = model.stretching
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var top by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PlannedCard(
            model, setOf(PlanKind.Mobility), emptySet(),
            onLog = { p ->
                p.session?.let { form.fill(it, view) }
                scope.launch {
                    // The form's place is read once the plan's stretches are in it.
                    repeat(2) { withFrameNanos { } }
                    scroll.animateScrollTo(top)
                }
            },
            onLogGroup = {},
            onEdit = { model.open(Sheet.Session(it.kind, it.session)) },
            onAdd = { model.open(Sheet.Session(PlanKind.Mobility, day = it)) },
        )
        LogSession(model, form, view, Modifier.zIndex(1f).onPlaced { top = it.positionInParent().y.roundToInt() })
        if (view != null) {
            if (view.volume.rows.isNotEmpty()) Volume(view.volume)
            if (view.stretches.isNotEmpty()) Progress(view.stretches)
        }
        Card(Modifier) {
            Column(Modifier.padding(10.dp)) {
                CardTitle("History")
                if (failed) ReadFailed("Your sessions", { model.read(Ask.Mobility) })
                view?.let { v ->
                    HistoryList(v.sessions, MobilitySessionRow::date, emptyList(), "Stretch", { _, _ -> true }, empty = "No sessions yet") { s, last ->
                        Session(model, s, last)
                    }
                }
            }
        }
    }
}

@Composable
private fun LogSession(model: AppModel, form: MobilityForm, view: MobilityView?, modifier: Modifier) = Card(modifier) {
    // The one row whose muscles are open to be picked.
    var open by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.padding(10.dp)) {
        CardTitle("Log session")
        WithRows(model) { rows ->
            if (form.plan != null) FromPlan("Mobility") { Quiet("Unlink", form::unlink) }
            val d = form.draft
            DateField("Date", d.day ?: Days.today(), { form.draft = d.copy(day = it) }, Modifier.padding(bottom = 12.dp))
            Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = between) {
                Text("EXERCISE", style = MicroLabel, modifier = Modifier.weight(1f))
                Text("MIN", style = MicroLabel, modifier = Modifier.width(MINUTES))
                Text("NOTES", style = MicroLabel, modifier = Modifier.weight(1f))
            }
            val known = remember(view) { view?.stretches.orEmpty().map { it.name } }
            Column(Modifier.zIndex(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((i, s) in d.stretches.withIndex()) {
                    val put = { to: StretchDraft -> form.draft = d.with(i, to) }
                    // A row's list of names lies over the rows under it.
                    Column(Modifier.zIndex((MOST_STRETCHES - i).toFloat())) {
                        Row(Modifier.zIndex(1f), horizontalArrangement = between) {
                            StretchName(i, s, "Exercise", known, rows.exerciseAliases, Modifier.weight(1f)) { put(s.named(it, view)) }
                            StretchMinutes("Exercise ${i + 1}", s, "10", Modifier.width(MINUTES), put)
                            Field("Exercise ${i + 1}, notes", s.notes, { put(s.copy(notes = it)) }, Modifier.weight(1f), bare = true, placeholder = "Notes")
                        }
                        Muscles(rows.muscleGroups.map { it.name }, s, open == i, { open = if (open == i) null else i }) { put(s.toggled(it)) }
                    }
                }
            }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (d.stretches.size < MOST_STRETCHES) {
                    Btn("+ Add exercise", { form.draft = d.copy(stretches = d.stretches + StretchDraft()) }, tone = Tone.Outline)
                }
                Btn("Log session", { form.save(); open = null }, Modifier.weight(1f), enabled = !model.writing, working = model.writing)
            }
        }
    }
}

/** A stretch's name, with the ones logged before under it as it is typed.
 *
 *  @param what a row is called here: "Exercise", "Stretch". */
@Composable
fun StretchName(
    i: Int, s: StretchDraft, what: String, known: List<String>, aliases: List<ExerciseAlias> = emptyList(),
    modifier: Modifier = Modifier, onChange: (String) -> Unit,
) = SuggestField("$what ${i + 1}", s.name, known, onChange, "$what ${i + 1}", modifier, aliases)

@Composable
fun StretchMinutes(of: String, s: StretchDraft, placeholder: String, modifier: Modifier, onChange: (StretchDraft) -> Unit) = Field(
    "$of, minutes", s.minutes, { onChange(s.copy(minutes = it)) }, modifier, bare = true, placeholder = placeholder, keyboardType = KeyboardType.Decimal,
)

/** What a stretch works: read back in a line, picked in a panel under it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Muscles(all: List<String>, s: StretchDraft, open: Boolean, onOpen: () -> Unit, onPick: (String) -> Unit) = Column(Modifier.padding(top = 6.dp)) {
    val n = s.muscles.size
    Row(Modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.clickable(role = Role.Button, onClick = onOpen).semantics { stateDescription = if (open) "Open" else "Folded" },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(if (n > 0) "Muscles ($n)" else "Muscles", style = type(11, Ink.secondary, FontWeight.SemiBold))
            Icon(if (open) Glyph.ChevronUp else Glyph.ChevronDown, 11.dp, Ink.secondary)
        }
        if (n > 0 && !open) Text(s.muscles.joinToString(), style = type(11, Ink.label))
    }
    val shape = RoundedCornerShape(3.dp)
    if (open) FlowRow(
        Modifier.padding(top = 6.dp).fillMaxWidth().background(Ink.hairline, shape).framed(Ink.edge, shape).padding(8.dp),
        horizontalArrangement = between, verticalArrangement = between,
    ) { for (m in all) Pick(m, m in s.muscles, { onPick(m) }, small = true) }
}

/** This week's minutes for each muscle against its target, furthest from it first. */
@Composable
private fun Volume(volume: MobilityViewVolume) = Card(Modifier) {
    Column(Modifier.padding(10.dp)) {
        CardTitle(volume.title)
        Text(volume.target, style = type(10, Ink.label), modifier = Modifier.padding(bottom = 10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for (r in volume.rows) VolumeRow(r) }
    }
}

@Composable
private fun VolumeRow(r: StretchVolumeRow) = Column(Modifier.semantics(mergeDescendants = true) { if (r.met) stateDescription = "Target met" }) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (r.met) Icon(Glyph.Tick, 11.dp, Ink.secondary)
            Text(r.muscle, style = type(12, line = XS), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(r.value, style = type(11, Ink.secondary))
    }
    // The stimulus ramp (§4): ink once the target is met, its middle step while there is a gap.
    val shape = RoundedCornerShape(2.dp)
    Box(Modifier.fillMaxWidth().height(6.dp).background(Ink.hairline, shape)) {
        Box(Modifier.fillMaxWidth((r.pct / 100).toFloat()).height(6.dp).background(if (r.met) Ink.primary else Ink.label, shape))
    }
}

@Composable
private fun Progress(stretches: List<StretchLine>) = Card(Modifier) {
    var picked by rememberSaveable { mutableStateOf("") }
    // One picked earlier may have left with its last session.
    val line = stretches.find { it.name == picked } ?: stretches.first()
    Column(Modifier.padding(10.dp)) {
        CardTitle("Progress — ${line.name}")
        SelectField("Stretch", line.name, stretches.map { it.name }, { it }, { picked = it }, Modifier.padding(bottom = 12.dp), bare = true)
        LineChart(line.points.map { Spot(it.label, it.minutes) }, "Duration", { "${plain(it)} min" }, left = 28.dp, fromZero = true)
    }
}

@Composable
private fun Session(model: AppModel, s: MobilitySessionRow, last: Boolean) {
    val entry = model.rows?.mobility?.find { it.id == s.id }?.logged()
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.day, style = type(12, weight = FontWeight.Bold, line = XS), modifier = Modifier.weight(1f))
            RowActions(s.total, { entry?.let(model::edit) }, { entry?.let { e -> model.write({ it.remove(e) }, "Deleted", "Failed to delete.") } })
        }
        for (e in s.stretches) Text(
            buildAnnotatedString {
                append("${e.name} — ${e.value}")
                e.notes?.let { append(" ($it)") }
                e.muscles?.let { withStyle(SpanStyle(Ink.label)) { append(" · $it") } }
            },
            style = type(11, Ink.secondary), modifier = Modifier.padding(top = 2.dp),
        )
    }
    if (!last) Hairline(ink = Ink.hairline)
}
