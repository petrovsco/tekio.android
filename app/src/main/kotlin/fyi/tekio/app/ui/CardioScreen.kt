package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import fyi.tekio.api.Days
import fyi.tekio.api.PlanKind
import fyi.tekio.api.logged
import fyi.tekio.api.plain
import fyi.tekio.app.AppModel
import fyi.tekio.app.Ask
import fyi.tekio.app.SessionForm
import fyi.tekio.app.Sheet
import fyi.tekio.client.models.CardioFrame
import fyi.tekio.client.models.CardioProgressView.Lens
import fyi.tekio.client.models.CardioProgressViewRecord
import fyi.tekio.client.models.CardioResult
import fyi.tekio.client.models.CardioSessionRow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val ALL = "All"

/** Cardio, as the web's CardioTab prints it: endurance work of both kinds, and
 *  one lens at the top that every card under it follows (roadmap 076). */
@Composable
fun CardioScreen(model: AppModel) {
    val form = model.sessions
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var top by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Toggle(listOf(Lens.CARDIO to "Cardio", Lens.SPORT to "Sport", Lens.ALL to "All"), form.lens, { form.lens = it })
        // Both kinds whatever the lens: a planned game hidden behind one is a plan missed.
        PlannedCard(
            model, setOf(PlanKind.Cardio, PlanKind.Sport), emptySet(),
            onLog = { p ->
                p.session?.let(form::fill)
                scope.launch {
                    // The form's place is read once the lens has redrawn it.
                    repeat(2) { withFrameNanos { } }
                    scroll.animateScrollTo(top)
                }
            },
            onLogGroup = {},
            onEdit = { model.open(Sheet.Session(it.kind, it.session)) },
            onAdd = { model.open(Sheet.Session(form.kind, day = it)) },
        )
        LogSession(model, form, Modifier.zIndex(1f).onPlaced { top = it.positionInParent().y.roundToInt() })
        // A chip or an opponent picked under Sport names nothing under Cardio.
        key(form.lens) {
            Progress(model, form.lens)
            Sessions(model, form.lens)
        }
    }
}

@Composable
private fun LogSession(model: AppModel, form: SessionForm, modifier: Modifier) = Card(modifier) {
    val history = model.shown(Ask.Cardio).view
    Column(Modifier.padding(10.dp)) {
        CardTitle("Log session")
        if (form.lens == Lens.ALL) {
            Toggle(listOf(PlanKind.Cardio to "Cardio", PlanKind.Sport to "Sport"), form.mode, { form.mode = it }, Modifier.padding(bottom = 12.dp))
        }
        WithRows(model) { rows ->
            form.plan?.let { FromPlan(it.name) { Quiet("Unlink", form::unlink) } }
            Column(Modifier.zIndex(1f).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (form.kind == PlanKind.Sport) form.sport.let { d ->
                    SportFields(d, d.day ?: Days.today(), rows, { form.sport = d.named(it, rows.sports) }) { form.sport = it }
                } else form.cardio.let { d ->
                    CardioFields(d, d.day ?: Days.today(), history?.typedHrNote) { form.cardio = it }
                }
            }
            Btn("Log session", { form.save(rows) }, Modifier.fillMaxWidth(), enabled = !model.writing, working = model.writing)
        }
    }
}

// ── The chart ─────────────────────────────────────────────────────────────

/** Duration over time, with a second series on its own axis: pace under Cardio,
 *  average heart rate under Sport and All. The API says what each point is; every
 *  time frame comes in one answer, and a filter asks for its own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Progress(model: AppModel, lens: Lens) = Card(Modifier) {
    var filter by rememberSaveable { mutableStateOf(ALL) }
    var frame by rememberSaveable { mutableStateOf(CardioFrame.Frame.LAST_90_DAYS) }
    val every = Ask.CardioProgress(lens, ALL)
    val ask = Ask.CardioProgress(lens, filter)
    // The unfiltered answer names the chips, so they stay while a filter's own is on its way.
    val all = model.shown(every)
    val (view, failed) = if (filter == ALL) all else model.shown(ask)
    Column(Modifier.padding(10.dp)) {
        CardTitle("Progress")
        val names = all.view ?: run {
            if (all.failed) ReadFailed("Your progress", { model.read(every) })
            return@Column
        }
        val shown = view?.frames?.find { it.frame == frame }
        val grain = (shown ?: names.frames.first { it.frame == frame }).grain
        FlowRow(
            Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            for (f in names.filters) Pick(f, f == filter, { filter = f })
            // What a point is stands beside the frame that sets it, at the row's end.
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("per ${grain.value}", style = type(10, Ink.label), softWrap = false, modifier = Modifier.width(IntrinsicSize.Max))
                    SelectField("Time frame", frame, CardioFrame.Frame.entries, { it.value }, { frame = it }, Modifier.width(124.dp), bare = true)
                }
            }
        }
        view?.record?.let { key(filter) { Record(it) } }
        if (failed) ReadFailed("This chart", { model.read(ask) })
        // The chart's height is kept while its answer is on its way.
        if (shown == null) {
            if (!failed) Box(Modifier.height(170.dp))
            return@Column
        }
        val second = names.second.label.takeIf { shown.hasSecond }
        LineChart(
            shown.points.map { Spot(it.label, it.duration, it.second, it.title, it.lone) }, "Duration (min)", ::plain, second,
            // A month of running can pass 1000 minutes, and four digits need the room.
            left = if (shown.points.any { (it.duration ?: 0.0) >= 1000 }) 36.dp else 30.dp, fromZero = true,
            // Per session a hole is a value nobody recorded, so the line bridges it;
            // rolled up, a week with no training stays a gap.
            bridged = grain == CardioFrame.Grain.SESSION, empty = shown.empty ?: NO_CHART,
        )
        if (second != null) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((says, ink) in listOf("Duration (min)" to Ink.primary, second to Ink.second)) Legend(says, ink)
        }
    }
}

@Composable
private fun Legend(says: String, ink: Color) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Box(Modifier.width(12.dp).height(1.5.dp).background(ink))
    Text(says, style = type(10, Ink.label))
}

/** Wins and losses in one sport against somebody, as the API counts them against
 *  each opponent in each frame. */
