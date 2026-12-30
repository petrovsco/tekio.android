package fyi.tekio.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import fyi.tekio.api.Entry
import fyi.tekio.api.Logged
import fyi.tekio.api.PlanKind
import fyi.tekio.api.logged
import fyi.tekio.api.plain
import fyi.tekio.app.AppModel
import fyi.tekio.app.Ask
import fyi.tekio.app.Sheet
import fyi.tekio.client.models.LiftRun
import fyi.tekio.client.models.PlannedExercise
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Weights, as the web's WeightsTab prints it. */
@Composable
fun WeightsScreen(model: AppModel) {
    val (view, failed) = model.shown(Ask.Weights)
    // The lift on the chart: the one picked there, or last shown on the form.
    var charted by rememberSaveable { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var form by remember { mutableIntStateOf(0) }
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // What goes to the form leaves the card above it, so the form's place is
        // read once both are drawn again.
        val toForm = {
            scope.launch {
                repeat(2) { withFrameNanos { } }
                scroll.animateScrollTo(form)
            }
        }
        val show = { plan: PlannedExercise ->
            charted = plan.exercise
            toForm()
        }
        PlannedCard(
            model, setOf(PlanKind.Lifts), model.log.draft.lifts.mapNotNull { it.planId }.toSet(),
            onLog = { p -> p.lift?.let { model.log.log(it); show(it) } },
            onLogGroup = { ps -> ps.first().lift?.let { model.log.logTogether(it); show(it) } },
            onEdit = { model.open(Sheet.Lift(it.lift)) },
            onAdd = { model.open(Sheet.Lift(day = it)) },
        )
        LogCard(
            model, onShow = { charted = it }, toTop = { toForm() },
            Modifier.zIndex(1f).onPlaced { form = it.positionInParent().y.roundToInt() },
        )
        val exercises = view?.exercises.orEmpty()
        if (exercises.isNotEmpty()) Progress(model, exercises, charted) { charted = it }
        Card(Modifier) {
            Column(Modifier.padding(10.dp)) {
                CardTitle("Recent")
                if (failed) ReadFailed("Your log", { model.read(Ask.Weights) })
                view?.let { v ->
                    HistoryList(v.log, LiftRun::date, exercises, "Exercise", { run, name -> run.lifts.any { it.exercise == name } }) { run, last ->
                        Run(model, run, last)
                    }
                }
            }
        }
    }
}

private enum class Metric(val chip: String, val says: String, val unit: String) {
    MaxKg("Max kg", "Max weight", "kg"), Volume("Volume", "Volume", "kg·reps"), Longest("Longest hold", "Longest hold", "s")
}

@Composable
private fun Progress(model: AppModel, exercises: List<String>, picked: String?, onPick: (String) -> Unit) {
    var chosen by rememberSaveable { mutableStateOf(Metric.MaxKg) }
    val exercise = picked?.takeIf { it in exercises } ?: exercises.first()
    val ask = Ask.Lift(exercise)
    val (lift, failed) = model.shown(ask)
    // A hold's progress is how long it lasted (RFC 0107); it has no volume load.
    val metric = if (lift?.progress?.timed == true) Metric.Longest else chosen
    Card(Modifier) {
        Column(Modifier.padding(10.dp)) {
            CardTitle("Progress") {
                if (metric == Metric.Longest) Text("LONGEST HOLD", style = MicroLabel)
                else Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (m in listOf(Metric.MaxKg, Metric.Volume)) Pick(m.chip, m == metric, { chosen = m }, small = true)
                }
            }
            SelectField("Exercise", exercise, exercises, { it }, onPick, Modifier.padding(bottom = 12.dp), bare = true)
            if (lift != null) {
                val points = lift.progress.points.map {
                    Spot(it.label, when (metric) {
                        Metric.MaxKg -> it.maxWeight
                        Metric.Volume -> it.volume
                        Metric.Longest -> it.longest
                    })
                }
                LineChart(points, metric.says, { "${plain(it)} ${metric.unit}" })
            } else if (failed) ReadFailed("Your progress", { model.read(ask) })
            // The chart's height is kept while its lift is on its way.
            else Box(Modifier.height(170.dp))
        }
    }
}

/** Two lifts are a superset; three or more are a circuit (RFC 0106). */
fun groupName(size: Int) = if (size >= 3) "Circuit" else "Superset"

@Composable
fun SupersetBadge() = Text(
    "SS", style = type(8, Ink.card, FontWeight.Bold, tracking = 0.08),
    modifier = Modifier.background(Ink.primary, RoundedCornerShape(2.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
)

/** One entry of the log: a lift, or the lifts of a superset together. */
@Composable
private fun Run(model: AppModel, run: LiftRun, last: Boolean) {
    // What Edit opens: the log's own rows, once they are here.
    val entries = model.rows?.weights.orEmpty().filter { w -> run.lifts.any { it.id == w.id } }.map { it.logged() }
    val actions = @Composable { modifier: Modifier ->
        RowActions(run.day, { if (entries.size == run.lifts.size) model.edit(entries) }, {
            model.write({ p -> run.lifts.forEach { p.remove(Logged(it.id, Entry.Lift(run.date, it.exercise, emptyList()))) } }, "Deleted", "Failed to delete.")
        }, modifier)
    }
    val group = run.group
    if (group != null) {
        val shape = RoundedCornerShape(3.dp)
        Column(Modifier.padding(bottom = 12.dp).fillMaxWidth().background(Ink.paper, shape).framed(Ink.edge, shape).padding(10.dp)) {
            Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SupersetBadge()
                Text(group.uppercase(), style = MicroLabel, modifier = Modifier.weight(1f))
                actions(Modifier)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (l in run.lifts) Sets(l.exercise, l.sets, Ink.card, Ink.edge, 2)
            }
        }
        return
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        val lift = run.lifts.first()
        Box(Modifier.weight(1f)) { Sets(lift.exercise, lift.sets, Ink.hairline, null, 4) }
        actions(Modifier.padding(start = 8.dp, top = 2.dp))
    }
    if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(Ink.hairline))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Sets(exercise: String, sets: List<String>, ground: Color, edge: Color?, gap: Int) {
    Column {
        // In a superset the web sets the name on a 24 px line, not on its own 16.
        Text(exercise, style = type(12, weight = FontWeight.Bold, line = XS), modifier = if (edge == null) Modifier else Modifier.padding(top = 5.dp, bottom = 3.dp))
        FlowRow(
            Modifier.padding(top = gap.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for ((i, s) in sets.withIndex()) {
                val shape = RoundedCornerShape(2.dp)
                Text(
                    "S${i + 1}: $s", style = type(10, Ink.secondary),
                    modifier = Modifier.background(ground, shape).then(edge?.let { Modifier.framed(it, shape) } ?: Modifier).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}