@Composable
private fun Record(record: CardioProgressViewRecord) {
    var who by remember { mutableStateOf<String?>(null) }
    var frame by remember { mutableStateOf(CardioResult.Frame.ALL_TIME) }
    val shape = RoundedCornerShape(3.dp)
    Column(
        Modifier.padding(bottom = 12.dp).fillMaxWidth().background(Ink.hairline, shape).framed(Ink.edge, shape).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectField("Competitor", who, listOf(null) + record.competitors, { it ?: "All competitors" }, { who = it }, Modifier.weight(1f), bare = true)
            SelectField("Record time frame", frame, CardioResult.Frame.entries, { it.value }, { frame = it }, Modifier.weight(1f), bare = true)
        }
        val count = record.results.find { it.frame == frame && it.competitor == who }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally)) {
            for ((says, n) in listOf("Win" to count?.win, "Loss" to count?.loss, "Tie" to count?.tie)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${n ?: 0}", style = type(17, weight = FontWeight.Bold, line = 1.25))
                    Text(says.uppercase(), style = MicroLabel, modifier = Modifier.padding(top = 2.dp))
                }
            }
        }
    }
}

// ── The history ───────────────────────────────────────────────────────────

/** Under All one list for both kinds: a sport session is cardio stimulus, and the
 *  icon on each row says which kind it is. */
@Composable
private fun Sessions(model: AppModel, lens: Lens) = Card(Modifier) {
    val (view, failed) = model.shown(Ask.Cardio)
    Column(Modifier.padding(10.dp)) {
        CardTitle("Sessions")
        if (failed) ReadFailed("Your sessions", { model.read(Ask.Cardio) })
        if (view == null) return@Column
        val kinds = when (lens) {
            Lens.CARDIO -> view.names.cardio
            Lens.SPORT -> view.names.sport
            Lens.ALL -> view.names.all
        }
        val rows = remember(view) { view.sessions.filter { lens == Lens.ALL || it.kind.value == lens.value } }
        HistoryList(
            rows, CardioSessionRow::date, kinds, "Type", { r, name -> r.name == name },
            empty = if (lens == Lens.ALL) "No sessions yet" else "No ${lens.value} sessions yet",
        ) { r, last -> Session(model, r, last) }
    }
}

/** A session row's own entry, once the log's rows are here. */
fun AppModel.logged(sport: Boolean, id: String) =
    if (sport) rows?.sports?.find { it.id == id }?.logged() else rows?.cardio?.find { it.id == id }?.logged()

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Session(model: AppModel, r: CardioSessionRow, last: Boolean) {
    val sport = r.kind == CardioSessionRow.Kind.SPORT
    val entry = model.logged(sport, r.id)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val head = @Composable {
                Icon(if (sport) Glyph.Sport else Glyph.Cardio, 13.dp, Ink.label)
                Text(r.name, style = type(12, weight = FontWeight.Bold, line = XS), maxLines = if (sport) 1 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
                for (l in r.labels) Tag(l)
            }
            // A cardio row wraps: with two labels beside it on a phone the name would be cut, and the name is the row.
            if (sport) Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { head() }
            else FlowRow(
                Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically,
            ) { head() }
            RowActions(
                r.day, { entry?.let(model::edit) }, { entry?.let { e -> model.write({ it.remove(e) }, "Deleted", "Failed to delete.") } },
                Modifier.padding(start = 8.dp),
            )
        }
        if (r.marks.isNotEmpty() || r.rating != null) FlowRow(
            Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            for (m in r.marks) Tag(m)
            r.rating?.let { RatingRead(it) }
        }
        r.facts?.let { Text(if (!sport && r.notes != null) "$it — ${r.notes}" else it, style = type(11, Ink.secondary), modifier = Modifier.padding(top = 4.dp)) }
        r.effect?.let { Text(it, style = type(11, Ink.label), modifier = Modifier.padding(top = 2.dp)) }
        for (p in r.people) Text(p, style = type(11, Ink.secondary), modifier = Modifier.padding(top = 4.dp))
        if (sport) r.notes?.let { Text(it, style = type(11, Ink.label).copy(fontStyle = FontStyle.Italic), modifier = Modifier.padding(top = 4.dp)) }
    }
    if (!last) Hairline(ink = Ink.hairline)
}
